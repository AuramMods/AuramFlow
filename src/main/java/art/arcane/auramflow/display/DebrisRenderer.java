package art.arcane.auramflow.display;

import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryStack;

import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL32C.*;

final class DebrisRenderer implements AutoCloseable {
    private final FloatBuffer pairs = BufferUtils.createFloatBuffer(16 * Debris.LIMIT);
    private final int program = Warp.link("debris.vert", "debris.frag");
    private final int current = glGetUniformLocation(program, "currentView");
    private final int previous = glGetUniformLocation(program, "previousView");
    private final int display = glGetUniformLocation(program, "displayView");
    private final int travel = glGetUniformLocation(program, "cameraDelta");
    private final int phase = glGetUniformLocation(program, "amount");
    private final int pass = glGetUniformLocation(program, "pass");
    private final int target = glGenFramebuffers(), depth = glGenRenderbuffers();
    private final int poses = glGenTextures(), owners = glGenTextures(), layer = glGenTextures();
    private final int visible = glGenQueries();
    private int width, height, count;

    DebrisRenderer() {
        glUniform1i(glGetUniformLocation(program, "owners"), 10);
        glUniform1i(glGetUniformLocation(program, "poses"), 12);
        glActiveTexture(GL_TEXTURE12);
        allocate(poses, GL_RGBA32F, 4, Debris.LIMIT);
    }

    void prime(FirstDraw scratch) {
        glUseProgram(program);
        scratch.target(GL_RG8, true);
        drawOwners(1);
        glColorMask(true, true, true, true);
        scratch.target(GL_RGBA8, true);
        glUniform1i(pass, 2);
        glDrawArraysInstanced(GL_TRIANGLES, 0, 36, 1);
        glDisable(GL_DEPTH_TEST);
    }

    private void drawOwners(int instances) {
        for (int side = 0; side < 2; side++) {
            glColorMask(side == 0, side == 1, false, false);
            glClear(GL_DEPTH_BUFFER_BIT);
            glUniform1i(pass, side);
            glDisable(GL_DEPTH_TEST);
            glDrawArraysInstanced(GL_TRIANGLES, 36, 4 * 36, instances);
            glEnable(GL_DEPTH_TEST);
            glDrawArraysInstanced(GL_TRIANGLES, 0, 36, instances);
        }
    }

    private void allocate(int texture, int format, int columns, int rows) {
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, format, columns, rows, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
    }

    private void resize(int columns, int rows) {
        width = columns;
        height = rows;
        glActiveTexture(GL_TEXTURE11);
        allocate(owners, GL_RG8, width, height);
        allocate(layer, GL_RGBA8, width, height);
        glBindRenderbuffer(GL_RENDERBUFFER, depth);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT16, width, height);
        glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth);
        glBindRenderbuffer(GL_RENDERBUFFER, 0);
        for (int texture : new int[]{owners, layer}) {
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Block particle target incomplete");
        }
    }

    private void camera(int uniform, View view, float yaw, float pitch, FloatBuffer buffer) {
        var matrix = new Matrix4f(view.projection()).rotateX((float)Math.toRadians(pitch))
                .rotateY((float)Math.toRadians(yaw + 180));
        glUniformMatrix4fv(uniform, false, matrix.get(buffer));
    }

    boolean prepare(Snapshot source, Snapshot before, boolean stationary) {
        count = source.debris.pair(before.debris, pairs);
        if (count == 0) return false;
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
        try (var stack = MemoryStack.stackPush()) {
            if (width != source.width || height != source.height) resize(source.width, source.height);
            glActiveTexture(GL_TEXTURE12);
            glBindTexture(GL_TEXTURE_2D, poses);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 4, count, GL_RGBA, GL_FLOAT, pairs);
            glActiveTexture(GL_TEXTURE10);
            glBindTexture(GL_TEXTURE_2D, source.world);
            glUseProgram(program);
            View now = source.view, prior = before.view;
            var buffer = stack.mallocFloat(16);
            camera(current, now, now.yaw(), now.pitch(), buffer);
            camera(previous, prior, prior.yaw(), prior.pitch(), buffer);
            glUniform3f(travel, (float)(prior.east() - now.east()), (float)(prior.up() - now.up()), (float)(prior.south() - now.south()));
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, owners, 0);
            glViewport(0, 0, width, height);
            glClearBufferfv(GL_COLOR, 0, stack.floats(0, 0, 0, 0));
            if (stationary) glBeginQuery(GL_SAMPLES_PASSED, visible);
            drawOwners(count);
            if (stationary) glEndQuery(GL_SAMPLES_PASSED);
            return true;
        } finally {
            glColorMask(true, true, true, true);
            glDisable(GL_DEPTH_TEST);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        }
    }

    boolean ready() { return glGetQueryObjecti(visible, GL_QUERY_RESULT_AVAILABLE) != 0; }
    boolean changed() { return glGetQueryObjectui(visible, GL_QUERY_RESULT) >= 2; }

    void draw(View view, View.Turn turn, float fraction) {
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
        try (var stack = MemoryStack.stackPush()) {
            glActiveTexture(GL_TEXTURE10);
            glBindTexture(GL_TEXTURE_2D, owners);
            glUseProgram(program);
            camera(display, view, view.yaw() + turn.yaw(), view.pitch() + turn.pitch(), stack.mallocFloat(16));
            glUniform1i(pass, 2);
            glUniform1f(phase, -fraction);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, layer, 0);
            glViewport(0, 0, width, height);
            glClearBufferfv(GL_COLOR, 0, stack.floats(0, 0, 0, 0));
            glClear(GL_DEPTH_BUFFER_BIT);
            glEnable(GL_DEPTH_TEST);
            glDrawArraysInstanced(GL_TRIANGLES, 0, 36, count);
        } finally {
            glDisable(GL_DEPTH_TEST);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        }
        glActiveTexture(GL_TEXTURE11);
        glBindTexture(GL_TEXTURE_2D, layer);
    }

    @Override public void close() {
        glDeleteQueries(visible);
        glDeleteFramebuffers(target);
        glDeleteRenderbuffers(depth);
        glDeleteTextures(poses);
        glDeleteTextures(owners);
        glDeleteTextures(layer);
        glDeleteProgram(program);
    }
}
