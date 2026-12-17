package art.arcane.auramflow;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class Settings {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("auramflow.json");
    private static volatile Settings active = load();

    public boolean enabled = true;
    public int target = 120;
    public int minimum = 30;
    public int fills = 2;
    public int maxAge = 25;
    public int horizon = 18;
    public boolean meter = true;
    public int sampleMillis = 1000;

    public static Settings current() {
        return active;
    }

    Settings copy() {
        return JSON.fromJson(JSON.toJson(this), Settings.class);
    }

    private static Settings load() {
        if (!Files.exists(FILE)) return new Settings();
        try (var input = Files.newBufferedReader(FILE)) {
            Settings settings = JSON.fromJson(input, Settings.class);
            if (settings != null) {
                settings.target = Math.max(30, Math.min(240, settings.target));
                settings.minimum = Math.max(15, Math.min(90, settings.minimum));
                settings.fills = Math.max(1, Math.min(4, settings.fills));
                settings.maxAge = Math.max(5, Math.min(60, settings.maxAge));
                settings.horizon = Math.max(1, Math.min(50, settings.horizon));
                settings.sampleMillis = Math.max(250, Math.min(3000, Math.round(settings.sampleMillis / 250f) * 250));
                return settings;
            }
        } catch (IOException | JsonParseException failure) {
            AuramFlow.LOG.warn("AuramFlow: cannot read {}; using defaults", FILE, failure);
        }
        return new Settings();
    }

    void save() {
        Settings snapshot = copy();
        active = snapshot;
        try {
            Path pending = Files.createTempFile(FILE.getParent(), "auramflow", ".tmp");
            try {
                Files.writeString(pending, JSON.toJson(snapshot));
                Files.move(pending, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(pending);
            }
        } catch (IOException failure) {
            AuramFlow.LOG.error("AuramFlow: settings applied for this session only", failure);
        }
    }
}
