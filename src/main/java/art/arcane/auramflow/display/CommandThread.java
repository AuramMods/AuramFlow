package art.arcane.auramflow.display;

import art.arcane.auramflow.AuramFlow;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Runs the render context's OpenGL calls on a worker thread. Apple's driver takes about 40% of the render thread in
 * Auram. A small library in front of GLA queues each call instead and answers most state queries itself.
 *
 * <p>While it runs, the worker owns the context. Call {@link #end} before the render thread makes any context current.
 */
final class CommandThread {
    private static final String LIBRARY = "/natives/macos-arm64/libauramgl.dylib";
    private static long begin, end, frame, realtime;
    private static boolean running;

    private CommandThread() {}

    /** Puts the library in front of GLA. Every context has to load its functions after this. */
    static void install() {
        String driver = System.getProperty("org.lwjgl.opengl.libname");
        if (Platform.get() != Platform.MACOSX || !"aarch64".equals(System.getProperty("os.arch")) || driver == null
                || !Path.of(driver).getFileName().toString().startsWith("libgla")) return;
        try {
            GL.destroy();
            GL.create(extract());
            long open = function("glt_open");
            try (var stack = MemoryStack.stackPush()) {
                if (open == 0 || JNI.invokePI(MemoryUtil.memAddress(stack.UTF8(driver)), open) == 0)
                    throw new IllegalStateException("GLA did not load");
            }
            begin = function("glt_begin");
            end = function("glt_end");
            frame = function("glt_frame");
            realtime = function("glt_realtime");
            AuramFlow.LOG.info("AuramFlow: OpenGL command thread ready");
        } catch (IOException | RuntimeException | LinkageError failure) {
            begin = end = realtime = 0;
            GL.destroy();
            GL.create(driver);
            AuramFlow.LOG.error("AuramFlow: OpenGL command thread unavailable", failure);
        }
    }

    private static String extract() throws IOException {
        Path file = Files.createTempFile("libauramgl", ".dylib");
        file.toFile().deleteOnExit();
        try (var library = CommandThread.class.getResourceAsStream(LIBRARY)) {
            if (library == null) throw new IOException("Missing " + LIBRARY);
            Files.copy(library, file, StandardCopyOption.REPLACE_EXISTING);
        }
        return file.toString();
    }

    private static long function(String name) {
        return GL.getFunctionProvider().getFunctionAddress(name);
    }

    static boolean available() { return begin != 0; }

    /**
     * Gives the calling thread a core for up to work microseconds of each period, even while other programs use every
     * core. A period of 0 ends that. Only for threads that sleep between frames.
     */
    static void realtime(int period, int work) {
        if (realtime != 0 && JNI.invokeI(period, work, realtime) == 0) AuramFlow.LOG.warn("AuramFlow: could not change thread priority");
    }

    /** Hands the current context to the worker. */
    static void begin() {
        if (!running && begin != 0) running = JNI.invokeI(begin) != 0;
    }

    /** Call after each frame. The worker takes over after the first one and is never more than a frame behind. */
    static void frame() {
        if (running) JNI.invokeV(frame);
        else begin();
    }

    /** Finishes queued calls and takes the context back. True when the worker had it. */
    static boolean end() {
        if (!running) return false;
        running = false;
        JNI.invokeI(end);
        return true;
    }
}
