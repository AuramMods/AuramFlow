// Mirrors state on the calling thread, so that asking what is bound does not have to wait for the worker.
// A value is either known or unknown. Setters store the new value or forget it. Unknown values are asked for once.
#define UNITS 96
#define INDEXED 64
#define UNKNOWN INT32_MIN
#define NAMES (1 << 20)

static int64_t unpackBuffer, unpackAlignment, unpackRowLength, unpackSkipRows, unpackSkipPixels, unpackImageHeight, unpackSkipImages;

typedef struct { uint32_t target, query; int32_t bound; } Buffer;
static Buffer buffers[] = {
    {0x8892, 0x8894}, {0x8893, 0x8895}, {0x88EB, 0x88ED}, {0x88EC, 0x88EF}, {0x8A11, 0x8A28}, {0x90D2, 0x90D3}, {0x8F3F, 0x8F43},
    {0x90EE, 0x90EF}, {0x80EE, 0x80EF}, {0x8F36, 0x8F36}, {0x8F37, 0x8F37}, {0x8C2A, 0x8C2A}, {0x92C0, 0x92C1}, {0x9192, 0x9193}, {0x8C8E, 0x8C8F}};
#define BUFFERS (sizeof buffers / sizeof *buffers)
enum { ELEMENTS = 1 };
static const uint32_t textureTargets[][2] = {
    {0x0DE1, 0x8069}, {0x806F, 0x806A}, {0x8C1A, 0x8C1D}, {0x8513, 0x8514}, {0x84F5, 0x84F6}, {0x8C2A, 0x8C2C}, {0x9100, 0x9104}, {0x0DE0, 0x8068},
    {0x8C18, 0x8C1C}, {0x9009, 0x900A}, {0x9102, 0x9105}};
#define TARGETS (sizeof textureTargets / sizeof *textureTargets)

static int32_t program, activeTexture, vertexArray, drawFramebuffer, readFramebuffer, renderbuffer;
static int32_t textures[UNITS][TARGETS], samplers[UNITS];
static int32_t uniformBuffers[INDEXED], storageBuffers[INDEXED], images[16][6];
static int64_t ranges[2][INDEXED][2];
static float viewports[16][4];
static bool viewportKnown[16];
static uint8_t* targetOf;
/** Single values, keyed by the enum that reads them. */
typedef struct { uint32_t key; uint8_t count; bool known; int32_t v[4]; } Cell;
static Cell cells[256];
/** Capabilities: bit 0 known, bit 1 enabled, for the whole cap and for each draw buffer. */
typedef struct { uint32_t cap; int8_t all; int8_t each[16]; } Cap;
static Cap caps[64];
static int8_t colorMask[16][4];

static Cell* cell(uint32_t key) {
    for (uint32_t i = key * 2654435761u >> 24;; i = (i + 1) & 255) {
        if (cells[i].key == key) return &cells[i];
        if (!cells[i].key) { cells[i].key = key; return &cells[i]; }
    }
}
static void put(uint32_t key, int count, int32_t a, int32_t b, int32_t c, int32_t d) { *cell(key) = (Cell) {key, (uint8_t) count, true, {a, b, c, d}}; }
static void forget(uint32_t key) { cell(key)->known = false; }
static Cap* cap(uint32_t name) {
    for (int i = 0; i < 64; i++) {
        if (caps[i].cap == name) return &caps[i];
        if (!caps[i].cap) { caps[i].cap = name; caps[i].all = -1; memset(caps[i].each, -1, 16); return &caps[i]; }
    }
    return NULL;
}
static int target_index(uint32_t target) { for (int i = 0; i < (int) TARGETS; i++) if (textureTargets[i][0] == target) return i; return -1; }

/** Integers that depend only on the driver, so one answer lasts. */
static bool constant(uint32_t p) {
    switch (p) {
        case 0x0D33: case 0x8073: case 0x88FF: case 0x851C: case 0x8872: case 0x8B4C: case 0x8B4D: case 0x8824: case 0x8CDF: case 0x821B: case 0x821C:
        case 0x821D: case 0x9126: case 0x8A34: case 0x90DF: case 0x8A2F: case 0x8A30: case 0x90DD: case 0x90DE: case 0x8869: case 0x8F38: case 0x90EB:
        case 0x8D57: case 0x84E8: case 0x80E8: case 0x80E9: case 0x919F: case 0x8C2B: case 0x9122: case 0x9125: case 0x826E: case 0x8B4A: case 0x8B49: return true;
    }
    return false;
}
/** Integers whose every setter is handled in observe(). */
static bool tracked(uint32_t p) {
    switch (p) {
        case 0x8E4F: case 0x0CF0: case 0x0CF1: case 0x0D00: case 0x0D01: case 0x0BA2: case 0x0C10: case 0x0B74: case 0x0B45: case 0x0B46: case 0x80C9: case 0x80CB: case 0x80C8: case 0x80CA: case 0x8009: case 0x883D:
        case 0x0CF5: case 0x0CF2: case 0x0CF3: case 0x0CF4: case 0x806E: case 0x806D: case 0x0D05: case 0x0D02: case 0x0D03: case 0x0D04: case 0x806C: case 0x806B:
        case 0x0B72: case 0x0B92: case 0x0B97: case 0x0B93: case 0x0B98: case 0x0B94: case 0x0B95: case 0x0B96: case 0x8CA3: case 0x8CA4: case 0x8CA5:
        case 0x8800: case 0x8801: case 0x8802: case 0x8803: case 0x0B91: case 0x0C22: case 0x0B73: return true;
    }
    return false;
}
static int value_count(uint32_t p) { return p == 0x0BA2 || p == 0x0C10 || p == 0x0C22 ? 4 : 1; }

/** Uniform locations hold until their program is linked again. */
typedef struct { uint32_t program, link; int32_t location; char name[52]; } Location;
static Location locations[8192];
static uint32_t links[65536];
static Location* location(uint32_t of, const char* name) {
    size_t length = strlen(name);
    if (!of || of >= 65536 || length >= sizeof locations->name) return NULL;
    uint32_t h = of * 2654435761u; for (size_t i = 0; i < length; i++) h = (h ^ (uint8_t) name[i]) * 16777619u;
    return &locations[(h ^ h >> 15) & 8191];
}
/** Texture level sizes hold until any texture's storage changes. */
typedef struct { uint32_t texture, level, name, era; int32_t value; } Level;
static Level levels[1024];
static uint32_t textureEra = 1;
static uint16_t* eraOf;
static uint32_t era(uint32_t texture) { return textureEra + (texture < NAMES ? eraOf[texture] : 0u); }
/** The last value written to a uniform that something has read back. */
typedef struct { uint32_t program, link; int32_t location; uint8_t count, known, integer; int32_t v[16]; } Value;
static Value values[1024];
static Value* value_of(uint32_t of, int32_t at, bool create) {
    uint32_t i = (of * 2654435761u ^ (uint32_t) at * 40503u) >> 22;
    for (int n = 0; n < 8; n++, i = (i + 1) & 1023) {
        if (values[i].program == of && values[i].location == at) return &values[i];
        if (!values[i].program) { if (!create) return NULL; values[i] = (Value) {of, 0, at, 0, 0, 0, {0}}; return &values[i]; }
    }
    return NULL;
}
static void write_uniform(uint32_t kind, const Frame* f) {
    int at = kind & 32 ? 1 : 0; int32_t of = kind & 32 ? (int32_t) f->x[0] : program, where = (int32_t) f->x[at];
    int size = kind & 31;
    if (of == UNKNOWN) { memset(values, 0, sizeof values); return; }
    if (of <= 0 || where < 0) return;
    int32_t count = kind & 64 ? (int32_t) f->x[at + 1] : 1;
    const int32_t* from = kind & 64 ? (const int32_t*) f->x[at + (kind & 128 ? 3 : 2)] : NULL;
    bool transposed = kind & 128 && (f->x[at + 2] & 255);
    for (int32_t i = 0; i < count && i < 512; i++) {
        Value* v = value_of((uint32_t) of, where + i, false);
        if (!v) continue;
        v->known = !transposed; v->link = links[(uint32_t) of & 65535]; v->count = (uint8_t) size; v->integer = (kind & 256) != 0;
        if (from) memcpy(v->v, from + i * size, 4u * (size_t) size);
        else for (int k = 0; k < size; k++) { if (kind & 256) v->v[k] = (int32_t) f->x[at + 1 + k]; else memcpy(&v->v[k], &f->d[k], 4); }
    }
}
/** Framebuffer answers hold until something is attached to that framebuffer. */
// Two bits per attachment: untouched since the hand-over, filled or empty. Colors 0 to 3, depth, then stencil.
// The top bit marks a change that none of this describes.
static uint16_t attached[65536], holding[65536];
typedef struct { uint32_t framebuffer, target, era; int32_t value; uint16_t holding; } Status;
static Status statuses[256];
typedef struct { uint32_t framebuffer, attachment, name, era; int32_t value; } Attachment;
static Attachment attachments[256];
/** A query's result, fetched by the worker once the GPU has it. */
typedef struct { uint32_t started; _Atomic uint32_t finished; _Atomic bool polling; _Atomic uint64_t result; } Query;
static Query results[65536];


static void state_reset(void) {
    void (*get)(uint32_t, int32_t*) = (void (*)(uint32_t, int32_t*)) glt_real[F_glGetIntegerv];
    int32_t v;
    get(0x88EF, &v); unpackBuffer = v;
    get(0x0CF5, &v); unpackAlignment = v;
    get(0x0CF2, &v); unpackRowLength = v;
    get(0x0CF3, &v); unpackSkipRows = v;
    get(0x0CF4, &v); unpackSkipPixels = v;
    get(0x806E, &v); unpackImageHeight = v;
    get(0x806D, &v); unpackSkipImages = v;
    get(0x84E0, &v); activeTexture = v - 0x84C0;
    if (!eraOf) eraOf = calloc(NAMES, 2);
    if (!targetOf) targetOf = calloc(NAMES, 1);
    else memset(targetOf, 0, NAMES);
    program = vertexArray = drawFramebuffer = readFramebuffer = renderbuffer = UNKNOWN;
    for (int u = 0; u < UNITS; u++) { samplers[u] = UNKNOWN; for (int t = 0; t < (int) TARGETS; t++) textures[u][t] = UNKNOWN; }
    for (int i = 0; i < INDEXED; i++) uniformBuffers[i] = storageBuffers[i] = UNKNOWN;
    for (int i = 0; i < 16; i++) for (int k = 0; k < 6; k++) images[i][k] = UNKNOWN;
    for (int i = 0; i < (int) BUFFERS; i++) buffers[i].bound = UNKNOWN;
    memset(locations, 0, sizeof locations); textureEra++;
    memset(cells, 0, sizeof cells); memset(caps, 0, sizeof caps); memset(colorMask, -1, sizeof colorMask); memset(viewportKnown, 0, sizeof viewportKnown);
    memset(values, 0, sizeof values); memset(statuses, 0, sizeof statuses); memset(attachments, 0, sizeof attachments); memset(holding, 0, sizeof holding);
}

static void ask(uint32_t id, uint64_t a, uint64_t b, uint64_t c, uint64_t* result);
static void bind_buffer(uint32_t target, int32_t name) {
    for (int i = 0; i < (int) BUFFERS; i++) if (buffers[i].target == target) buffers[i].bound = name;
    if (target == 0x88EC) unpackBuffer = (uint32_t) name;
}
static void bind_indexed(uint32_t target, uint32_t index, int32_t name, int64_t start, int64_t size) {
    int32_t* slots = target == 0x8A11 ? uniformBuffers : target == 0x90D2 ? storageBuffers : NULL;
    if (!slots || index >= INDEXED) return;
    slots[index] = name;
    ranges[slots == storageBuffers][index][0] = name ? start : 0;
    ranges[slots == storageBuffers][index][1] = name ? size : 0;
}
static void bind_unit(uint32_t unit, int32_t name) {
    if (unit >= UNITS) return;
    if (!name) { memset(textures[unit], 0, sizeof textures[unit]); return; }
    if (name > 0 && name < NAMES && !targetOf[name]) {
        // Asked once for each texture's lifetime.
        int32_t target = 0; ask(F_glGetTextureParameteriv, (uint32_t) name, 0x1006, (uint64_t) &target, NULL);
        targetOf[name] = (uint8_t) (target_index((uint32_t) target) + 1);
    }
    int known = name > 0 && name < NAMES ? targetOf[name] : 0;
    if (known) textures[unit][known - 1] = name;
    else for (int t = 0; t < (int) TARGETS; t++) textures[unit][t] = UNKNOWN;
}

/** Updates the mirror before a call is queued. */
static void observe(uint32_t id, const Frame* f) {
    const uint64_t* x = f->x;
#define I(n) ((int32_t) x[n])
#define U(n) ((uint32_t) x[n])
#define EACH(n) for (int32_t i = 0, name; i < I(0) && x[n] && ((name = ((const int32_t*) x[n])[i]), 1); i++)
    switch (id) {
        case F_glUseProgram: program = I(0); break;
        case F_glActiveTexture: activeTexture = I(0) - 0x84C0; break;
        case F_glBindVertexArray: vertexArray = I(0); buffers[ELEMENTS].bound = UNKNOWN; break;
        case F_glDeleteVertexArrays: EACH(1) if (name == vertexArray) { vertexArray = 0; buffers[ELEMENTS].bound = UNKNOWN; } break;
        case F_glVertexArrayElementBuffer: buffers[ELEMENTS].bound = UNKNOWN; break;
        case F_glBindFramebuffer: case F_glBindFramebufferEXT:
            if (U(0) != 0x8CA8) drawFramebuffer = I(1);
            if (U(0) != 0x8CA9) readFramebuffer = I(1);
            break;
        case F_glDeleteFramebuffers: case F_glDeleteFramebuffersEXT:
            EACH(1) { if (name == drawFramebuffer) drawFramebuffer = 0; if (name == readFramebuffer) readFramebuffer = 0; } break;
        case F_glBindRenderbuffer: renderbuffer = I(1); break;
        case F_glDeleteRenderbuffers: renderbuffer = UNKNOWN; break;

        case F_glBindBuffer: case F_glBindBufferARB: bind_buffer(U(0), I(1)); break;
        case F_glBindBufferBase: case F_glBindBufferBaseEXT: bind_buffer(U(0), I(2)); bind_indexed(U(0), U(1), I(2), 0, 0); break;
        case F_glBindBufferRange: case F_glBindBufferRangeEXT: bind_buffer(U(0), I(2)); bind_indexed(U(0), U(1), I(2), (int64_t) x[3], (int64_t) x[4]); break;
        case F_glBindBuffersBase: for (int32_t i = 0; i < I(2); i++) bind_indexed(U(0), U(1) + i, x[3] ? ((const int32_t*) x[3])[i] : 0, 0, 0); break;
        case F_glBindBuffersRange:
            for (int32_t i = 0; i < I(2); i++) bind_indexed(U(0), U(1) + i, x[3] ? ((const int32_t*) x[3])[i] : 0,
                x[3] ? ((const int64_t*) x[4])[i] : 0, x[3] ? ((const int64_t*) x[5])[i] : 0);
            break;
        case F_glDeleteBuffers: case F_glDeleteBuffersARB:
            EACH(1) {
                for (int b = 0; b < (int) BUFFERS; b++) if (buffers[b].bound == name) buffers[b].bound = UNKNOWN;
                for (int b = 0; b < INDEXED; b++) { if (uniformBuffers[b] == name) uniformBuffers[b] = UNKNOWN; if (storageBuffers[b] == name) storageBuffers[b] = UNKNOWN; }
                if (name == unpackBuffer) unpackBuffer = 0;
            } break;

        case F_glBindTexture: {
            int t = target_index(U(0));
            if (t >= 0 && activeTexture >= 0 && activeTexture < UNITS) textures[activeTexture][t] = I(1);
            if (t >= 0 && I(1) > 0 && I(1) < NAMES) targetOf[I(1)] = (uint8_t) (t + 1);
            break;
        }
        case F_glBindTextureUnit: bind_unit(U(0), I(1)); break;
        case F_glBindTextures: for (int32_t i = 0; i < I(1); i++) bind_unit(U(0) + i, x[2] ? ((const int32_t*) x[2])[i] : 0); break;
        case F_glDeleteTextures:
            EACH(1) {
                if (name <= 0) continue;
                if (name < NAMES) { targetOf[name] = 0; eraOf[name]++; }
                for (int u = 0; u < UNITS; u++) for (int t = 0; t < (int) TARGETS; t++) if (textures[u][t] == name) textures[u][t] = 0;
                for (int k = 0; k < 16; k++) if (images[k][0] == name) for (int q = 0; q < 6; q++) images[k][q] = UNKNOWN;
            } break;
        case F_glBindSampler: if (U(0) < UNITS) samplers[U(0)] = I(1); break;
        case F_glBindSamplers: for (int32_t i = 0; i < I(1); i++) if (U(0) + i < UNITS) samplers[U(0) + i] = x[2] ? ((const int32_t*) x[2])[i] : 0; break;
        case F_glDeleteSamplers: EACH(1) for (int u = 0; u < UNITS; u++) if (samplers[u] == name) samplers[u] = 0; break;
        case F_glBindImageTexture:
            if (U(0) < 16) {
                int32_t* m = images[U(0)]; m[0] = I(1); m[1] = I(2); m[2] = (I(3) & 255) != 0; m[3] = I(4); m[4] = I(5); m[5] = I(6);
                // An empty slot goes back to its defaults.
                if (!m[0]) { m[1] = m[2] = m[3] = 0; m[4] = 0x88B8; m[5] = 0x8229; }
            } break;
        case F_glBindImageTextures: case F_glBindImageTextureEXT: for (int i = 0; i < 16; i++) for (int k = 0; k < 6; k++) images[i][k] = UNKNOWN; break;

        case F_glEnable: case F_glDisable: { Cap* c = cap(U(0)); int8_t v = id == F_glEnable; if (c) { c->all = v; memset(c->each, v, 16); } break; }
        case F_glEnablei: case F_glDisablei: case F_glEnableIndexedEXT: case F_glDisableIndexedEXT: {
            Cap* c = cap(U(0)); if (c) { int8_t v = id == F_glEnablei || id == F_glEnableIndexedEXT; if (U(1) < 16) c->each[U(1)] = v; if (!U(1)) c->all = v; } break; }
        case F_glColorMask: for (int i = 0; i < 16; i++) for (int k = 0; k < 4; k++) colorMask[i][k] = (x[k] & 255) != 0; break;
        case F_glColorMaski: case F_glColorMaskIndexedEXT: if (U(0) < 16) for (int k = 0; k < 4; k++) colorMask[U(0)][k] = (x[k + 1] & 255) != 0; break;
        case F_glDepthMask: put(0x0B72, 1, (x[0] & 255) != 0, 0, 0, 0); break;
        case F_glDepthFunc: put(0x0B74, 1, I(0), 0, 0, 0); break;
        case F_glCullFace: put(0x0B45, 1, I(0), 0, 0, 0); break;
        case F_glFrontFace: put(0x0B46, 1, I(0), 0, 0, 0); break;
        case F_glViewport:
            put(0x0BA2, 4, I(0), I(1), I(2), I(3));
            for (int i = 0; i < 16; i++) { for (int k = 0; k < 4; k++) viewports[i][k] = (float) I(k); viewportKnown[i] = I(2) <= 16384 && I(3) <= 16384; } break;
        case F_glViewportIndexedf: {
            uint32_t i = U(0);
            if (!i) { float v[4]; for (int k = 0; k < 4; k++) memcpy(&v[k], &f->d[k], 4); put(0x0BA2, 4, (int32_t) lrintf(v[0]), (int32_t) lrintf(v[1]), (int32_t) lrintf(v[2]), (int32_t) lrintf(v[3])); }
            if (i < 16) { for (int k = 0; k < 4; k++) memcpy(&viewports[i][k], &f->d[k], 4); viewportKnown[i] = true; } break; }
        case F_glViewportArrayv: case F_glViewportIndexedfv: forget(0x0BA2); memset(viewportKnown, 0, sizeof viewportKnown); break;
        case F_glProvokingVertex: put(0x8E4F, 1, I(0), 0, 0, 0); break;
        case F_glScissor: put(0x0C10, 4, I(0), I(1), I(2), I(3)); break;
        case F_glScissorArrayv: case F_glScissorIndexed: case F_glScissorIndexedv: forget(0x0C10); break;
        case F_glBlendFunc: put(0x80C9, 1, I(0), 0, 0, 0); put(0x80CB, 1, I(0), 0, 0, 0); put(0x80C8, 1, I(1), 0, 0, 0); put(0x80CA, 1, I(1), 0, 0, 0); break;
        case F_glBlendFuncSeparate: case F_glBlendFuncSeparateEXT:
            put(0x80C9, 1, I(0), 0, 0, 0); put(0x80C8, 1, I(1), 0, 0, 0); put(0x80CB, 1, I(2), 0, 0, 0); put(0x80CA, 1, I(3), 0, 0, 0); break;
        case F_glBlendFunci: case F_glBlendFunciARB: case F_glBlendFuncSeparatei: case F_glBlendFuncSeparateiARB:
            forget(0x80C9); forget(0x80C8); forget(0x80CB); forget(0x80CA); break;
        case F_glBlendEquation: case F_glBlendEquationEXT: put(0x8009, 1, I(0), 0, 0, 0); put(0x883D, 1, I(0), 0, 0, 0); break;
        case F_glBlendEquationSeparate: case F_glBlendEquationSeparateEXT: put(0x8009, 1, I(0), 0, 0, 0); put(0x883D, 1, I(1), 0, 0, 0); break;
        case F_glBlendEquationi: case F_glBlendEquationiARB: case F_glBlendEquationSeparatei: case F_glBlendEquationSeparateiARB: forget(0x8009); forget(0x883D); break;
        case F_glStencilFunc: case F_glStencilFuncSeparate: case F_glStencilOp: case F_glStencilOpSeparate: case F_glStencilMask: case F_glStencilMaskSeparate: case F_glClearStencil: {
            static const uint32_t all[] = {0x0B91, 0x0B92, 0x0B97, 0x0B93, 0x0B98, 0x0B94, 0x0B95, 0x0B96, 0x8CA3, 0x8CA4, 0x8CA5, 0x8800, 0x8801, 0x8802, 0x8803};
            for (int i = 0; i < 15; i++) forget(all[i]); break; }
        case F_glClearColor: case F_glClearColorIiEXT: case F_glClearColorIuiEXT: forget(0x0C22); break;
        case F_glClearDepth: case F_glClearDepthf: forget(0x0B73); break;
        case F_glPixelStoref: forget(U(0)); break;
        case F_glPixelStorei: {
            int32_t v = I(1); put(U(0), 1, v, 0, 0, 0);
            switch (U(0)) {
                case 0x0CF5: unpackAlignment = v; break; case 0x0CF2: unpackRowLength = v; break; case 0x0CF3: unpackSkipRows = v; break;
                case 0x0CF4: unpackSkipPixels = v; break; case 0x806E: unpackImageHeight = v; break; case 0x806D: unpackSkipImages = v; break;
            }
            break;
        }
    }
}

static int32_t* mirrored(uint32_t p) {
    switch (p) {
        case 0x8B8D: return &program;
        case 0x85B5: return &vertexArray;
        case 0x8CA6: return &drawFramebuffer;
        case 0x8CAA: return &readFramebuffer;
        case 0x8CA7: return &renderbuffer;
    }
    for (int i = 0; i < (int) BUFFERS; i++) if (buffers[i].query == p) return &buffers[i].bound;
    if (activeTexture >= 0 && activeTexture < UNITS) {
        if (p == 0x8919) return &samplers[activeTexture];
        for (int t = 0; t < (int) TARGETS; t++) if (textureTargets[t][1] == p) return &textures[activeTexture][t];
    }
    return NULL;
}
static int32_t* mirrored_index(uint32_t p, uint32_t index) {
    if (index < UNITS && p == 0x8919) return &samplers[index];
    if (index < INDEXED && p == 0x8A28) return &uniformBuffers[index];
    if (index < INDEXED && p == 0x90D3) return &storageBuffers[index];
    if (index < 16) switch (p) {
        case 0x8F3A: return &images[index][0]; case 0x8F3B: return &images[index][1]; case 0x8F3C: return &images[index][2];
        case 0x8F3D: return &images[index][3]; case 0x8F3E: return &images[index][4]; case 0x906E: return &images[index][5];
    }
    return NULL;
}
static void ask(uint32_t id, uint64_t a, uint64_t b, uint64_t c, uint64_t* result) {
    Frame q = {{a, b, c}, {0}};
    synchronous(id, &q, NULL);
    if (result) *result = q.x[0];
}

static bool level_value(uint32_t id, uint32_t texture, uint32_t first, uint32_t level, uint32_t name, int32_t* out) {
    Level* l = &levels[(texture * 31 + level * 7 + name) & 1023];
    if (l->texture != texture || l->level != level || l->name != name || l->era != era(texture)) {
        Frame q = {{first, level, name, (uint64_t) &l->value}, {0}};
        synchronous(id, &q, NULL);
        l->texture = texture; l->level = level; l->name = name; l->era = era(texture);
    }
    *out = l->value;
    return true;
}

static _Atomic uint32_t lateError;
static void check_error(Frame* f) {
    uint32_t error = ((uint32_t (*)(void)) glt_real[F_glGetError])();
    if (error) atomic_store(&lateError, error);
}

static void poll_query(Frame* f) {
    Query* q = &results[f->x[0]]; int32_t ready = 0; uint64_t result = 0;
    ((void (*)(uint32_t, uint32_t, int32_t*)) glt_real[F_glGetQueryObjectiv])((uint32_t) f->x[0], 0x8867, &ready);
    if (ready) {
        ((void (*)(uint32_t, uint32_t, uint64_t*)) glt_real[F_glGetQueryObjectui64v])((uint32_t) f->x[0], 0x8866, &result);
        atomic_store(&q->result, result);
        // One more than the run it belongs to, so that zero means nothing was fetched.
        atomic_store(&q->finished, (uint32_t) f->x[1] + 1);
    }
    atomic_store(&q->polling, false);
}
static void hold(uint32_t framebuffer, uint32_t attachment, uint32_t object, bool understood) {
    if (framebuffer > 65535) return;
    attached[framebuffer]++;
    int first = attachment >= 0x8CE0 && attachment < 0x8CE4 ? (int) (attachment - 0x8CE0) : attachment == 0x8D00 || attachment == 0x821A ? 4 : attachment == 0x8D20 ? 5 : -1;
    // Draw and read buffer changes come through here too. They are not attachments, so the next check has to be real.
    if (!understood || first < 0) { holding[framebuffer] |= 0x8000; return; }
    for (int i = first; i <= (attachment == 0x821A ? 5 : first); i++)
        holding[framebuffer] = (uint16_t) ((holding[framebuffer] & ~(3u << i * 2)) | (object ? 1u : 2u) << i * 2);
}
static void check_framebuffer(Frame* f) {
    uint32_t status = ((uint32_t (*)(uint32_t, uint32_t)) glt_real[F_glCheckNamedFramebufferStatus])((uint32_t) f->x[0], (uint32_t) f->x[1]);
    if (status != 0x8CD5) fprintf(stderr, "Auram GL: framebuffer %u is incomplete (0x%04X) after an attachment change\n", (uint32_t) f->x[0], status);
}
static bool packing(void) { return buffers[2].bound > 0; }

/** Returns true when the call was answered here. */
static bool local(uint32_t id, Frame* f, const uint8_t* st) {
    uint32_t p = (uint32_t) f->x[0], index = (uint32_t) f->x[1];
    switch (id) {
        case F_glGetUniformLocation: {
            const char* name = (const char*) f->x[1]; Location* l = location(p, name);
            if (!l) return false;
            if (l->program != p || l->link != links[p] || strcmp(l->name, name)) {
                uint64_t r; ask(id, p, (uint64_t) name, 0, &r);
                l->program = p; l->link = links[p]; l->location = (int32_t) r; strcpy(l->name, name);
            }
            f->x[0] = (uint64_t) (uint32_t) l->location;
            return true;
        }
        case F_glLinkProgram: case F_glProgramBinary: case F_glDeleteProgram: if (p < 65536) links[p]++; return false;
        case F_glGetTexLevelParameteriv: {
            int t = target_index(p);
            int32_t texture = t >= 0 && activeTexture >= 0 && activeTexture < UNITS ? textures[activeTexture][t] : UNKNOWN;
            return texture > 0 && level_value(id, (uint32_t) texture, p, index, (uint32_t) f->x[2], (int32_t*) f->x[3]);
        }
        case F_glGetTextureLevelParameteriv: return p && level_value(id, p, p, index, (uint32_t) f->x[2], (int32_t*) f->x[3]);
        case F_glGetError:
            // Errors arrive a few calls late, but none are lost.
            custom(check_error, NULL);
            f->x[0] = atomic_exchange(&lateError, 0);
            return true;
        case F_glGetIntegerv: {
            int32_t* out = (int32_t*) f->x[1];
            if (p == 0x84E0) { *out = activeTexture + 0x84C0; return true; }
            int32_t* m = mirrored(p);
            if (m) {
                if (*m == UNKNOWN) {
                    ask(id, p, (uint64_t) m, 0, NULL);
                    for (int t = 0; t < (int) TARGETS; t++) if (textureTargets[t][1] == p && *m > 0 && *m < NAMES) targetOf[*m] = (uint8_t) (t + 1);
                }
                *out = *m; return true;
            }
            if (!constant(p) && !tracked(p)) return false;
            Cell* c = cell(p);
            if (!c->known) { ask(id, p, (uint64_t) c->v, 0, NULL); c->count = (uint8_t) value_count(p); c->known = true; }
            memcpy(out, c->v, c->count * 4u);
            return true;
        }
        case F_glGetBooleanv: {
            uint8_t* out = (uint8_t*) f->x[1];
            if (p == 0x0C23 && colorMask[0][0] >= 0) { for (int k = 0; k < 4; k++) out[k] = (uint8_t) colorMask[0][k]; return true; }
            if (p != 0x0B72) return false;
            Cell* c = cell(p);
            if (!c->known) { ask(F_glGetIntegerv, p, (uint64_t) c->v, 0, NULL); c->count = 1; c->known = true; }
            *out = c->v[0] != 0;
            return true;
        }
        case F_glGetIntegeri_v: {
            int32_t* m = mirrored_index(p, index);
            if (!m) return false;
            if (*m == UNKNOWN) ask(id, p, index, (uint64_t) m, NULL);
            *(int32_t*) f->x[2] = *m;
            return true;
        }
        case F_glGetBooleani_v: {
            uint8_t* out = (uint8_t*) f->x[2];
            if (p == 0x0C23 && index < 16) {
                if (colorMask[index][0] < 0) { uint8_t v[4]; ask(id, p, index, (uint64_t) v, NULL); for (int k = 0; k < 4; k++) colorMask[index][k] = (int8_t) v[k]; }
                for (int k = 0; k < 4; k++) out[k] = (uint8_t) colorMask[index][k];
                return true;
            }
            int32_t* m = p == 0x8F3C ? mirrored_index(p, index) : NULL;
            if (!m || *m == UNKNOWN) return false;
            *out = *m != 0;
            return true;
        }
        case F_glGetFloati_v: {
            if (p != 0x0BA2 || index > 15) return false;
            if (!viewportKnown[index]) { ask(id, p, index, (uint64_t) viewports[index], NULL); viewportKnown[index] = true; }
            memcpy((float*) f->x[2], viewports[index], 16);
            return true;
        }
        case F_glGetInteger64i_v: {
            int storage = p == 0x90D4 || p == 0x90D5, size = p == 0x8A2A || p == 0x90D5;
            if (index >= INDEXED || !(storage || p == 0x8A29 || p == 0x8A2A)) return false;
            if ((storage ? storageBuffers : uniformBuffers)[index] == UNKNOWN) return false;
            *(int64_t*) f->x[2] = ranges[storage][index][size];
            return true;
        }
        case F_glGetUniformfv: case F_glGetUniformiv: {
            Value* v = p && p < 65536 ? value_of(p, (int32_t) index, true) : NULL;
            bool integer = id == F_glGetUniformiv;
            if (!v) return false;
            if (!v->known || v->link != links[p] || v->integer != integer) {
                int32_t raw[16]; for (int i = 0; i < 16; i++) raw[i] = 0x7FC0DEAD;
                ask(id, p, index, (uint64_t) raw, NULL);
                int n = 0; while (n < 16 && raw[n] != 0x7FC0DEAD) n++;
                if (!n) return false;
                memcpy(v->v, raw, sizeof raw); v->count = (uint8_t) n; v->known = true; v->integer = integer; v->link = links[p];
            }
            memcpy((void*) f->x[2], v->v, v->count * 4u);
            return true;
        }
        case F_glGetUniformBlockIndex: {
            const char* name = (const char*) f->x[1]; char key[52]; size_t n = strlen(name);
            if (n > 50) return false;
            key[0] = '#'; memcpy(key + 1, name, n + 1);
            Location* l = location(p, key); if (!l) return false;
            if (l->program != p || l->link != links[p] || strcmp(l->name, key)) {
                uint64_t r; ask(id, p, (uint64_t) name, 0, &r);
                l->program = p; l->link = links[p]; l->location = (int32_t) r; strcpy(l->name, key);
            }
            f->x[0] = (uint32_t) l->location;
            return true;
        }
        case F_glCheckFramebufferStatus: {
            int32_t framebuffer = p == 0x8CA8 ? readFramebuffer : drawFramebuffer;
            if (framebuffer < 0 || framebuffer > 65535) return false;
            Status* e = &statuses[(framebuffer * 7u + p + holding[framebuffer] * 13u) & 255];
            bool same = e->value && e->framebuffer == (uint32_t) framebuffer && e->target == p && e->holding == holding[framebuffer];
            if (same && e->value == 0x8CD5 && e->era != attached[framebuffer] && !(holding[framebuffer] & 0x8000)) {
                // It was complete with the same attachments filled, so only the textures behind them differ. The worker checks again and says so if that changed.
                e->era = attached[framebuffer];
                custom(check_framebuffer, &(Frame) {{(uint32_t) framebuffer, p}, {0}});
            } else if (!same || e->era != attached[framebuffer]) {
                uint64_t r; ask(id, p, 0, 0, &r);
                *e = (Status) {(uint32_t) framebuffer, p, attached[framebuffer], (int32_t) r, holding[framebuffer]};
                holding[framebuffer] &= 0x7FFF; e->holding = holding[framebuffer];
            }
            f->x[0] = (uint32_t) e->value;
            return true;
        }
        case F_glGetNamedFramebufferAttachmentParameteriv: {
            uint32_t name = (uint32_t) f->x[2];
            if (!p || p > 65535) return false;
            Attachment* e = &attachments[(p * 31u + index * 7u + name) & 255];
            if (e->framebuffer != p || e->attachment != index || e->name != name || e->era != attached[p]) {
                Frame q = {{p, index, name, (uint64_t) &e->value}, {0}};
                synchronous(id, &q, NULL);
                e->framebuffer = p; e->attachment = index; e->name = name; e->era = attached[p];
            }
            *(int32_t*) f->x[3] = e->value;
            return true;
        }
        case F_glGetQueryObjectiv: case F_glGetQueryObjectuiv: case F_glGetQueryObjecti64v: case F_glGetQueryObjectui64v: {
            if (!p || p > 65535 || (index != 0x8866 && index != 0x8867)) return false;
            Query* q = &results[p];
            bool available = atomic_load(&q->finished) == q->started + 1;
            if (!available && index == 0x8866) return false;
            if (!available && !atomic_exchange(&q->polling, true)) custom(poll_query, &(Frame) {{p, q->started}, {0}});
            uint64_t value = index == 0x8867 ? available : atomic_load(&q->result);
            if (id == F_glGetQueryObjecti64v || id == F_glGetQueryObjectui64v) *(uint64_t*) f->x[2] = value;
            else *(uint32_t*) f->x[2] = value > UINT32_MAX ? UINT32_MAX : (uint32_t) value;
            return true;
        }
        case F_glBeginQuery: case F_glQueryCounter: { uint32_t q = id == F_glBeginQuery ? index : p; if (q < 65536) results[q].started++; return false; }
        case F_glIsEnabled: {
            Cap* c = cap(p); if (!c) return false;
            if (c->all < 0) { uint64_t r; ask(id, p, 0, 0, &r); c->all = (r & 255) != 0; }
            f->x[0] = (uint64_t) c->all; return true;
        }
        case F_glIsEnabledi: {
            Cap* c = cap(p); if (!c || index > 15) return false;
            if (c->each[index] < 0) { uint64_t r; ask(id, p, index, 0, &r); c->each[index] = (r & 255) != 0; }
            f->x[0] = (uint64_t) c->each[index]; return true;
        }
    }
    if (info[id].uniform) { write_uniform(info[id].uniform, f); return false; }
    if (info[id].resizes) {
        // Direct state access names the texture. Other calls resize whatever is bound to the target.
        uint32_t texture = info[id].name[5] == 't' && info[id].name[6] == 'u' ? p : 0;
        int t = texture ? -1 : target_index(p >= 0x8515 && p <= 0x851A ? 0x8513 : p);
        if (t >= 0 && activeTexture >= 0 && activeTexture < UNITS && textures[activeTexture][t] > 0) texture = (uint32_t) textures[activeTexture][t];
        if (texture && texture < NAMES) eraOf[texture]++; else textureEra++;
    }
    if (info[id].attaches) {
        bool named = !strncmp(info[id].name, "glNamed", 7);
        int object = id == F_glFramebufferTexture2D || id == F_glFramebufferRenderbuffer || id == F_glNamedFramebufferRenderbuffer ? 3
                : id == F_glFramebufferTexture || id == F_glNamedFramebufferTexture || id == F_glNamedFramebufferTextureLayer || id == F_glFramebufferTextureLayer ? 2 : 0;
        if (named && p < 65536) hold(p, index, object ? (uint32_t) f->x[object] : 0, object);
        else if (!named && drawFramebuffer != UNKNOWN && readFramebuffer != UNKNOWN) {
            if (p != 0x8CA8) hold((uint32_t) drawFramebuffer, index, object ? (uint32_t) f->x[object] : 0, object);
            else hold((uint32_t) readFramebuffer, index, object ? (uint32_t) f->x[object] : 0, object);
        }
        else { memset(statuses, 0, sizeof statuses); memset(attachments, 0, sizeof attachments); }
    }
    observe(id, f);
    return false;
}

static int channels(uint32_t format) {
    switch (format) {
        case 0x1903: case 0x1904: case 0x1905: case 0x1906: case 0x1902: case 0x1901: case 0x8D94: return 1;
        case 0x8227: case 0x8228: return 2;
        case 0x1907: case 0x80E0: case 0x8D98: case 0x8D9A: return 3;
        case 0x1908: case 0x80E1: case 0x8D99: case 0x8D9B: return 4;
    }
    return 0;
}
static int pixel_bytes(uint32_t format, uint32_t type) {
    int c = channels(format);
    switch (type) {
        case 0x1400: case 0x1401: return c;
        case 0x1402: case 0x1403: case 0x140B: return c * 2;
        case 0x1404: case 0x1405: case 0x1406: return c * 4;
        case 0x8035: case 0x8367: case 0x8036: case 0x8368: case 0x8C3B: case 0x8C3E: case 0x84FA: return 4;
        case 0x8033: case 0x8034: case 0x8363: case 0x8364: case 0x8365: case 0x8366: return 2;
    }
    return 0;
}
static int32_t arg(const Frame* f, const uint8_t* st, int i) {
    // Texture uploads put only 4-byte values and one trailing pointer beyond the eighth argument.
    return i < 8 ? (int32_t) f->x[i] : *(const int32_t*) (st + (i - 8) * 4);
}
/** Client memory is copied when its size is known and its pointer is a register argument. */
static int pixels(uint32_t id, Frame* f, const uint8_t* st, Part* parts, int* count) {
    int w, h, d = 0, format, type, pointer;
    switch (id) {
        case F_glTexSubImage2D: case F_glTextureSubImage2D: w = 4; h = 5; format = 6; type = 7; pointer = 8; break;
        case F_glTexSubImage3D: case F_glTextureSubImage3D: w = 5; h = 6; d = 7; format = 8; type = 9; pointer = 10; break;
        case F_glTexImage2D: w = 3; h = 4; format = 6; type = 7; pointer = 8; break;
        default: return SYNC;
    }
    size_t at = ((pointer - 8) * 4 + 7) / 8 * 8;
    const uint8_t* data = *(const uint8_t* const*) (st + at);
    if (!data || unpackBuffer) return ASYNC;
    int64_t pixel = pixel_bytes((uint32_t) arg(f, st, format), (uint32_t) arg(f, st, type));
    int64_t width = arg(f, st, w), height = arg(f, st, h), depth = d ? arg(f, st, d) : 1;
    if (!pixel) return SYNC;
    if (width <= 0 || height <= 0 || depth <= 0) return ASYNC;
    int64_t row = ((unpackRowLength ? unpackRowLength : width) * pixel + unpackAlignment - 1) / unpackAlignment * unpackAlignment;
    int64_t image = d ? (unpackImageHeight ? unpackImageHeight : height) * row : 0;
    int64_t start = (d ? unpackSkipImages * image : 0) + unpackSkipRows * row + unpackSkipPixels * pixel;
    // The upload keeps its own skip state, so only the bytes it reads are copied and the pointer is moved back.
    parts[0] = (Part) {8 + (int) at, (depth - 1) * image + (height - 1) * row + width * pixel, data + start, start};
    *count = 1;
    return COPY;
}
