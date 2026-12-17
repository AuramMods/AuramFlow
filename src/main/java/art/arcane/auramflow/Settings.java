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
