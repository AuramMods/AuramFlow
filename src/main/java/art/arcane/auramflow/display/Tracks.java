package art.arcane.auramflow.display;

import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.nio.FloatBuffer;
import java.util.UUID;

final class Tracks {
    static final int LIMIT = 32;
    private final Body[] bodies = new Body[LIMIT];
    private int count;
    private final Matrix4f camera = new Matrix4f();
    private final Vector4f point = new Vector4f();

    record Body(int id, UUID identity, double east, double up, double south, float width, float height) {}

    void reset(View view) {
        count = 0;
        camera.set(view.projection()).rotateX((float)Math.toRadians(view.pitch()))
                .rotateY((float)Math.toRadians(view.yaw() + 180));
    }

    void capture(View view, Iterable<Entity> entities, Entity omit, float partial) {
        int inspected = 0;
        for (var entity : entities) {
            if (++inspected > 192 || count == LIMIT) break;
            if (entity == omit || entity.isRemoved()) continue;
            float width = entity.getBbWidth(), height = entity.getBbHeight();
            double east = entity.xOld + partial * (entity.getX() - entity.xOld);
            double up = entity.yOld + partial * (entity.getY() - entity.yOld) + height * .5;
            double south = entity.zOld + partial * (entity.getZ() - entity.zOld);
            project(view, east, up, south);
            if (point.w < .1f || Math.abs(point.x) > point.w + width || Math.abs(point.y) > point.w + height) continue;
            add(new Body(entity.getId(), entity.getUUID(), east, up, south, width, height));
        }
    }

    void add(Body body) { bodies[count++] = body; }

    private void project(View view, double east, double up, double south) {
        camera.transform(point.set((float)(east - view.east()), (float)(up - view.up()), (float)(south - view.south()), 1));
    }

    private Body find(Body current) {
        for (int index = 0; index < count; index++) {
            Body candidate = bodies[index];
            if (candidate.id == current.id && candidate.identity.equals(current.identity)) return candidate;
        }
        return null;
    }

    int batch(Tracks previous, View view, int width, int height, int limit, FloatBuffer bounds, FloatBuffer vectors) {
        for (int index = 0; index < count; index++) {
            Body body = bodies[index], prior = previous.find(body);
            if (prior == null || Math.abs(body.height - prior.height) > body.height * .5f) continue;
            double east = prior.east - body.east, up = prior.up - body.up, south = prior.south - body.south;
            double travel = east * east + up * up + south * south;
            if (travel < 1e-10 || travel >= 16) continue;
            project(view, prior.east, prior.up, prior.south);
            if (point.w < .1f) continue;
            float oldX = point.x / point.w, oldY = point.y / point.w;
            project(view, body.east, body.up, body.south);
            float depth = point.w;
            if (depth < .1f) continue;
            float centerX = point.x / depth, centerY = point.y / depth;
            float dx = (oldX - centerX) * .5f, dy = (oldY - centerY) * .5f;
            double pixels = Math.hypot(dx * width, dy * height);
            if (!(pixels >= .15 && pixels <= limit)) continue;
            float near = Math.max(.1f, depth - body.width);
            float extentX = Math.max(.4f, body.width) * view.projection().m00() / near + 3 * Math.abs(dx) + 16f / width;
            float extentY = Math.max(.4f, body.height) * view.projection().m11() / near + 3 * Math.abs(dy) + 16f / height;
            float tolerance = Math.min(.45f, Math.max(.06f, body.width / depth));
            bounds.put(centerX).put(centerY).put(extentX).put(extentY);
            vectors.put(dx).put(dy).put(depth).put(1 + tolerance);
        }
        return vectors.position() / 4;
    }
}
