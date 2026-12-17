package art.arcane.auramflow.display;

import org.joml.Matrix4f;

record View(long time, int scene, float yaw, float pitch, float aimYaw, float aimPitch,
            double east, double up, double south, Matrix4f projection) {
    record Turn(float yaw, float pitch) {}

    record Look(View source, float yaw, float pitch) {
        Turn preview(View frame, float phase, int height, int limit, int strength) {
            if (source != frame || strength == 0) return null;
            float progress = phase > 0 ? Math.min(1, .25f + .75f * phase) : 1;
            return frame.turn(delta(frame.aimYaw, yaw), pitch - frame.aimPitch, progress, height, limit, strength);
        }
    }

    static float delta(float from, float to) {
        float angle = (to - from) % 360;
        return angle >= 180 ? angle - 360 : angle < -180 ? angle + 360 : angle;
    }

    boolean continuous(View before) {
        if (before == null || before.scene != scene || time <= before.time || time - before.time > Cadence.STALL) return false;
        double dx = east - before.east, dy = up - before.up, dz = south - before.south;
        if (dx * dx + dy * dy + dz * dz >= 16 || Math.abs(projection.m11() - before.projection.m11()) >= .2f) return false;
        float horizontal = delta(before.yaw, yaw), vertical = pitch - before.pitch;
        if (Math.abs(horizontal) < 32 && Math.abs(vertical) < 28) return true;
        return Math.abs(horizontal) < 90 && Math.abs(vertical) < 90
                && Math.abs(horizontal - delta(before.aimYaw, aimYaw)) < 2
                && Math.abs(vertical - (aimPitch - before.aimPitch)) < 2;
    }

    Turn fastTurn(View before, float phase, int height, int limit, int strength) {
        float horizontal = delta(before.yaw, yaw), vertical = pitch - before.pitch;
        if (Math.max(Math.abs(horizontal), Math.abs(vertical)) <= 10) return null;
        return turn(horizontal, vertical, phase, height, limit, strength);
    }

    private Turn turn(float horizontal, float vertical, float phase, int height, int limit, int strength) {
        double travel = Math.toDegrees(Math.atan2(2.0 * limit, height * Math.abs(projection.m11())));
        float scale = phase * (float)Math.min(strength / 100.0, travel / Math.max(.001, Math.hypot(horizontal, vertical)));
        return new Turn(horizontal * scale, Math.max(-90 - pitch, Math.min(90 - pitch, vertical * scale)));
    }

    boolean idleSway(View before, int height) {
        return aimYaw == before.aimYaw && aimPitch == before.aimPitch
                && east == before.east && up == before.up && south == before.south
                && pixels(before, 1, height) < 1;
    }

    float pixels(View before, float fraction, int height) {
        return (float)(Math.toRadians(Math.hypot(delta(before.yaw, yaw), pitch - before.pitch)) * projection.m11() * height * 0.5 * fraction);
    }

    double distance(View before) {
        double dx = east - before.east, dy = up - before.up, dz = south - before.south;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    Matrix4f sourceFromTarget(View before, float fraction) {
        return sourceFromTarget(new Turn(clamp(delta(before.yaw, yaw) * fraction), clamp((pitch - before.pitch) * fraction)));
    }

    Matrix4f sourceFromTarget(Turn turn) {
        float radians = (float)(Math.PI / 180);
        return new Matrix4f(projection).rotateX(pitch * radians)
                .rotateY(-turn.yaw * radians)
                .rotateX(-(pitch + turn.pitch) * radians).mul(new Matrix4f(projection).invert());
    }

    private static float clamp(float degrees) { return Math.max(-10, Math.min(10, degrees)); }
}
