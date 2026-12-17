package art.arcane.auramflow.display;

import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.lwjgl.opengl.GL32C.*;

final class Warp implements AutoCloseable {
    private final int program;
    private final int array;
    private final int transform;
    private final int timing, policy, protection, weights;

    Warp() {
        program = glCreateProgram();
        try {
            attach("screen.vert", GL_VERTEX_SHADER);
            attach("warp.frag", GL_FRAGMENT_SHADER);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) throw new IllegalStateException(glGetProgramInfoLog(program));
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program, "world"), 0);
            glUniform1i(glGetUniformLocation(program, "composite"), 1);
            glUniform1i(glGetUniformLocation(program, "surface"), 2);
            glUniform1i(glGetUniformLocation(program, "history"), 3);
            glUniform1i(glGetUniformLocation(program, "priorSurface"), 4);
            transform = glGetUniformLocation(program, "sourceFromTarget");
            timing = glGetUniformLocation(program, "timing");
            policy = glGetUniformLocation(program, "policy");
            protection = glGetUniformLocation(program, "protection");
            weights = glGetUniformLocation(program, "weights");
            array = glGenVertexArrays();
        } catch (RuntimeException failure) {
            glDeleteProgram(program);
            throw failure;
        }
    }

    private void attach(String name, int type) {
        int shader = glCreateShader(type);
        try (var source = Warp.class.getResourceAsStream("/assets/auramflow/shaders/" + name)) {
            if (source == null) throw new IllegalStateException("Missing " + name);
            glShaderSource(shader, new String(source.readAllBytes(), StandardCharsets.UTF_8));
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) throw new IllegalStateException(name + ": " + glGetShaderInfoLog(shader));
            glAttachShader(program, shader);
        } catch (IOException failure) {
            throw new IllegalStateException(name, failure);
        } finally {
            glDeleteShader(shader);
        }
    }

    void draw(Snapshot source, Snapshot before, float fraction) {
        var options = source.settings;
        float advance = fraction * options.camera / 100f;
        var reprojection = source.view.sourceFromTarget(before.view, advance);
        glViewport(0, 0, source.width, source.height);
        glUseProgram(program);
        glBindVertexArray(array);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, source.world);
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, source.composite);
        glActiveTexture(GL_TEXTURE2);
        glBindTexture(GL_TEXTURE_2D, source.surface != 0 ? source.surface : source.world);
        glActiveTexture(GL_TEXTURE3);
        glBindTexture(GL_TEXTURE_2D, before.world);
        glActiveTexture(GL_TEXTURE4);
        glBindTexture(GL_TEXTURE_2D, before.surface != 0 ? before.surface : before.world);
        glUniform4f(timing, advance, options.maxMotion, options.depthTolerance / 100f, options.edge);
        glUniform4i(policy, source.surface == 0 ? 0 : options.depth ? 2 : 1, options.debug.ordinal(), options.hands ? 1 : 0, options.portals ? 1 : 0);
        glUniform4f(protection, options.reactive ? 1 : 0, options.distant ? 1 : 0, options.transparency / 100f, options.particles / 100f);
        glUniform2f(weights, options.repair / 100f, options.history / 100f);
        try (var stack = MemoryStack.stackPush()) {
            glUniformMatrix4fv(transform, false, reprojection.get(stack.mallocFloat(16)));
        }
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    @Override public void close() {
        glUseProgram(0);
        glDeleteVertexArrays(array);
        glDeleteProgram(program);
    }
}
