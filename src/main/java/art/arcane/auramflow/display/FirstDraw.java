package art.arcane.auramflow.display;

import static org.lwjgl.opengl.GL32C.*;

final class FirstDraw implements AutoCloseable {
    private final int framebuffer = glGenFramebuffers();
    private final int color = glGenRenderbuffers();
    private final int depth = glGenRenderbuffers();
    private final int input = glGenTextures();
    private final int[] viewport = new int[4];
    private final int[] scissor = new int[4];

    void bind() {
        glGetIntegerv(GL_VIEWPORT, viewport);
        glGetIntegerv(GL_SCISSOR_BOX, scissor);
        glEnable(GL_SCISSOR_TEST);
        glScissor(0, 0, 0, 0);
        glViewport(0, 0, 1, 1);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
        glBindRenderbuffer(GL_RENDERBUFFER, depth);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT16, 1, 1);
        glBindRenderbuffer(GL_RENDERBUFFER, color);
        glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, color);
        for (int unit = 12; unit >= 0; unit--) {
            glActiveTexture(GL_TEXTURE0 + unit);
            glBindTexture(GL_TEXTURE_2D, input);
        }
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 4, 4, 0, GL_RGBA, GL_UNSIGNED_BYTE, new int[16]);
    }

    void target(int format, boolean withDepth) {
        glRenderbufferStorage(GL_RENDERBUFFER, format, 1, 1);
        glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, withDepth ? depth : 0);
        if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
            throw new IllegalStateException("Incomplete first-draw target");
    }

    void window() {
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
    }

    @Override public void close() {
        glUseProgram(0);
        glBindVertexArray(0);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        glBindRenderbuffer(GL_RENDERBUFFER, 0);
        glColorMask(true, true, true, true);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_SCISSOR_TEST);
        glScissor(scissor[0], scissor[1], scissor[2], scissor[3]);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        glDeleteFramebuffers(framebuffer);
        glDeleteRenderbuffers(color);
        glDeleteRenderbuffers(depth);
        glDeleteTextures(input);
    }
}
