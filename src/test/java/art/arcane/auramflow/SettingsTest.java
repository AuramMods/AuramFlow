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
        assertEquals(Settings.Mode.AUTO, settings.mode);
        assertEquals(Settings.Debug.NORMAL, settings.debug);
        assertEquals(6, settings.sampleStep(1920, 1080));
        assertEquals(360, settings.effectiveTarget(360, false));
        settings.write(file);
        assertEquals("{\"enabled\":true}", Files.readString(file));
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
        new Settings(true).write(file);
        assertTrue(Settings.load(file).enabled);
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
