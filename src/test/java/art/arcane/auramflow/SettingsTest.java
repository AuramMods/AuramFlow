package art.arcane.auramflow;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SettingsTest {
    @Test void oldOptionsCannotOverrideAutomaticPolicy(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("auramflow.json");
        Files.writeString(file, """
                {"preset":"CUSTOM", "target":60, "mode":"INTERPOLATE", "debug":"MOTION",
                 "meter":false, "camera":0, "objects":false, "hands":false, "spacing":4}
                """);
        var settings = Settings.load(file);
        assertTrue(settings.enabled);
        assertTrue(settings.hands && settings.objects);
        assertEquals(Settings.Debug.NORMAL, settings.debug);
        assertEquals(6, settings.sampleStep(1920, 1080));
        assertEquals(360, settings.effectiveTarget(360, false));
        settings.write(file);
        assertEquals(50, Settings.load(file).maxLatencyMs);
        assertFalse(Files.readString(file).contains("preset"));
    }

    @Test void preservesDisabledAndRealOnlyChoices(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("auramflow.json");
        assertTrue(Settings.load(file).enabled);
        for (String previous : new String[]{"{\"enabled\":false}", "{\"enabled\":true,\"nativeOnly\":true}"}) {
            Files.writeString(file, previous);
            var settings = Settings.load(file);
            assertEquals(0, settings.effectiveTarget(144, true));
            settings.write(file);
            assertFalse(Settings.load(file).enabled);
        }
        new Settings().write(file);
        assertTrue(Settings.load(file).enabled);
    }

    @Test void latencyRoundTripsIndependentlyOfTheToggle(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("auramflow.json");
        Files.writeString(file, "{\"enabled\":false}");
        assertEquals(50, Settings.load(file).maxLatencyMs);
        for (int budget : new int[]{0, 23, 50, 150}) {
            new Settings(false, budget, true).write(file);
            var saved = Settings.load(file);
            assertFalse(saved.enabled);
            assertEquals(budget, saved.maxLatencyMs);
        }
        Files.writeString(file, "{\"maxLatencyMs\":-1}");
        assertEquals(0, Settings.load(file).maxLatencyMs);
        Files.writeString(file, "{\"maxLatencyMs\":999}");
        assertEquals(150, Settings.load(file).maxLatencyMs);
    }

    @Test void commandThreadIsOnUntilTurnedOff(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("auramflow.json");
        Files.writeString(file, "{\"enabled\":true,\"maxLatencyMs\":35}");
        assertTrue(Settings.load(file).commandThread);
        new Settings(true, 35, false).write(file);
        assertFalse(Settings.load(file).commandThread);
    }

    @Test void followsTheMonitorAndScalesMatchingWithResolution() {
        var settings = new Settings();
        assertEquals(120, settings.effectiveTarget(0, false));
        assertEquals(144, settings.effectiveTarget(144, false));
        assertEquals(360, settings.effectiveTarget(360, true));
        assertEquals(6, settings.sampleStep(1708, 960));
        assertEquals(8, settings.sampleStep(2560, 1440));
        assertEquals(12, settings.sampleStep(3840, 2160));
        assertEquals(2 * Settings.residualLimit(1080), Settings.residualLimit(2160));
    }
}
