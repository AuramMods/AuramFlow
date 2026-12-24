// A fence made on the calling thread is a slot that the worker fills in. Other threads wait for the real fence.
static Slot slots[4096];
static uint32_t nextSlot;

static inline bool redirected(void) {
    uint64_t self; __asm__("mrs %0, TPIDRRO_EL0" : "=r"(self));
    return glt_owner == (self & ~7ull);
}
static inline Slot* slot_of(void* sync) {
    return (uint8_t*) sync >= (uint8_t*) slots && (uint8_t*) sync < (uint8_t*) (slots + 4096) ? (Slot*) sync : NULL;
}
static void* real_of(void* sync) {
    Slot* s = slot_of(sync);
    if (!s) return sync;
    void* real;
    while (!(real = atomic_load(&s->real)) && atomic_load(&s->used)) pthread_yield_np();
    return real;
}
#define REAL(type, name, ...) ((type (*)(__VA_ARGS__)) glt_real[F_##name])

enum { UNWATCHED = 1, DROPPED = 2 };
/** The worker watches a fence while another thread may delete it. Whoever is done last frees it. */
static void leave(Slot* s, uint8_t as) {
    if ((atomic_fetch_or(&s->left, as) | as) != (UNWATCHED | DROPPED)) return;
    void* real = atomic_exchange(&s->real, NULL);
    if (real) REAL(void, glDeleteSync, void*)(real);
    atomic_store(&s->used, false);
}
static void watch(Slot* s) { pending[nextPending++ & 4095] = s; }
static void make_fence(Frame* f) {
    Slot* s = (Slot*) f->x[0];
    void* real = REAL(void*, glFenceSync, uint32_t, uint32_t)((uint32_t) f->x[1], (uint32_t) f->x[2]);
    if (!real) {
        // Nothing can be waited for. Count it as done, so that no caller gets stuck on it.
        atomic_store(&s->signaled, true);
        leave(s, UNWATCHED);
    }
    atomic_store(&s->real, real ? real : (void*) 1);
    if (real) watch(s);
}
/**
 * Runs between the worker's other calls and while it is idle. One context's work finishes in order, so only the oldest
 * of the caller's fences needs asking about. Fences from other threads have their own order.
 * Flushing here would split the render pass in progress, so only an idle worker may do it.
 */
static void watch_fences(bool idle) {
    if (!workerHasContext || firstPending == nextPending) { if (idle) relax(); return; }
    uint64_t now = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
    if (!idle && now - lastWatch < (atomic_load(&wanted) ? 20000 : 100000)) return;
    lastWatch = now;
    bool blocked = false;
    uint32_t to = firstPending;
    for (uint32_t i = firstPending; i != nextPending; i++) {
        Slot* s = pending[i & 4095];
        bool done = (s->foreign || !blocked) && REAL(uint32_t, glClientWaitSync, void*, uint32_t, uint64_t)(atomic_load(&s->real),
                idle, idle && atomic_load(&wanted) == s ? 100000 : 0) != 0x911B;
        if (!done) {
            blocked |= !s->foreign;
            pending[to++ & 4095] = s;
            continue;
        }
        atomic_store(&s->signaled, true);
        if (atomic_load(&wanted) == s) atomic_store(&wanted, NULL);
        leave(s, UNWATCHED);
    }
    nextPending = to;
}
static void flush_for(Frame* f) { (void) f; REAL(void, glFlush, void)(); }
static void watch_adopted(Frame* f) { watch((Slot*) f->x[0]); }
static bool unwatch(Slot* s) {
    uint32_t to = firstPending;
    for (uint32_t i = firstPending; i != nextPending; i++) if (pending[i & 4095] != s) pending[to++ & 4095] = pending[i & 4095];
    bool found = to != nextPending;
    nextPending = to;
    return found;
}
static void drop_fence(Frame* f) {
    Slot* s = (Slot*) f->x[0];
    if (unwatch(s)) leave(s, UNWATCHED);
    leave(s, DROPPED);
}
/** A caller that asks for a flush gets one, once for each fence, as it would from the driver. */
static bool signaled(Slot* s, uint32_t flags) {
    if (atomic_load(&s->signaled)) return true;
    if (flags & 1 && !atomic_exchange(&s->flushed, true)) custom(flush_for, NULL);
    return false;
}

static struct { void* real; Slot* slot; } adopted[64];
static uint32_t adopt_at(void* real) { return (uint32_t) ((uint64_t) real >> 4) * 2654435761u >> 26; }
static Slot* free_slot(void) {
    for (int i = 0; i < 4096; i++) {
        Slot* s = &slots[nextSlot++ & 4095];
        if (atomic_exchange(&s->used, true)) continue;
        atomic_store(&s->real, NULL); atomic_store(&s->signaled, false); atomic_store(&s->flushed, false); atomic_store(&s->left, 0);
        s->foreign = false;
        return s;
    }
    return NULL;
}
static void let_go(Frame* f) { Slot* s = (Slot*) f->x[0]; unwatch(s); atomic_store(&s->real, NULL); atomic_store(&s->used, false); }
/** Another thread's fence gets a slot too, so that polling it never waits. */
static Slot* adopt(void* real) {
    uint32_t i = adopt_at(real);
    if (adopted[i].real == real) return adopted[i].slot;
    Slot* s = free_slot();
    if (!s) return NULL;
    if (adopted[i].slot) custom(let_go, &(Frame) {{(uint64_t) adopted[i].slot}, {0}});
    atomic_store(&s->real, real);
    s->foreign = true;
    adopted[i].real = real; adopted[i].slot = s;
    custom(watch_adopted, &(Frame) {{(uint64_t) s}, {0}});
    return s;
}
/** Handles deleted while the worker was away can come back as new fences. */
static void forget_all_adopted(void) {
    for (int i = 0; i < 64; i++) {
        if (adopted[i].slot) custom(let_go, &(Frame) {{(uint64_t) adopted[i].slot}, {0}});
        adopted[i].real = NULL; adopted[i].slot = NULL;
    }
}
static void forget_adopted(void* real) {
    uint32_t i = adopt_at(real);
    if (adopted[i].real != real) return;
    custom(let_go, &(Frame) {{(uint64_t) adopted[i].slot}, {0}});
    adopted[i].real = NULL; adopted[i].slot = NULL;
}

__attribute__((visibility("default"))) void* glFenceSync(uint32_t condition, uint32_t flags) {
    if (!redirected()) return REAL(void*, glFenceSync, uint32_t, uint32_t)(condition, flags);
    Slot* s = free_slot();
    if (s) { custom(make_fence, &(Frame) {{(uint64_t) s, condition, flags}, {0}}); return s; }
    uint64_t real; ask(F_glFenceSync, condition, flags, 0, &real);
    return (void*) real;
}
__attribute__((visibility("default"))) uint32_t glClientWaitSync(void* sync, uint32_t flags, uint64_t timeout) {
    Slot* s = slot_of(sync);
    if (!redirected()) {
        if (s && atomic_load(&s->signaled)) return 0x911A;
        // The worker may not have reached this fence yet. Asking about it must not wait for the worker.
        if (s && !timeout && !atomic_load(&s->real)) return 0x911B;
        return REAL(uint32_t, glClientWaitSync, void*, uint32_t, uint64_t)(real_of(sync), flags, timeout);
    }
    if (!s && sync) s = adopt(sync);
    if (s && atomic_load(&s->signaled)) return 0x911A;
    if (s && !timeout) return signaled(s, flags) ? 0x911A : 0x911B;
    if (s) {
        uint64_t start = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
        atomic_store(&wanted, s);
        publish(0);
        for (uint32_t i = 0; !atomic_load(&s->signaled); i++) {
            if (i < SPINS) { relax(); continue; }
            if (clock_gettime_nsec_np(CLOCK_UPTIME_RAW) - start >= timeout) break;
            usleep(50);
        }
        atomic_store(&wanted, NULL);
        atomic_fetch_add(&fenceNanos, clock_gettime_nsec_np(CLOCK_UPTIME_RAW) - start);
        return atomic_load(&s->signaled) ? 0x911C : 0x911B;
    }
    uint64_t result; ask(F_glClientWaitSync, (uint64_t) real_of(sync), flags, timeout, &result);
    return (uint32_t) result;
}
static void wait_fence(Frame* f) { REAL(void, glWaitSync, void*, uint32_t, uint64_t)(real_of((void*) f->x[0]), (uint32_t) f->x[1], f->x[2]); }
__attribute__((visibility("default"))) void glWaitSync(void* sync, uint32_t flags, uint64_t timeout) {
    if (!redirected()) REAL(void, glWaitSync, void*, uint32_t, uint64_t)(real_of(sync), flags, timeout);
    else custom(wait_fence, &(Frame) {{(uint64_t) sync, flags, timeout}, {0}});
}
static void delete_real(Frame* f) { REAL(void, glDeleteSync, void*)((void*) f->x[0]); }
__attribute__((visibility("default"))) void glDeleteSync(void* sync) {
    Slot* s = slot_of(sync);
    if (redirected() && !s) forget_adopted(sync);
    if (redirected()) custom(s ? drop_fence : delete_real, &(Frame) {{(uint64_t) sync}, {0}});
    else if (s) { real_of(sync); leave(s, DROPPED); }
    else REAL(void, glDeleteSync, void*)(sync);
}
__attribute__((visibility("default"))) void glGetSynciv(void* sync, uint32_t name, int32_t count, int32_t* length, int32_t* values) {
    if (!redirected()) { REAL(void, glGetSynciv, void*, uint32_t, int32_t, int32_t*, int32_t*)(real_of(sync), name, count, length, values); return; }
    Slot* s = slot_of(sync);
    if (s && name == 0x9114 && count > 0) { *values = signaled(s, 0) ? 0x9119 : 0x9118; if (length) *length = 1; return; }
    Frame q = {{(uint64_t) real_of(sync), name, (uint32_t) count, (uint64_t) length, (uint64_t) values}, {0}};
    synchronous(F_glGetSynciv, &q, NULL);
}
__attribute__((visibility("default"))) uint8_t glIsSync(void* sync) {
    if (slot_of(sync)) return atomic_load(&slot_of(sync)->used);
    if (!redirected()) return REAL(uint8_t, glIsSync, void*)(sync);
    uint64_t r; ask(F_glIsSync, (uint64_t) sync, 0, 0, &r); return (uint8_t) r;
}
