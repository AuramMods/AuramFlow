package art.arcane.auramflow.display;

import org.lwjgl.opengl.GL;

import static org.lwjgl.opengl.GL33C.*;

final class GpuTimer implements AutoCloseable {
    private final int query = GL.getCapabilities().OpenGL33 || GL.getCapabilities().GL_ARB_timer_query ? glGenQueries() : 0;
    private boolean pending, active;

    void begin() {
        if (query == 0 || pending) return;
        glBeginQuery(GL_TIME_ELAPSED, query);
        active = true;
    }

    void end() {
        if (!active) return;
        glEndQuery(GL_TIME_ELAPSED);
        active = false;
        pending = true;
    }

    long sample() {
        if (!pending || glGetQueryObjecti(query, GL_QUERY_RESULT_AVAILABLE) == 0) return 0;
        pending = false;
        return glGetQueryObjectui64(query, GL_QUERY_RESULT);
    }

    @Override public void close() {
        end();
        if (query != 0) glDeleteQueries(query);
    }
}
