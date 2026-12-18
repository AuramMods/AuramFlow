package art.arcane.auramflow.display;

import art.arcane.auramflow.Settings;

final class Trajectory {
    record Sample(long time, float phase, View.Turn requested, View.Turn applied, boolean rotated) {}

    private long display, sample, lag, gap, delay;
    private float yaw, pitch;

    void pair(View source, View before, long submitted, long period, Settings.Mode mode) {
        if (gap == 0) display = sample = 0;
        gap = before == null ? 0 : source.time() - before.time();
        long render = Math.max(0, submitted - source.time());
        if (gap == 0) {
            display = sample = 0;
            lag = render;
        } else {
            lag += Math.max(-period, Math.min(period, render - lag)) / 8;
        }
        delay = gap <= period ? 0 : switch (mode) {
            case PREDICT -> 0;
            case AUTO -> Math.min(period, gap / 2);
            case INTERPOLATE -> Math.min(50_000_000L, gap);
        };
    }

    Sample evaluate(View source, View before, long deadline, int strength, View.Turn input, boolean nativeFrame) {
        long elapsed = deadline - display;
        boolean tracking = display != 0 && elapsed > 0 && elapsed < Cadence.STALL && gap > 0 && !nativeFrame;
        long target = nativeFrame || gap == 0 ? source.time() : deadline - lag - delay;
        if (tracking) target = Math.max(sample + elapsed * 4 / 5, Math.min(sample + elapsed * 6 / 5, target));
        sample = target;
        float phase = gap == 0 ? 0 : Math.max(-1, (float)(target - source.time()) / gap);
        if (phase > 1.25f) phase = 1.25f + (phase - 1.25f) / (1 + 4 * (phase - 1.25f));
        View.Turn requested = source.turn(before, phase * strength / 100f);
        View.Turn turn = input == null ? requested : input;
        if (tracking && input == null && strength == 100 && phase <= 1.25f) {
            float step = (float)elapsed / gap;
            float horizontal = reconcile(View.delta(yaw, source.yaw()) + turn.yaw(), View.delta(before.yaw(), source.yaw()) * step);
            float vertical = reconcile(source.pitch() - pitch + turn.pitch(), (source.pitch() - before.pitch()) * step);
            turn = source.turn(View.delta(source.yaw(), yaw) + horizontal, pitch - source.pitch() + vertical, 1);
        }
        float nextYaw = (source.yaw() + turn.yaw()) % 360;
        float nextPitch = source.pitch() + turn.pitch();
        boolean rotated = display != 0 && (Math.abs(View.delta(yaw, nextYaw)) > .0001f || Math.abs(pitch - nextPitch) > .0001f);
        yaw = nextYaw;
        pitch = nextPitch;
        display = deadline;
        return new Sample(target, phase, requested, turn, rotated);
    }

    private static float reconcile(float correction, float expected) {
        if (Math.abs(expected) < .0001f) return correction;
        float margin = Math.abs(expected) * .2f;
        return Math.max(expected - margin, Math.min(expected + margin, correction));
    }
}
