package art.arcane.auramflow.display;

import art.arcane.auramflow.Settings;
import com.mojang.blaze3d.pipeline.RenderTarget;

import static org.lwjgl.opengl.GL32C.*;

final class Snapshot {
    int width, height, world, composite;
    long id, submitted, fence;
    int fps;
    Settings settings;
    View view;

    void begin(RenderTarget target, View view, Settings settings, int fps) {
        recycle();
        this.view = view;
        this.settings = settings;
        this.fps = fps;
        if (target.viewWidth != width || target.viewHeight != height) {
            close();
            width = target.viewWidth;
            height = target.viewHeight;
            int texture = glGetInteger(GL_TEXTURE_BINDING_2D);
            int unpack = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
            try {
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
                world = allocate();
                composite = allocate();
            } finally {
                glBindTexture(GL_TEXTURE_2D, texture);
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpack);
            }
        }
        copy(target, world);
    }

    void finish(RenderTarget target, long id) {
        copy(target, composite);
        this.id = id;
        fence = Display.fence();
        submitted = System.nanoTime();
    }

    private int allocate() {
        int texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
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

    void close() {
        recycle();
        glDeleteTextures(world);
        glDeleteTextures(composite);
        world = composite = width = height = 0;
    }
}
