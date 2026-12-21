package art.arcane.auramflow.display;

import static org.lwjgl.opengl.GL32C.*;

final class HandMotion implements AutoCloseable {
    private static final int COLUMNS = 256;
    private final int program = Warp.link("hands.frag");
    private final int target = glGenFramebuffers();
    private final int history = glGetUniformLocation(program, "historyRatio");
    private int columns = glGenTextures(), previous = glGenTextures();
    private long measured = -1;
    private long interval;

    HandMotion() {
        glUniform1i(glGetUniformLocation(program, "columns"), 8);
        for (int texture : new int[]{columns, previous}) {
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, COLUMNS, 3, 0, GL_RGBA, GL_FLOAT, 0L);
        }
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

    void prime() {
        glUseProgram(program);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    static float ratio(long measured, long prior, long interval, long next) {
        if (measured != prior || interval <= 0) return 0;
        float ratio = (float)next / interval;
        return ratio >= .5f && ratio <= 2 ? ratio : 0;
    }

    void bind(Snapshot source, Snapshot before) {
        if (source.id != measured) {
            long next = source.view.time() - before.view.time();
            int older = columns;
            columns = previous;
            previous = older;
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, columns, 0);
            glBindTexture(GL_TEXTURE_2D, previous);
            glViewport(0, 0, COLUMNS, 3);
            glUseProgram(program);
            glUniform1f(history, ratio(measured, before.id, interval, next));
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
            measured = source.id;
            interval = next;
        }
        glBindTexture(GL_TEXTURE_2D, columns);
    }

    @Override public void close() {
        glDeleteFramebuffers(target);
        glDeleteTextures(columns);
        glDeleteTextures(previous);
        glDeleteProgram(program);
    }
}
