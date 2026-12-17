package art.arcane.auramflow.display;

import static org.lwjgl.opengl.GL32C.*;

final class Refinement implements AutoCloseable {
    private final int program = Warp.link("match.frag");
    private final int consensus = Warp.link("consensus.frag");
    private final int search = glGetUniformLocation(program, "search");
    private final int parameters = glGetUniformLocation(program, "parameters");
    private final int target = glGenFramebuffers();
    private final int matches = glGenQueries();
    private final int raw = glGenTextures();
    final int texture = glGenTextures();
    private int width, height;

    void search(Snapshot source) {
        var options = source.settings;
        int columns = (source.width + options.spacing - 1) / options.spacing;
        int rows = (source.height + options.spacing - 1) / options.spacing;
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
        try {
            glActiveTexture(GL_TEXTURE5);
            if (columns != width || rows != height) {
                allocate(raw, columns, rows);
                allocate(texture, columns, rows);
                width = columns;
                height = rows;
            }
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, raw, 0);
            glBindTexture(GL_TEXTURE_2D, 0);
            glViewport(0, 0, width, height);
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT);
            glUseProgram(program);
            glUniform4f(search, options.radius, options.spacing, options.confidence / 100f, options.depthTolerance / 100f);
            glUniform2i(parameters, options.passes, options.structures ? 1 : 0);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, raw);
            glUseProgram(consensus);
            glClear(GL_COLOR_BUFFER_BIT);
            glBeginQuery(GL_SAMPLES_PASSED, matches);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glEndQuery(GL_SAMPLES_PASSED);
            glFlush();
        } finally {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        }
    }

    private static void allocate(int handle, int width, int height) {
        glBindTexture(GL_TEXTURE_2D, handle);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, width, height, 0, GL_RGBA, GL_HALF_FLOAT, 0L);
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, handle, 0);
        if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("Object flow target incomplete");
    }

    boolean hasMatches() {
        return glGetQueryObjecti(matches, GL_QUERY_RESULT_AVAILABLE) != 0 && glGetQueryObjectui(matches, GL_QUERY_RESULT) >= 3;
    }

    @Override public void close() {
        glDeleteQueries(matches);
        glDeleteFramebuffers(target);
        glDeleteTextures(texture);
        glDeleteTextures(raw);
        glDeleteProgram(consensus);
        glDeleteProgram(program);
    }
}
