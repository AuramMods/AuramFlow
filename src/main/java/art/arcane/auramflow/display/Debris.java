package art.arcane.auramflow.display;

import org.joml.Vector3d;

import java.nio.FloatBuffer;
import java.util.IdentityHashMap;

final class Debris {
    static final int LIMIT = 192;
    private final IdentityHashMap<Object, Cube> cubes = new IdentityHashMap<>();

    private record Cube(float east, float up, float south, float radius, float pitch, float yaw, float roll) {
        void write(FloatBuffer buffer) {
            buffer.put(east).put(up).put(south).put(radius).put(pitch).put(yaw).put(roll).put(0);
        }
    }

    void clear() { cubes.clear(); }
    boolean empty() { return cubes.isEmpty(); }

    void capture(Object token, double east, double up, double south, double radius, Vector3d rotation) {
        if (cubes.size() >= LIMIT || radius <= 0 || radius > 1 || east * east + up * up + south * south > 64 * 64) return;
        cubes.put(token, new Cube((float)east, (float)up, (float)south, (float)radius,
                (float)rotation.x, (float)rotation.y, (float)rotation.z));
    }

    int pair(Debris before, FloatBuffer buffer) {
        buffer.clear();
        cubes.forEach((token, current) -> {
            Cube prior = before.cubes.get(token);
            if (prior == null || current.equals(prior)) return;
            prior.write(buffer);
            current.write(buffer);
        });
        return buffer.flip().remaining() / 16;
    }
}
