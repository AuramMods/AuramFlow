package art.arcane.auramflow.display;

import org.joml.Matrix4f;

record View(long time, int scene, float yaw, float pitch, float aimYaw, float aimPitch,
            double east, double up, double south, Matrix4f projection) {
    record Turn(float yaw, float pitch) {}

    record Look(View source, long time, float yaw, float pitch, long anchor, float startYaw, float startPitch) {
        static Look processed(View source, long time, float yaw, float pitch, Look last) {
            long gap = last == null ? 0 : time - last.time;
            if (last == null || gap < 0 || gap > 75_000_000 || last.source.scene != source.scene)
                return new Look(source, time, yaw, pitch, time, yaw, pitch);
            if (gap < 4_000_000 && (source == last.source || time - last.anchor < 4_000_000))
                return new Look(source, time, yaw, pitch, last.anchor, last.startYaw, last.startPitch);
            return new Look(source, time, yaw, pitch, last.time, last.yaw, last.pitch);
        }

        Turn preview(View frame, View before, long now, int strength) {
            if (strength == 0 || time > now || now - time >= Cadence.STALL || frame.scene != source.scene) return null;
            if (frame.time > time && (before.time > time || Math.abs(delta(frame.aimYaw, yaw)) > .01f
                    || Math.abs(frame.aimPitch - pitch) > .01f)) return null;
            if (frame != source && !(frame.time < source.time ? source.continuous(frame) : frame.continuous(source))) return null;
            long interval = time - anchor;
            long horizon = Math.min(66_666_667L, Math.max(0, frame.time - before.time));
            float phase = interval < 4_000_000 || interval > 75_000_000 ? 0 : Math.min(1f, (float)Math.min(now - time, horizon) / interval);
            return frame.turn(delta(frame.aimYaw, yaw) + delta(startYaw, yaw) * phase,
                    pitch - frame.aimPitch + (pitch - startPitch) * phase, strength / 100f);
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

    Turn turn(View before, float phase) {
        return turn(delta(before.yaw, yaw), pitch - before.pitch, phase);
    }

    Turn turn(float horizontal, float vertical, float scale) {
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
        return sourceFromTarget(turn(before, fraction));
    }

    Matrix4f sourceFromTarget(Turn turn) {
        float radians = (float)(Math.PI / 180);
        return new Matrix4f(projection).rotateX(pitch * radians)
                .rotateY(-turn.yaw * radians)
                .rotateX(-(pitch + turn.pitch) * radians).mul(new Matrix4f(projection).invert());
    }

}
