package art.arcane.auramflow.display;

import org.lwjgl.opengl.GL;

import static org.lwjgl.opengl.GL33C.*;

final class GpuTimer implements AutoCloseable {
    private final int[] queries = new int[6];
    private int head, size;
    private boolean active;
    private long last;

    GpuTimer() {
        if (GL.getCapabilities().OpenGL33 || GL.getCapabilities().GL_ARB_timer_query) glGenQueries(queries);
    }

    void begin() {
        if (queries[0] == 0 || size == queries.length) return;
        glBeginQuery(GL_TIME_ELAPSED, queries[(head + size) % queries.length]);
        active = true;
    }

    void beginShared() {
        if (queries[0] != 0 && glGetQueryi(GL_TIME_ELAPSED, GL_CURRENT_QUERY) == 0) begin();
    }

    void end() {
        if (!active) return;
        glEndQuery(GL_TIME_ELAPSED);
        active = false;
        size++;
    }

    long sample() {
        long result = 0;
        while (size > 0 && glGetQueryObjecti(queries[head], GL_QUERY_RESULT_AVAILABLE) != 0) {
            result = glGetQueryObjectui64(queries[head], GL_QUERY_RESULT);
            head = (head + 1) % queries.length;
            size--;
        }
        if (result > 0) last = result;
        return result;
    }

    long last() { return last; }

    @Override public void close() {
        end();
        if (queries[0] != 0) glDeleteQueries(queries);
    }
}
