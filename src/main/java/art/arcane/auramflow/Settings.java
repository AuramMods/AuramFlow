package art.arcane.auramflow;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;

public final class Settings {
    public enum Debug { NORMAL, DEPTH, MOTION, CONFIDENCE, MATERIAL, LAYERS, OBJECTS }
    private static final Gson JSON = new Gson();
    static final int DEFAULT_LATENCY_MS = 50, MAX_LATENCY_MS = 150;
    private record Preferences(Boolean enabled, boolean nativeOnly, Integer maxLatencyMs, Boolean commandThread) {}

    private static final class Store {
        private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("auramflow.json");
        private static volatile Settings active = load(FILE);
    }

    public final boolean enabled;
    public final int maxLatencyMs;
    public final boolean commandThread;
    public Debug debug = Debug.NORMAL;
    public boolean objects = true, hands = true, portals = true;
    public int target, spacing;
    public int passes = 2;
    public int edge = 1;
    public boolean repair = true;

    public Settings() { this(true, DEFAULT_LATENCY_MS, true); }
    public Settings(boolean enabled, int maxLatencyMs, boolean commandThread) {
        this.enabled = enabled;
        this.maxLatencyMs = Math.max(0, Math.min(MAX_LATENCY_MS, maxLatencyMs));
        this.commandThread = commandThread;
    }

    public static Settings current() { return Store.active; }
    public void activate() { Store.active = this; }

    public int effectiveTarget(int refresh, boolean vsync) {
        if (!enabled) return 0;
        if (target == 0) return refresh > 0 ? refresh : 120;
        return refresh > 0 && vsync ? Math.min(target, refresh) : target;
    }

    public int sampleStep(int width, int height) {
        if (spacing > 0) return spacing;
        double areaRatio = (double)width * height / (1920 * 1080);
        return Math.max(6, Math.min(12, (int)Math.round(6 * Math.sqrt(areaRatio))));
    }

    public static int residualLimit(int height) { return Math.max(1, height / 10); }

    static Settings load(Path file) {
        if (!Files.exists(file)) return new Settings();
        try (var input = Files.newBufferedReader(file)) {
            Preferences saved = JSON.fromJson(input, Preferences.class);
            if (saved != null) return new Settings(!Boolean.FALSE.equals(saved.enabled) && !saved.nativeOnly,
                    saved.maxLatencyMs == null ? DEFAULT_LATENCY_MS : saved.maxLatencyMs, !Boolean.FALSE.equals(saved.commandThread));
        } catch (IOException | JsonParseException failure) {
            AuramFlow.LOG.warn("AuramFlow: cannot read {}; using defaults", file, failure);
        }
        return new Settings();
    }

    void save() {
        activate();
        try {
            write(Store.FILE);
        } catch (IOException failure) {
            AuramFlow.LOG.error("AuramFlow: settings applied for this session only", failure);
        }
    }

    void write(Path file) throws IOException {
        Path pending = Files.createTempFile(file.getParent(), "auramflow", ".tmp");
        try {
            Files.writeString(pending, JSON.toJson(Map.of("enabled", enabled, "maxLatencyMs", maxLatencyMs, "commandThread", commandThread)));
            Files.move(pending, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(pending);
        }
    }
}
