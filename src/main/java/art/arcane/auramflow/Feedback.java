package art.arcane.auramflow;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.lwjgl.opengl.GL11C.*;

final class Feedback {
    private static volatile Feedback recording;
    private static volatile String message = "Ready";
    private final String timestamp = Instant.now().toString();
    private final String device = glGetString(GL_VENDOR) + " / " + glGetString(GL_RENDERER);
    private final String driver = glGetString(GL_VERSION);
    private final String os = System.getProperty("os.name") + " " + System.getProperty("os.arch");
    private final String version = AuramFlow.class.getPackage().getImplementationVersion();
    private final Settings settings = Settings.current();
    private final int width = Minecraft.getInstance().getWindow().getWidth();
    private final int height = Minecraft.getInstance().getWindow().getHeight();
    private final int cap = Minecraft.getInstance().getWindow().getFramerateLimit();
    private final boolean vsync = Minecraft.getInstance().options.enableVsync().get();
    private final ArrayList<Sample> swaps = new ArrayList<>(2500);
    private final transient long start = System.nanoTime();
    private transient long previous;

    private record Sample(long elapsedUs, long intervalUs, FrameMeter.Kind kind, long source, long ageUs,
                          long renderToSwapUs, float phase, String path, int target, int refresh, String tier,
                          long lastGpuUs, long produced, long drops, long failures, long late, FrameMeter.Motion motion,
                          FrameMeter.Timing timing, long returnNanos) {}

    static Feedback active() { return recording; }
    static String message() { return message; }

    static void start() {
        if (recording != null) return;
        var capture = new Feedback();
        var logs = FMLPaths.GAMEDIR.get().resolve("logs");
        recording = capture;
        message = "Recording";
        CompletableFuture.delayedExecutor(10, TimeUnit.SECONDS).execute(() -> capture.finish(logs));
    }

    synchronized void add(long now, FrameMeter.Kind kind, long id, long submitted, long camera, float phase,
                          String path, int target, int refresh, String tier, long gpuNanos,
                          long produced, long drops, long failures, long late, FrameMeter.Motion motion, FrameMeter.Timing timing) {
        if (recording != this || swaps.size() >= 10000) return;
        swaps.add(new Sample((now - start) / 1000, previous == 0 ? 0 : (now - previous) / 1000, kind, id,
                (now - submitted) / 1000, camera == 0 ? -1 : (now - camera) / 1000, phase, path, target, refresh,
                tier, gpuNanos / 1000, produced, drops, failures, late, motion, timing, now));
        previous = now;
    }

    private void finish(Path logs) {
        synchronized (this) {
            recording = null;
            message = "Saving";
        }
        try {
            Files.createDirectories(logs);
            var file = logs.resolve("auramflow-" + timestamp.replace(':', '-') + ".json");
            Files.writeString(file, new Gson().toJson(this));
            message = "Saved to logs";
            AuramFlow.LOG.info("AuramFlow: wrote {} swaps to {}", swaps.size(), file);
        } catch (IOException | RuntimeException error) {
            message = "Write failed";
            AuramFlow.LOG.error("AuramFlow: cannot export swap timings", error);
        }
    }
}
