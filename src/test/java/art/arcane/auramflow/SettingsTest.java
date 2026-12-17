package art.arcane.auramflow;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SettingsTest {
    @Test void customTuningSurvivesComparisonAndRestart(@TempDir Path directory) throws IOException {
        Settings initial = new Settings();
        Settings custom = initial.copy();
        custom.radius = 7;
        custom.target = 99;
        custom.format = Settings.Format.DETAILED;
        custom = custom.resolve(initial);
        assertEquals(Settings.Preset.CUSTOM, custom.preset);
        Settings quality = custom.copy();
        quality.preset = Settings.Preset.QUALITY;
        quality = quality.resolve(custom);
        assertEquals(Settings.Mode.INTERPOLATE, quality.mode);
        assertEquals(99, quality.target);
        assertEquals(Settings.Format.DETAILED, quality.format);
        Path file = directory.resolve("flow.json");
        quality.write(file);
        var restored = Settings.load(file);
        assertEquals(Settings.Preset.QUALITY, restored.preset);
        var compare = restored.copy();
        compare.preset = Settings.Preset.CUSTOM;
        assertEquals(7, compare.resolve(restored).radius);
        assertEquals(12, restored.radius);
    }

    @Test void explicitOverridesWinOverPendingPreset() {
        var defaults = new Settings();
        var choice = defaults.copy();
        choice.preset = Settings.Preset.LATENCY;
        choice.camera = 75;
        var applied = choice.resolve(defaults);
        assertEquals(75, applied.camera);
        assertEquals(Settings.Preset.CUSTOM, applied.preset);
        assertEquals(Settings.Mode.PREDICT, applied.mode);
        assertFalse(applied.objects);
    }

    @Test void limitsRespectVsyncAndExplicitNativeComparison() {
        var config = new Settings();
        assertEquals(120, config.effectiveTarget(0, true));
        assertEquals(360, config.effectiveTarget(360, true));
        assertEquals(480, config.effectiveTarget(480, false));
        config.target = 90;
        assertEquals(90, config.effectiveTarget(60, false));
        assertEquals(60, config.effectiveTarget(60, true));
        assertEquals(90, config.effectiveTarget(360, true));
        config.nativeOnly = true;
        assertEquals(0, config.effectiveTarget(60, false));
    }

    @Test void oldPacingExperimentsBecomeDisplayRateWithoutLosingVisuals(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("config.json");
        Files.writeString(file, """
                {"preset":"CUSTOM", "minimum":15, "target":120, "fills":4, "maxAge":60,
                 "mode":"INTERPOLATE", "spacing":4, "passes":3, "edge":2, "format":"COMPACT"}
                """);
        Settings config = Settings.load(file);
        assertEquals(Settings.Preset.QUALITY, config.preset);
        assertEquals(Settings.Format.COMPACT, config.format);
        assertEquals(360, config.effectiveTarget(360, true));
        config.target = 120;
        config.write(file);
        assertFalse(Files.readString(file).contains("minimum"));
        assertEquals(120, Settings.load(file).effectiveTarget(360, true));
    }

    @Test void handEditedLimitsAndSavedProfileAreBounded(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("config.json");
        Files.writeString(file, """
                {"target":700, "mode":"NOTREAL", "custom":{"spacing":0}, "sampleMillis":410}
                """);
        Settings config = Settings.load(file);
        assertEquals(600, config.target);
        assertEquals(500, config.sampleMillis);
        assertEquals(Settings.Mode.AUTO, config.mode);
        Settings choice = config.copy();
        choice.preset = Settings.Preset.CUSTOM;
        assertEquals(3, choice.resolve(config).spacing);
    }
}
