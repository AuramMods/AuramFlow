package art.arcane.auramflow.display;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.nio.FloatBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DebrisTest {
    private final Debris before = new Debris(), now = new Debris();
    private final FloatBuffer pairs = FloatBuffer.allocate(16 * Debris.LIMIT);
    private final Vector3d angle = new Vector3d(10, 20, 30);

    @Test void pairsOnlyTheSameParticleAcrossSnapshots() {
        var token = new Vector3d();
        before.capture(token, 0, 0, 3, .1, angle);
        now.capture(new Vector3d(), 1, 0, 3, .1, angle);
        assertEquals(0, now.pair(before, pairs));
        now.capture(token, 1, 0, 3, .1, angle);
        assertEquals(1, now.pair(before, pairs));
        assertEquals(0, pairs.get(0));
        assertEquals(1, pairs.get(8));
        now.clear();
        assertEquals(0, now.pair(before, pairs));
        assertEquals(0, pairs.remaining());
    }

    @Test void freezesMutableAnglesAndDetectsSpinningOrShrinkingInPlace() {
        var token = new Object();
        before.capture(token, 1, 0, 3, .1, angle);
        now.capture(token, 1, 0, 3, .1, angle);
        assertEquals(0, now.pair(before, pairs));
        now.capture(token, 1, 0, 3, .1, angle.set(15, 25, 35));
        assertEquals(1, now.pair(before, pairs));
        assertEquals(20, pairs.get(5));
        assertEquals(25, pairs.get(13));
        now.capture(token, 1, 0, 3, .05, angle.set(10, 20, 30));
        assertEquals(1, now.pair(before, pairs));
        assertEquals(.05f, pairs.get(11));
    }

    @Test void boundsTheUploadDuringLargeBursts() {
        for (int index = 0; index < 2 * Debris.LIMIT; index++) {
            var token = new Object();
            before.capture(token, 0, 0, 3, .1, angle);
            now.capture(token, 1, 0, 3, .1, angle);
        }
        assertEquals(Debris.LIMIT, now.pair(before, pairs));
        assertEquals(pairs.capacity(), pairs.remaining());
    }
}
