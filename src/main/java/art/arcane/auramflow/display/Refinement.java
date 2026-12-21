package art.arcane.auramflow.display;

import art.arcane.auramflow.Settings;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL32C.*;

final class Refinement implements AutoCloseable {
    static final float DEPTH_TOLERANCE = .12f;
    private static final float CONFIDENCE = .55f;
    private final int program = Warp.link("match.frag");
    private final int validate = Warp.link("validate.frag");
    private final int consensus = Warp.link("consensus.frag");
    private final int scene = Warp.link("scene.frag");
    private final int particles = Warp.link("particles.frag");
    private final int spread = Warp.link("spread.vert", "spread.frag");
    private final int sampling = glGetUniformLocation(particles, "sampling");
    private final int bodies = Warp.link("bodies.vert", "bodies.frag");
    private final int bounds = glGetUniformLocation(bodies, "bounds[0]");
    private final int vectors = glGetUniformLocation(bodies, "vectors[0]");
    private final int scenePolicy = glGetUniformLocation(scene, "policy");
    private final int search = glGetUniformLocation(program, "search");
    private final int parameters = glGetUniformLocation(program, "parameters");
    private final int reverse = glGetUniformLocation(program, "reverseProjection");
    private final int projection = glGetUniformLocation(validate, "reverseProjection");
    private final int threshold = glGetUniformLocation(validate, "threshold");
    private final int target = glGenFramebuffers();
    private final int matches = glGenQueries();
    private final int coarse = glGenTextures(), medium = glGenTextures();
    private final int backward = glGenTextures(), verified = glGenTextures();
    final int texture = glGenTextures();
    int drift;
    private int width, height, spacing;
    private int fallback;

    Refinement() {
        for (int pass : new int[]{scene, program, validate, consensus, spread}) {
            glUseProgram(pass);
            glUniform1i(glGetUniformLocation(pass, "flow"), 5);
            glUniform1i(glGetUniformLocation(pass, "drift"), 9);
        }
    }

    void prime() {
        for (int pass : new int[]{program, validate, consensus, scene, particles, spread}) {
            glUseProgram(pass);
            glDrawArrays(GL_TRIANGLES, 0, pass == spread ? 6 : 3);
        }
        glUseProgram(bodies);
        glDrawArraysInstanced(GL_TRIANGLES, 0, 6, 1);
    }

    boolean search(Snapshot source, Snapshot before, boolean stationary, boolean match, boolean light) {
        fallback = source.world;
        int step = source.settings.sampleStep(source.width, source.height);
        if (source.post != null && source.settings.spacing == 0)
            step = source.post.motionStep(source.width, source.height, step);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
        try {
            glActiveTexture(GL_TEXTURE5);
            if (width != source.width || height != source.height || spacing != step) {
                width = source.width;
                height = source.height;
                spacing = step;
                allocate(coarse, 16);
                allocate(medium, 8);
                allocate(backward, spacing);
                allocate(verified, spacing);
                allocate(texture, spacing);
            }
            glActiveTexture(GL_TEXTURE9);
            glBindTexture(GL_TEXTURE_2D, fallback);
            if (match) {
                if (!light) solve(source, before);
                bodies(source, before, light);
                output(verified, spacing, 0);
                glUseProgram(particles);
                glUniform3f(sampling, spacing, (source.view.time() - before.view.time()) * 1e-9f, light ? 0 : 1);
                glDrawArrays(GL_TRIANGLES, 0, 3);
                if (!light) {
                    output(backward, spacing, verified);
                    try (var stack = MemoryStack.stackPush()) {
                        glClearBufferfv(GL_COLOR, 0, stack.floats(0, 0, 0, 0));
                    }
                    glUseProgram(spread);
                    glDrawArrays(GL_TRIANGLES, 0, 6 * ((width + spacing - 1) / spacing) * ((height + spacing - 1) / spacing));
                }
                drift = light ? verified : backward;
                glActiveTexture(GL_TEXTURE9);
                glBindTexture(GL_TEXTURE_2D, drift);
            }
            if (stationary) {
                output(medium, 8, match ? texture : source.world);
                glUseProgram(scene);
                glUniform4i(scenePolicy, source.surface != 0 ? 1 : 0, source.handGroups(before) != 0 ? 1 : 0,
                        match ? 1 : 0, source.post != null ? 1 : 0);
                glBeginQuery(GL_SAMPLES_PASSED, matches);
                glDrawArrays(GL_TRIANGLES, 0, 3);
                glEndQuery(GL_SAMPLES_PASSED);
                glFlush();
            }
            return match;
        } finally {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        }
    }

    private void bodies(Snapshot source, Snapshot before, boolean light) {
        try (var stack = MemoryStack.stackPush()) {
            var rectangles = stack.mallocFloat(Tracks.LIMIT * 4);
            var motion = stack.mallocFloat(Tracks.LIMIT * 4);
            int count = source.tracks.batch(before.tracks, source.view, width, height, Settings.residualLimit(height), rectangles, motion);
            output(texture, spacing, 0);
            if (light) glClearBufferfv(GL_COLOR, 0, stack.floats(0, 0, 0, 0));
            if (count == 0) return;
            glUseProgram(bodies);
            glUniform4fv(bounds, rectangles.flip());
            glUniform4fv(vectors, motion.flip());
            glDrawArraysInstanced(GL_TRIANGLES, 0, 6, count);
        }
    }

    private void solve(Snapshot source, Snapshot before) {
        var options = source.settings;
        try (var stack = MemoryStack.stackPush()) {
            var matrix = source.view.fromView(before.view).get(stack.mallocFloat(16));
            glUseProgram(program);
            glUniformMatrix4fv(reverse, false, matrix);
            glUniform4f(search, 12, options.passes, CONFIDENCE, DEPTH_TOLERANCE);
            for (int direction = 0; direction < 2; direction++) {
                int seed = 0;
                level(16, coarse, seed, direction);
                seed = coarse;
                if (spacing < 8) {
                    level(8, medium, seed, direction);
                    seed = medium;
                }
                level(spacing, direction == 0 ? backward : texture, seed, direction);
            }
            glUseProgram(validate);
            glUniformMatrix4fv(projection, false, matrix);
            glUniform3f(threshold, CONFIDENCE, DEPTH_TOLERANCE, spacing);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, backward);
            output(verified, spacing, texture);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glUseProgram(consensus);
            output(texture, spacing, verified);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, source.world);
        }
    }

    private void level(int step, int handle, int seed, int direction) {
        output(handle, step, seed);
        glUniform4i(parameters, direction, 1, seed == 0 ? 0 : step, step == spacing ? 1 : 0);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    private void output(int handle, int step, int input) {
        glActiveTexture(GL_TEXTURE5);
        glBindTexture(GL_TEXTURE_2D, input != 0 ? input : fallback);
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, handle, 0);
        glViewport(0, 0, (width + step - 1) / step, (height + step - 1) / step);
    }

    private void allocate(int handle, int step) {
        glBindTexture(GL_TEXTURE_2D, handle);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, (width + step - 1) / step, (height + step - 1) / step, 0, GL_RGBA, GL_HALF_FLOAT, 0L);
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, handle, 0);
        if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("Object flow target incomplete");
    }

    boolean ready() { return glGetQueryObjecti(matches, GL_QUERY_RESULT_AVAILABLE) != 0; }
    boolean changed() { return glGetQueryObjectui(matches, GL_QUERY_RESULT) >= 2; }

    @Override public void close() {
        glDeleteQueries(matches);
        glDeleteFramebuffers(target);
        for (int handle : new int[]{coarse, medium, backward, verified, texture}) glDeleteTextures(handle);
        for (int pass : new int[]{particles, spread, bodies, consensus, validate, scene, program}) glDeleteProgram(pass);
    }
}
