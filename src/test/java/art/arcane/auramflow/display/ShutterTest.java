package art.arcane.auramflow.display;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShutterTest {
    @Test void onlySuccessfulSamplesConsumeShutterTime() {
        var shutter = new Shutter();
        assertEquals(0, shutter.exposure(1, 100, 100, 40, 100));
        shutter.presented(1, 100, 0, 100);
        assertEquals(.25f, shutter.exposure(2, 110, 140, 40, 110));
        assertEquals(.5f, shutter.exposure(2, 120, 140, 40, 120));
        shutter.presented(2, 120, .5f, 120);
        assertEquals(.5f, shutter.exposure(2, 120, 140, 40, 130));
        assertEquals(.25f, shutter.exposure(3, 150, 180, 40, 150));
        assertEquals(1, shutter.exposure(3, 180, 180, 40, 180));
        assertEquals(0, shutter.exposure(2, 110, 140, 40, 180));
        assertEquals(0, shutter.exposure(3, 150, 180, 0, 180));
        assertEquals(0, shutter.exposure(4, 150, 180, 40, 180));
        assertEquals(0, shutter.exposure(3, 150, 180, 40, 120 + Cadence.STALL));
    }
}
