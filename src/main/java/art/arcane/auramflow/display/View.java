package art.arcane.auramflow.display;

import org.joml.Matrix4f;

record View(long time, int scene, float yaw, float pitch, float aimYaw, float aimPitch,
            double east, double up, double south, Matrix4f projection) {
    static float delta(float from, float to) {
        float angle = (to - from) % 360;
        return angle >= 180 ? angle - 360 : angle < -180 ? angle + 360 : angle;
    }

    boolean continuous(View before) {
        if (before == null || before.scene != scene || time <= before.time || time - before.time > Cadence.STALL) return false;
        double dx = east - before.east, dy = up - before.up, dz = south - before.south;
        return dx * dx + dy * dy + dz * dz < 16 && Math.abs(delta(before.yaw, yaw)) < 32
                && Math.abs(pitch - before.pitch) < 28 && Math.abs(projection.m11() - before.projection.m11()) < 0.2f;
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
        float radians = (float)(Math.PI / 180);
        float predictedPitch = pitch + clamp((pitch - before.pitch) * fraction);
        return new Matrix4f(projection).rotateX(pitch * radians)
                .rotateY(-clamp(delta(before.yaw, yaw) * fraction) * radians)
                .rotateX(-predictedPitch * radians).mul(new Matrix4f(projection).invert());
    }

    private static float clamp(float degrees) { return Math.max(-10, Math.min(10, degrees)); }
}
