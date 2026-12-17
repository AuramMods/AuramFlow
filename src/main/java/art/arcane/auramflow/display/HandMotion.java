package art.arcane.auramflow.display;

import static org.lwjgl.opengl.GL32C.*;

final class HandMotion implements AutoCloseable {
    private static final int COLUMNS = 256;
    private final int program = Warp.link("hands.frag");
    private final int target = glGenFramebuffers();
    private final int columns = glGenTextures();
    private long measured = -1;

    HandMotion() {
        glBindTexture(GL_TEXTURE_2D, columns);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, COLUMNS, 2, 0, GL_RGBA, GL_FLOAT, 0L);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
        try {
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, columns, 0);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                close();
                throw new IllegalStateException("Hand motion target incomplete");
            }
        } finally {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        }
    }

    void bind(long frame) {
        if (frame != measured) {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
            glViewport(0, 0, COLUMNS, 2);
            glUseProgram(program);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
            measured = frame;
        }
        glBindTexture(GL_TEXTURE_2D, columns);
    }

    @Override public void close() {
        glDeleteFramebuffers(target);
        glDeleteTextures(columns);
        glDeleteProgram(program);
    }
}
