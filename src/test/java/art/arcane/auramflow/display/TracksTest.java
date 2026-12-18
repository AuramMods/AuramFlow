package art.arcane.auramflow.display;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.nio.FloatBuffer;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TracksTest {
    private final View camera = new View(0, 1, 0, 0, 0, 0, 0, 0, 0,
            new Matrix4f().perspective((float)Math.toRadians(90), 1, .1f, 100));
    private final FloatBuffer vectors = FloatBuffer.allocate(4);

    private Tracks sample(int identity, double east, double depth) {
        var tracks = new Tracks();
        tracks.reset(camera);
        tracks.add(new Tracks.Body(42, new UUID(0, identity), east, 0, depth, 1, 2));
        return tracks;
    }

    private int pair(Tracks current, Tracks previous) {
        return current.batch(previous, camera, 1000, 1000, 96, FloatBuffer.allocate(4), vectors.clear());
    }

    @Test void projectsBothSamplesAgainstOneCameraWithoutAddingCameraMotion() {
        assertEquals(1, pair(sample(1, 1, 10), sample(1, 0, 10)));
        assertEquals(.05f, vectors.get(0), .0001f);
        assertEquals(0, vectors.get(1), .0001f);
        assertEquals(10, vectors.get(2), .0001f);
        assertEquals(0, pair(sample(1, 1, 10), sample(1, 1, 10)));
    }

    @Test void ignoresReuseSpawnDespawnTeleportClippedAndExcessiveMotion() {
        Tracks prior = sample(1, 0, 10);
        assertEquals(0, pair(sample(2, 1, 10), prior));
        assertEquals(0, pair(new Tracks(), prior));
        assertEquals(0, pair(prior, new Tracks()));
        assertEquals(0, pair(sample(1, 6, 10), prior));
        assertEquals(0, pair(sample(1, .1, -1), sample(1, 0, -.9)));
        assertEquals(0, pair(sample(1, 3, 10), prior));
    }
}
