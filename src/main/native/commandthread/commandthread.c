// Runs one thread's OpenGL calls on a worker. Calls that return nothing are copied into a ring and return at once.
// Everything else waits for the worker to catch up, runs there, and returns its result.
#define GL_SILENCE_DEPRECATION
#include <OpenGL/OpenGL.h>
#include <dispatch/dispatch.h>
#include <dlfcn.h>
#include <mach/mach.h>
#include <mach/mach_time.h>
#include <mach/thread_policy.h>
#include <pthread.h>
#include <pthread/qos.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <math.h>

typedef struct { uint64_t x[8]; double d[8]; } Frame;
typedef struct { int arg; int64_t bytes; const uint8_t* from; int64_t back; } Part;
enum { SYNC, ASYNC, COPY, PIXELS, READS };
typedef struct { const char* name; uint8_t kind; uint8_t stack; uint8_t resizes; uint8_t attaches; uint16_t uniform; } Info;

static int64_t param_count(int64_t pname) {
    // TEXTURE_BORDER_COLOR and TEXTURE_SWIZZLE_RGBA take four values.
    return pname == 0x1004 || pname == 0x8E46 ? 4 : 1;
}
static int64_t clear_count(int64_t buffer) { return buffer == 0x1800 ? 4 : 1; }
#include "table.h"

typedef struct { uint32_t bytes; uint16_t id; uint8_t sync; uint8_t stack; uint64_t pad; } Header;
#define RING (64u << 20)
#define MAX_COPY (4u << 20)
#define SPINS 4000
#define CUSTOM (UINT16_MAX - 1)

uint64_t glt_owner;
void* glt_real[FUNCTIONS];
void glt_invoke(void* function, Frame* frame, const void* stack, size_t stackBytes);
extern void* objc_autoreleasePoolPush(void);
extern void objc_autoreleasePoolPop(void*);

static uint8_t* ring;
static _Alignas(128) _Atomic uint64_t written;
static _Alignas(128) _Atomic uint64_t consumed;
static _Alignas(128) _Atomic uint64_t answered;
static _Alignas(128) _Atomic bool sleeping;
static _Atomic bool waiting;
static uint64_t writeAt, consumedSeen, asked;
static dispatch_semaphore_t work, answer;
static CGLContextObj context;
static pthread_t worker;
static _Atomic uint64_t syncCount[FUNCTIONS];
static _Atomic uint64_t waitNanos, busyNanos;
static struct { uint32_t id, name; uint64_t count; } queries[512];
static uint64_t waitedOn[FUNCTIONS];

typedef struct { _Atomic(void*) real; _Atomic bool used, signaled, flushed; _Atomic uint8_t left; bool foreign; } Slot;
static _Atomic(Slot*) wanted;
// Fences that have not signaled, oldest first. Only the worker touches these.
static Slot* pending[4096];
static uint32_t firstPending, nextPending;
static uint64_t lastWatch;
static bool workerHasContext;
static _Atomic uint64_t fenceNanos;
static void watch_fences(bool idle);

static inline void relax(void) { __asm__ volatile("yield"); }

/**
 * Gives the calling thread real-time priority: work microseconds of each period. On a busy Mac a normal thread, even a
 * user-interactive one, regularly gets a core 10 ms late or worse. The kernel demotes a thread that never sleeps.
 * A period of 0 goes back to the priority of a user-interactive thread. Real-time threads lose their QoS class for good.
 */
int glt_realtime(int periodMicros, int workMicros) {
    thread_t self = pthread_mach_thread_np(pthread_self());
    if (periodMicros == 0) {
        thread_standard_policy_data_t standard;
        thread_precedence_policy_data_t interactive = {47 - 31};
        return thread_policy_set(self, THREAD_STANDARD_POLICY, (thread_policy_t) &standard, THREAD_STANDARD_POLICY_COUNT) == KERN_SUCCESS
            && thread_policy_set(self, THREAD_PRECEDENCE_POLICY, (thread_policy_t) &interactive, THREAD_PRECEDENCE_POLICY_COUNT) == KERN_SUCCESS;
    }
    mach_timebase_info_data_t base; mach_timebase_info(&base);
    double ticks = 1000.0 * base.denom / base.numer;
    thread_time_constraint_policy_data_t policy = {(uint32_t) (ticks * periodMicros), (uint32_t) (ticks * workMicros), (uint32_t) (ticks * periodMicros), 1};
    return thread_policy_set(self, THREAD_TIME_CONSTRAINT_POLICY, (thread_policy_t) &policy, THREAD_TIME_CONSTRAINT_POLICY_COUNT) == KERN_SUCCESS;
}

static void* run(void* unused) {
    pthread_setname_np("Auram GL");
    if (!glt_realtime(16600, 12000)) pthread_set_qos_class_self_np(QOS_CLASS_USER_INTERACTIVE, 0);
    uint64_t at = 0; void* pool = objc_autoreleasePoolPush(); uint32_t sincePool = 0, sinceLook = 0;
    for (;;) {
        uint64_t end = atomic_load_explicit(&written, memory_order_acquire);
        if (at == end) {
            while (at == end && atomic_load(&wanted)) { watch_fences(true); end = atomic_load_explicit(&written, memory_order_acquire); }
            watch_fences(false);
            for (int i = 0; i < SPINS && at == end; i++) { relax(); end = atomic_load_explicit(&written, memory_order_acquire); }
            if (at == end) {
                if (sincePool) { objc_autoreleasePoolPop(pool); pool = objc_autoreleasePoolPush(); sincePool = 0; }
                atomic_store(&sleeping, true);
                // Keep looking at unsignaled fences while asleep, so that the caller hears about them without asking.
                if (atomic_load(&written) == at && !atomic_load(&wanted)) dispatch_semaphore_wait(work, firstPending == nextPending || !workerHasContext
                        ? DISPATCH_TIME_FOREVER : dispatch_time(DISPATCH_TIME_NOW, 500000));
                atomic_store(&sleeping, false);
                continue;
            }
        }
        uint64_t started = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
        while (at != end) {
            Header* h = (Header*) (ring + (at & (RING - 1)));
            if (h->id == CUSTOM) {
                ((void (*)(Frame*)) h->pad)((Frame*) (h + 1));
            } else if (h->id == UINT16_MAX) {
                // End of the ring, or a context hand-over when it carries a request.
                if (h->sync) { CGLSetCurrentContext(h->pad ? (CGLContextObj) h->pad : NULL); workerHasContext = h->pad != 0; }
            } else if (h->sync) {
                Frame* frame = *(Frame**) (h + 1); const void* stack = *(const void**) ((uint8_t*) (h + 1) + 8);
                glt_invoke(glt_real[h->id], frame, stack, h->stack);
            } else {
                Frame* frame = (Frame*) (h + 1);
                glt_invoke(glt_real[h->id], frame, frame + 1, h->stack);
            }
            if (!(++sinceLook & 63)) watch_fences(false);
            bool reply = h->sync;
            at += h->bytes;
            atomic_store_explicit(&consumed, at, memory_order_release);
            if (reply) {
                atomic_fetch_add(&answered, 1);
                if (atomic_exchange(&waiting, false)) dispatch_semaphore_signal(answer);
            }
            if (++sincePool >= 4096) { objc_autoreleasePoolPop(pool); pool = objc_autoreleasePoolPush(); sincePool = 0; }
        }
        atomic_fetch_add_explicit(&busyNanos, clock_gettime_nsec_np(CLOCK_UPTIME_RAW) - started, memory_order_relaxed);
    }
    return NULL;
}

static void publish(uint32_t bytes) {
    writeAt += bytes;
    // The full fence pairs with the worker's sleeping store, so one side always sees the other.
    atomic_store(&written, writeAt);
    if (atomic_load(&sleeping) && atomic_exchange(&sleeping, false)) dispatch_semaphore_signal(work);
}

static Header* reserve(uint32_t bytes) {
    uint32_t offset = writeAt & (RING - 1), left = RING - offset;
    uint32_t need = left < bytes ? left + bytes : bytes;
    while (writeAt + need - consumedSeen > RING) {
        consumedSeen = atomic_load_explicit(&consumed, memory_order_acquire);
        if (writeAt + need - consumedSeen > RING) relax();
    }
    if (left < bytes) {
        Header* skip = (Header*) (ring + offset);
        *skip = (Header) {left, UINT16_MAX, 0, 0, 0};
        publish(left);
        offset = 0;
    }
    return (Header*) (ring + offset);
}

static void await(void) {
    uint64_t ticket = ++asked;
    for (int i = 0; i < SPINS; i++) {
        if (atomic_load_explicit(&answered, memory_order_acquire) >= ticket) return;
        relax();
    }
    for (;;) {
        atomic_store(&waiting, true);
        if (atomic_load(&answered) >= ticket) {
            // The worker may already have claimed the flag and be about to signal.
            if (!atomic_exchange(&waiting, false)) dispatch_semaphore_wait(answer, DISPATCH_TIME_FOREVER);
            return;
        }
        dispatch_semaphore_wait(answer, DISPATCH_TIME_FOREVER);
        if (atomic_load(&answered) >= ticket) return;
    }
}

static void synchronous(uint32_t id, Frame* frame, const uint8_t* stack) {
    Header* h = reserve(sizeof(Header) + 16);
    *h = (Header) {sizeof(Header) + 16, (uint16_t) id, 1, info[id].stack, 0};
    ((const void**) (h + 1))[0] = frame;
    ((const void**) (h + 1))[1] = stack;
    atomic_fetch_add_explicit(&syncCount[id], 1, memory_order_relaxed);
    if (info[id].name[2] == 'G' || info[id].name[2] == 'I') {
        for (uint32_t i = (id * 31u + (uint32_t) frame->x[0]) & 511, n = 0; n < 512; n++, i = (i + 1) & 511) {
            if (!queries[i].count) { queries[i].id = id; queries[i].name = (uint32_t) frame->x[0]; }
            if (queries[i].id == id && queries[i].name == (uint32_t) frame->x[0]) { queries[i].count++; break; }
        }
    }
    publish(h->bytes);
    uint64_t start = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
    await();
    uint64_t took = clock_gettime_nsec_np(CLOCK_UPTIME_RAW) - start;
    waitedOn[id] += took;
    atomic_fetch_add_explicit(&waitNanos, took, memory_order_relaxed);
}

static void handOver(CGLContextObj value) {
    Header* h = reserve(sizeof(Header));
    *h = (Header) {sizeof(Header), UINT16_MAX, 1, 0, (uint64_t) value};
    publish(sizeof(Header));
    await();
}

/** Queues our own work for the worker, in order with the caller's GL calls. */
static void custom(void (*function)(Frame*), const Frame* frame) {
    uint32_t bytes = sizeof(Header) + sizeof(Frame);
    Header* h = reserve(bytes);
    *h = (Header) {bytes, CUSTOM, 0, 0, (uint64_t) function};
    if (frame) *(Frame*) (h + 1) = *frame;
    publish(bytes);
}

#include "state.h"
#include "fences.h"

static bool verify;
static _Atomic uint64_t compared, mismatched;
/** Asks the driver a question the mirror has just answered. */
static void compare(uint32_t id, const Frame* before, const Frame* after) {
    if (id == F_glGetError || id == F_glGetTexLevelParameteriv || id == F_glGetTextureLevelParameteriv
            || id == F_glGetQueryObjectiv || id == F_glGetQueryObjectuiv || id == F_glGetQueryObjecti64v || id == F_glGetQueryObjectui64v) return;
    Frame q = *before; int32_t truth[4] = {0}; const uint8_t* told; size_t size;
    if (id == F_glGetIntegerv) { told = (const uint8_t*) before->x[1]; size = 4u * (size_t) value_count((uint32_t) before->x[0]); q.x[1] = (uint64_t) truth; }
    else if (id == F_glGetBooleanv) { told = (const uint8_t*) before->x[1]; size = before->x[0] == 0x0C23 ? 4 : 1; q.x[1] = (uint64_t) truth; }
    else if (id == F_glGetIntegeri_v) { told = (const uint8_t*) before->x[2]; size = 4; q.x[2] = (uint64_t) truth; }
    else if (id == F_glGetBooleani_v) { told = (const uint8_t*) before->x[2]; size = (uint32_t) before->x[0] == 0x0C23 ? 4 : 1; q.x[2] = (uint64_t) truth; }
    else if (id == F_glGetFloati_v) { told = (const uint8_t*) before->x[2]; size = 16; q.x[2] = (uint64_t) truth; }
    else if (id == F_glGetInteger64i_v) { told = (const uint8_t*) before->x[2]; size = 8; q.x[2] = (uint64_t) truth; }
    else if (id == F_glGetNamedFramebufferAttachmentParameteriv) { told = (const uint8_t*) before->x[3]; size = 4; q.x[3] = (uint64_t) truth; }
    else if (id == F_glGetUniformfv || id == F_glGetUniformiv) {
        int32_t whole[16]; Value* v = value_of((uint32_t) before->x[0], (int32_t) before->x[1], false);
        q.x[2] = (uint64_t) whole; synchronous(id, &q, NULL);
        atomic_fetch_add(&compared, 1);
        if (v && memcmp(whole, (const void*) before->x[2], v->count * 4u) && atomic_fetch_add(&mismatched, 1) < 200)
            fprintf(stderr, "Auram GL mismatch: %s(%u, %u) said %g, driver %g\n", info[id].name, (uint32_t) before->x[0], (uint32_t) before->x[1], *(const float*) before->x[2], *(const float*) whole);
        return;
    }
    else { told = (const uint8_t*) &after->x[0]; size = id == F_glIsEnabled || id == F_glIsEnabledi ? 1 : 4; }
    synchronous(id, &q, NULL);
    if (told == (const uint8_t*) &after->x[0]) truth[0] = (int32_t) (size == 4 ? q.x[0] : q.x[0] & 255);
    atomic_fetch_add(&compared, 1);
    if (memcmp(told, truth, size) && atomic_fetch_add(&mismatched, 1) < 200) {
        int32_t said = 0; memcpy(&said, told, size < 4 ? size : 4);
        fprintf(stderr, "Auram GL mismatch: %s(0x%04X, %u) said %d, driver %d\n", info[id].name, (uint32_t) before->x[0], (uint32_t) before->x[1], said, truth[0]);
    }
}
void glt_verify(int on) { verify = on; }

void glt_dispatch(uint32_t id, Frame* f, const uint8_t* st) {
    const Info* i = &info[id];
    if (verify) {
        Frame before = *f;
        if (local(id, f, st)) { compare(id, &before, f); return; }
    } else if (local(id, f, st)) return;
    Part parts[4]; int count = 0; int64_t extra = 0;
    int kind = i->kind;
    if (kind == PIXELS) kind = pixels(id, f, st, parts, &count);
    else if (kind == COPY) count = copy_parts(id, f, st, parts);
    else if (kind == READS) kind = packing() ? ASYNC : SYNC;
    for (int k = 0; k < count; k++) {
        if (parts[k].arg < 8) parts[k].from = (const uint8_t*) f->x[parts[k].arg];
        if (!parts[k].from || parts[k].bytes <= 0) { parts[k].bytes = 0; continue; }
        if (parts[k].bytes > MAX_COPY) { kind = SYNC; break; }
        extra += (parts[k].bytes + 15) & ~15;
    }
    if (kind == SYNC || extra > MAX_COPY) { synchronous(id, f, st); return; }
    uint32_t bytes = (uint32_t) (sizeof(Header) + sizeof(Frame) + i->stack + extra);
    Header* h = reserve(bytes);
    *h = (Header) {bytes, (uint16_t) id, 0, i->stack, 0};
    Frame* copy = (Frame*) (h + 1);
    *copy = *f;
    uint8_t* tail = (uint8_t*) (copy + 1);
    if (i->stack) memcpy(tail, st, i->stack);
    uint8_t* payload = tail + i->stack;
    for (int k = 0; k < count; k++) {
        if (!parts[k].bytes) continue;
        memcpy(payload, parts[k].from, (size_t) parts[k].bytes);
        if (parts[k].arg < 8) copy->x[parts[k].arg] = (uint64_t) payload;
        else *(uint64_t*) (tail + parts[k].arg - 8) = (uint64_t) payload - (uint64_t) parts[k].back;
        payload += (parts[k].bytes + 15) & ~15;
    }
    publish(bytes);
}

/** Moves the calling thread's current context to the worker. */
int glt_begin(void) {
    if (glt_owner || !(context = CGLGetCurrentContext())) return 0;
    if (!ring) {
        if (posix_memalign((void**) &ring, 16384, RING)) return 0;
        work = dispatch_semaphore_create(0); answer = dispatch_semaphore_create(0);
        pthread_create(&worker, NULL, run, NULL);
    }
    state_reset();
    CGLRetainContext(context);
    ((void (*)(void)) glt_real[F_glFlush])();
    CGLSetCurrentContext(NULL);
    forget_all_adopted();
    handOver(context);
    uint64_t self; __asm__("mrs %0, TPIDRRO_EL0" : "=r"(self));
    glt_owner = self & ~7ull;
    return 1;
}

static uint32_t framesQueued;
static _Atomic uint32_t framesDone;
static void count_frame(Frame* f) { (void) f; atomic_fetch_add(&framesDone, 1); }
/** Marks the end of a frame and waits until the worker has finished the one before it. A longer queue only adds lag. */
void glt_frame(void) {
    if (!redirected()) return;
    custom(count_frame, NULL);
    framesQueued++;
    for (uint32_t i = 0; framesQueued - atomic_load(&framesDone) > 1; i++) {
        if (i < SPINS) relax();
        else usleep(50);
    }
}

/** Finishes queued calls and gives the context back to the thread that lent it. */
int glt_end(void) {
    uint64_t self; __asm__("mrs %0, TPIDRRO_EL0" : "=r"(self));
    if (!glt_owner || glt_owner != (self & ~7ull)) return 0;
    Frame none = {0};
    synchronous(F_glFlush, &none, NULL);
    handOver(NULL);
    glt_owner = 0;
    CGLSetCurrentContext(context);
    CGLReleaseContext(context);
    return 1;
}

/** Writes and resets the number of waiting calls per function. */
void glt_report(const char* path) {
    FILE* file = fopen(path, "w");
    if (!file) return;
    fprintf(file, "compared %llu mismatched %llu\n", atomic_load(&compared), atomic_load(&mismatched));
    fprintf(file, "waited %.3f ms, fences %.3f ms, worker busy %.3f ms\n", atomic_exchange(&waitNanos, 0) / 1e6, atomic_exchange(&fenceNanos, 0) / 1e6, atomic_exchange(&busyNanos, 0) / 1e6);
    for (int i = 0; i < FUNCTIONS; i++) {
        uint64_t n = atomic_exchange(&syncCount[i], 0);
        if (n) fprintf(file, "%llu %s %.3f ms\n", n, info[i].name, waitedOn[i] / 1e6);
        waitedOn[i] = 0;
    }
    for (int i = 0; i < 512; i++) if (queries[i].count) { fprintf(file, "%llu %s 0x%04X\n", queries[i].count, info[queries[i].id].name, queries[i].name); queries[i].count = 0; }
    fclose(file);
}

/** Loads the driver that this library stands in front of. Nothing else here works before that. */
int glt_open(const char* path) {
    void* library = dlopen(path, RTLD_NOW | RTLD_LOCAL);
    if (!library) { fprintf(stderr, "Auram GL: %s\n", dlerror()); return 0; }
    for (int i = 0; i < FUNCTIONS; i++) glt_real[i] = dlsym(library, info[i].name);
    return glt_real[F_glGetIntegerv] != NULL;
}
