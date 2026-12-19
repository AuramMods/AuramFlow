package art.arcane.auramflow.display;

import art.arcane.auramflow.Settings;
import com.mojang.blaze3d.pipeline.RenderTarget;

import static org.lwjgl.opengl.GL32C.*;

final class Snapshot {
    int width, height, world, composite, backdrop;
    int surface, pipeline;
    private int reader;
    long id, submitted, fence, renderStart;
    long ready, copyCost, captureCpu;
    int fps;
    Settings settings;
    PostSource post;
    final float[] effects = new float[10];
    PostSource noiseRevision;
    int noise;
    long interval;
    boolean paused;
    View view;
    record Hands(int main, int off) {}
    Hands hands;
    PlayerShadow shadow;
    final Tracks tracks = new Tracks();
    Debris debris = new Debris();
    final Layer map = new Layer(), transition = new Layer();
    Layer layer = map;

    boolean animating(Snapshot before) {
        return follows(before) && layer.pose != null && layer.pose.compatible(before.layer.pose);
    }

    boolean follows(Snapshot before) {
        return compatible(before) && id == before.id + 1 && settings == before.settings;
    }

    boolean compatible(Snapshot before) {
        return before != null && id > before.id && before.width == width && before.height == height
                && post == before.post && pipeline == before.pipeline && view.continuous(before.view);
    }

    int handGroups(Snapshot before) {
        if (!settings.hands || hands == null || surface == 0 || !follows(before)
                || before.surface == 0 || !hands.equals(before.hands)) return 0;
        return hands.off() == 0 ? 1 : 2;
    }

    boolean moving(Snapshot before, float change) {
        if (!compatible(before)) return false;
        float scale = Math.abs(change);
        return view.pixels(before.view, scale, height) >= 0.015f
                || surface != 0 && view.distance(before.view) * scale > 0.00015;
    }

    void begin(RenderTarget target, View view, Settings settings, int fps, int motion, int pipeline, long id,
               PostSource post, int scene, boolean paused) {
        recycle();
        map.reset();
        transition.reset();
        transition.expire(view.time());
        layer = map;
        interval = fps == 0 && !paused && !this.paused && post == this.post && pipeline == this.pipeline
                && id == this.id + 1 && width == target.viewWidth && height == target.viewHeight
                && view.continuous(this.view) ? view.time() - this.view.time() : 0;
        this.paused = paused;
        this.post = post;
        this.id = id;
        this.view = view;
        this.settings = settings;
        this.fps = fps;
        boolean separate = scene != 0 && fps != 0;
        if (target.viewWidth != width || target.viewHeight != height || (motion == 0) != (surface == 0)
                || separate != (backdrop != 0)) {
            close();
            width = target.viewWidth;
            height = target.viewHeight;
            int texture = glGetInteger(GL_TEXTURE_BINDING_2D);
            int unpack = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
            try {
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
                world = allocate(false, width, height);
                if (separate) backdrop = allocate(false, width, height);
                if (fps != 0) composite = allocate(false, width, height);
                if (motion != 0) {
                    reader = glGenFramebuffers();
                    surface = allocate(true, width, height);
                }
            } finally {
                glBindTexture(GL_TEXTURE_2D, texture);
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpack);
            }
        }
        this.pipeline = pipeline;
        if (motion != 0) copyTexture(motion, surface);
        if (scene != 0) copyTexture(scene, world);
        else copy(target, world);
    }

    void backdrop(RenderTarget target) {
        copy(target, backdrop);
    }

    private void copyTexture(int input, int output) {
        copyTexture(input, output, width, height);
    }

    void copyNoise(int input) {
        int columns = glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH);
        int rows = glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT);
        if (columns < 1 || rows < 1) throw new IllegalStateException("Missing Bliss noise texture");
        int unpack = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        try {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glDeleteTextures(noise);
            noise = allocate(false, columns, rows);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT);
            copyTexture(input, noise, columns, rows);
            noiseRevision = post;
        } finally {
            glBindTexture(GL_TEXTURE_2D, input);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpack);
        }
    }

    private void copyTexture(int input, int output, int width, int height) {
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, reader);
        glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, input, 0);
        try {
            if (glCheckFramebufferStatus(GL_READ_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Incomplete AuramBliss input target");
            }
            glBindTexture(GL_TEXTURE_2D, output);
            glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        } finally {
            glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, 0, 0);
            glBindTexture(GL_TEXTURE_2D, bound);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
        }
    }

    void finish(RenderTarget target, long id) {
        copy(target, composite);
        this.id = id;
        fence = Display.fence();
        submitted = System.nanoTime();
    }

    static int allocate(boolean data, int width, int height) {
        int texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, data ? GL_NEAREST : GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, data ? GL_NEAREST : GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, data ? GL_RGBA16F : GL_RGBA8, width, height, 0, GL_RGBA, data ? GL_HALF_FLOAT : GL_UNSIGNED_BYTE, 0L);
        if (glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH) != width) {
            glDeleteTextures(texture);
            throw new IllegalStateException("Snapshot allocation failed: " + width + "x" + height);
        }
        return texture;
    }

    private void copy(RenderTarget target, int texture) {
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, target.frameBufferId);
        glBindTexture(GL_TEXTURE_2D, texture);
        glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        glBindTexture(GL_TEXTURE_2D, bound);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
    }

    void recycle() {
        if (fence != 0) {
            Display.awaitGpu(fence);
            fence = 0;
        }
    }

    boolean completed() {
        int result = glClientWaitSync(fence, 0, 0);
        if (result == GL_TIMEOUT_EXPIRED) return false;
        if (result == GL_WAIT_FAILED) throw new IllegalStateException("Cannot check snapshot fence");
        glDeleteSync(fence);
        fence = 0;
        ready = System.nanoTime();
        return true;
    }

    void close() {
        recycle();
        map.close();
        transition.close();
        glDeleteTextures(world);
        glDeleteTextures(backdrop);
        glDeleteTextures(noise);
        noise = 0;
        noiseRevision = null;
        glDeleteTextures(composite);
        glDeleteTextures(surface);
        glDeleteFramebuffers(reader);
        world = backdrop = composite = width = height = surface = reader = 0;
    }
}
