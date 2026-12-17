package art.arcane.auramflow;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.JsonObject;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;

public final class Settings {
    public enum Mode { AUTO, PREDICT, INTERPOLATE }
    public enum Preset { BALANCED, LATENCY, QUALITY, PERFORMANCE, CUSTOM }
    public enum Format { SPLIT, COMPACT, TOTAL, DETAILED }
    public enum Anchor { CENTER, LEFT, RIGHT }
    public enum Debug { NORMAL, DEPTH, MOTION, CONFIDENCE, MATERIAL, LAYERS, OBJECTS }
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Set<String> PERSONAL = Set.of("enabled", "nativeOnly", "target", "followRefresh", "debug", "meter",
            "format", "anchor", "offsetX", "offsetY", "scale", "sampleMillis");

    private static final class Store {
        private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("auramflow.json");
        private static volatile Settings active = load(FILE);
    }

    public Preset preset = Preset.BALANCED;
    private JsonObject custom;
    public boolean nativeOnly;
    public boolean followRefresh = true;
    public int queueMillis = 13;

    public boolean enabled = true;
    public int target = 120;
    public int minimum = 30;
    public int fills = 2;
    public int maxAge = 25;
    public int horizon = 18;
    public Mode mode = Mode.AUTO;
    public Debug debug = Debug.NORMAL;
    public int delay = 16;
    public int maxMotion = 96;
    public int camera = 100;
    public int depthTolerance = 12;
    public int repair = 75;
    public int history = 80;
    public int edge = 1;
    public boolean depth = true;
    public boolean reactive = true;
    public boolean hands = true;
    public boolean portals = true;
    public boolean distant = true;
    public int transparency = 70;
    public int particles = 75;
    public boolean objects = true;
    public boolean structures = true;
    public int spacing = 6;
    public int radius = 12;
    public int passes = 2;
    public int objectStrength = 85;
    public int confidence = 55;
    public int gpuTenths = 25;
    public int recovery = 600;
    public int slack = 6;
    public boolean adaptive = true;
    public boolean minimap = true;
    public boolean menus = true;
    public boolean book = true;
    public int mapStrength = 100;
    public int guiStrength = 100;
    public int mapClamp = 8;
    public boolean meter = true;
    public Format format = Format.SPLIT;
    public Anchor anchor = Anchor.CENTER;
    public int offsetX, offsetY;
    public int scale = 90;
    public int sampleMillis = 1000;

    public static Settings current() {
        return Store.active;
    }

    Settings copy() {
        return JSON.fromJson(JSON.toJson(this), Settings.class);
    }

    public int effectiveTarget(int limit, int refresh, boolean vsync) {
        if (!enabled || nativeOnly) return 0;
        int fps = Math.min(target, limit);
        return refresh > 0 && (followRefresh || vsync) ? Math.min(fps, refresh) : fps;
    }

    private JsonObject tuning() {
        JsonObject values = JSON.toJsonTree(this).getAsJsonObject();
        PERSONAL.forEach(values::remove);
        values.remove("preset");
        values.remove("custom");
        return values;
    }

    private static Settings profile(Preset name) {
        var defaults = new Settings();
        switch (name) {
            case LATENCY -> {
                defaults.mode = Mode.PREDICT;
                defaults.queueMillis = 8;
                defaults.horizon = 11;
                defaults.maxAge = 17;
                defaults.fills = 1;
                defaults.objects = false;
            }
            case QUALITY -> {
                defaults.mode = Mode.INTERPOLATE;
                defaults.delay = 20;
                defaults.queueMillis = 22;
                defaults.maxAge = 32;
                defaults.spacing = 4;
                defaults.passes = 3;
                defaults.edge = 2;
                defaults.gpuTenths = 35;
            }
            case PERFORMANCE -> {
                defaults.objects = false;
                defaults.repair = 0;
                defaults.history = 0;
                defaults.gpuTenths = 14;
                defaults.recovery = 1000;
            }
        }
        return defaults;
    }

    Settings resolve(Settings previous) {
        JsonObject edited = tuning();
        JsonObject original = previous.tuning();
        if (preset == previous.preset) {
            if (!edited.equals(original)) preset = Preset.CUSTOM;
            return this;
        }
        JsonObject backup = previous.preset == Preset.CUSTOM ? original : previous.custom;
        JsonObject chosen = preset == Preset.CUSTOM ? (backup == null ? original : backup) : profile(preset).tuning();
        var merged = JSON.toJsonTree(this).getAsJsonObject();
        for (String key : edited.keySet()) {
            if (!edited.get(key).equals(original.get(key))) preset = Preset.CUSTOM;
            else if (chosen.has(key)) merged.add(key, chosen.get(key));
        }
        Settings result = JSON.fromJson(merged, Settings.class);
        result.preset = preset;
        result.custom = backup;
        return result;
    }

    private static void normalize(Settings settings) {
        if (settings.preset == null) settings.preset = Preset.CUSTOM;
        settings.queueMillis = Math.max(2, Math.min(50, settings.queueMillis));
        if (settings.mode == null) settings.mode = Mode.AUTO;
        if (settings.debug == null) settings.debug = Debug.NORMAL;
        if (settings.anchor == null) settings.anchor = Anchor.CENTER;
        if (settings.format == null) settings.format = Format.SPLIT;
        settings.scale = Math.max(50, Math.min(150, settings.scale));
        settings.offsetX = Math.max(-120, Math.min(120, settings.offsetX));
        settings.offsetY = Math.max(-80, Math.min(80, settings.offsetY));
        settings.guiStrength = Math.max(0, Math.min(125, settings.guiStrength));
        settings.mapStrength = Math.max(0, Math.min(125, settings.mapStrength));
        settings.mapClamp = Math.max(1, Math.min(20, settings.mapClamp));
        settings.target = Math.max(30, Math.min(240, settings.target));
        settings.minimum = Math.max(15, Math.min(90, settings.minimum));
        settings.fills = Math.max(1, Math.min(4, settings.fills));
        settings.maxAge = Math.max(5, Math.min(60, settings.maxAge));
        settings.horizon = Math.max(1, Math.min(50, settings.horizon));
        settings.delay = Math.max(4, Math.min(40, settings.delay));
        settings.maxMotion = Math.max(4, Math.min(256, settings.maxMotion));
        settings.camera = Math.max(0, Math.min(125, settings.camera));
        settings.depthTolerance = Math.max(1, Math.min(50, settings.depthTolerance));
        settings.repair = Math.max(0, Math.min(100, settings.repair));
        settings.history = Math.max(0, Math.min(100, settings.history));
        settings.edge = Math.max(0, Math.min(5, settings.edge));
        settings.transparency = Math.max(0, Math.min(100, settings.transparency));
        settings.particles = Math.max(0, Math.min(100, settings.particles));
        settings.spacing = Math.max(3, Math.min(12, settings.spacing));
        settings.radius = Math.max(2, Math.min(32, settings.radius));
        settings.passes = Math.max(1, Math.min(3, settings.passes));
        settings.objectStrength = Math.max(0, Math.min(125, settings.objectStrength));
        settings.confidence = Math.max(10, Math.min(100, settings.confidence));
        settings.gpuTenths = Math.max(2, Math.min(80, settings.gpuTenths));
        settings.recovery = Math.max(100, Math.min(3000, settings.recovery));
        settings.slack = Math.max(0, Math.min(40, settings.slack));
        settings.sampleMillis = Math.max(250, Math.min(3000, Math.round(settings.sampleMillis / 250f) * 250));
    }

    static Settings load(Path file) {
        if (!Files.exists(file)) return new Settings();
        try (var input = Files.newBufferedReader(file)) {
            Settings settings = JSON.fromJson(input, Settings.class);
            if (settings != null) {
                normalize(settings);
                if (settings.preset != Preset.CUSTOM && !settings.tuning().equals(profile(settings.preset).tuning()))
                    settings.preset = Preset.CUSTOM;
                if (settings.custom != null) {
                    var restored = JSON.fromJson(settings.custom, Settings.class);
                    normalize(restored);
                    settings.custom = restored.tuning();
                }
                return settings;
            }
        } catch (IOException | JsonParseException failure) {
            AuramFlow.LOG.warn("AuramFlow: cannot read {}; using defaults", file, failure);
        }
        return new Settings();
    }

    void save() {
        Settings snapshot = copy();
        Store.active = snapshot;
        try {
            snapshot.write(Store.FILE);
        } catch (IOException failure) {
            AuramFlow.LOG.error("AuramFlow: settings applied for this session only", failure);
        }
    }

    void write(Path file) throws IOException {
        Path pending = Files.createTempFile(file.getParent(), "auramflow", ".tmp");
        try {
            Files.writeString(pending, JSON.toJson(this));
            Files.move(pending, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(pending);
        }
    }
}
