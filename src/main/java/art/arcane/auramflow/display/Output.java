package art.arcane.auramflow.display;

import art.arcane.auramflow.AuramFlow;
import art.arcane.auramflow.FrameMeter;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL32C.*;

final class Output {
    final long window;
    private final GLCapabilities capabilities;
    private final int read = glGenFramebuffers();
    volatile int interval;
    long renderStart;
    private int appliedInterval = Integer.MIN_VALUE;
    private Warp warp;
    final Finish finish = new Finish();
    final GpuTimer timer = new GpuTimer();
    final GpuTimer reconstruction = new GpuTimer();
    final GpuTimer blit = new GpuTimer();

    void prepare(PostSource source) {
        boolean post = finish.select(source);
        boolean first = warp == null;
        if (first) warp = new Warp();
        if (!first && !finish.needsPrime()) return;
        if (!glGetString(GL_VERSION).contains("(gla ")) return;
        try (var scratch = new FirstDraw()) {
            scratch.bind();
            if (first) warp.prime(scratch);
            if (post) finish.prime(scratch);
        }
    }

    Warp warp() { return warp; }

    Output(long window, GLCapabilities capabilities) {
        this.window = window;
        this.capabilities = capabilities;
        reset();
    }

    void reset() {
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_FRAMEBUFFER_SRGB);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_BLEND);
        glColorMask(true, true, true, true);
    }

    void attach() {
        glfwMakeContextCurrent(window);
        if (glfwGetCurrentContext() != window) throw new IllegalStateException("Display context not current");
        GL.setCapabilities(capabilities);
    }

    void real(int texture, int sourceWidth, int sourceHeight, int width, int height) {
        FrameMeter.INSTANCE.finish(null, 0);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
        glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
        glBlitFramebuffer(0, 0, sourceWidth, sourceHeight, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
    }

    void release() {
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        if (warp != null) warp.light(false);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
        glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, 0, 0);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
        for (int unit = 0; unit < 13; unit++) {
            glActiveTexture(GL_TEXTURE0 + unit);
            glBindTexture(GL_TEXTURE_2D, 0);
        }
        glActiveTexture(GL_TEXTURE0);
        glBindVertexArray(0);
        glUseProgram(0);
    }

    void swap(FrameMeter.Kind kind, long id, long submitted, float fraction) {
        swap(kind, id, submitted, fraction, null, 0, 0);
    }

    void swap(FrameMeter.Kind kind, long id, long submitted, float fraction, Screenshots.Request request, int width, int height) {
        int requested = interval;
        if (appliedInterval != requested) {
            glfwSwapInterval(requested);
            appliedInterval = requested;
        }
        int error = glGetError();
        if (error != 0) {
            FrameMeter.INSTANCE.failure();
            throw new IllegalStateException("Display GL error during " + kind + ": " + error);
        }
        int[] pixels = null;
        boolean presented = false;
        try {
            if (request != null) {
                try { pixels = Screenshots.read(request, width, height); }
                catch (RuntimeException failure) { AuramFlow.LOG.warn("AuramFlow: screenshot read failed", failure); }
            }
            presented = present(window, kind, id, submitted, renderStart, fraction);
        } finally {
            finish.submitted(id, presented);
            if (request != null) request.result().complete(presented ? pixels : null);
        }
    }

    static boolean present(long window, FrameMeter.Kind kind, long id, long submitted, long renderStart, float fraction) {
        int priorError = glfwGetError(null);
        if (priorError != 0) AuramFlow.LOG.warn("AuramFlow: pre-existing GLFW error before swap: {}", priorError);
        glfwSwapBuffers(window);
        int failure = glfwGetError(null);
        if (failure != 0) {
            FrameMeter.INSTANCE.failure();
            AuramFlow.LOG.error("AuramFlow: swap error {}", failure);
            return false;
        }
        FrameMeter.INSTANCE.presented(System.nanoTime(), kind, id, submitted, renderStart, fraction);
        return true;
    }

    void close() {
        finish.close();
        timer.close();
        reconstruction.close();
        blit.close();
        if (warp != null) warp.close();
        glDeleteFramebuffers(read);
    }
}
