package art.arcane.auramflow.display;

import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.lwjgl.opengl.GL32C.*;

final class Warp implements AutoCloseable {
    private final int program;
    private final int array;
    private final int transform;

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
            transform = glGetUniformLocation(program, "sourceFromTarget");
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

    void draw(Snapshot source, Matrix4f reprojection) {
        glViewport(0, 0, source.width, source.height);
        glUseProgram(program);
        glBindVertexArray(array);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, source.world);
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, source.composite);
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
