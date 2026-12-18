package art.arcane.auramflow.display;

import art.arcane.auramflow.Settings;

final class Trajectory {
    record Sample(long time, float phase, View.Turn requested, View.Turn applied, boolean rotated) {}

    private long display, sample, lag, gap, delay;
    private float yaw, pitch;

    void pair(View source, View before, long submitted, long period, Settings.Mode mode) {
        long render = Math.max(0, submitted - source.time());
        if (gap == 0 || before == null) {
            display = sample = 0;
            lag = render;
        } else {
            lag += Math.max(-period, Math.min(period, render - lag)) / 8;
            lag = Math.min(lag, render + period);
        }
        gap = before == null ? 0 : source.time() - before.time();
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
        if (tracking && phase <= 1.25f) {
            float step = strength == 0 ? 0 : (float)elapsed / gap;
            float horizontal = reconcile(View.delta(yaw, source.yaw() + turn.yaw()), View.delta(before.yaw(), source.yaw()) * step, elapsed, input != null);
            float vertical = reconcile(source.pitch() - pitch + turn.pitch(), (source.pitch() - before.pitch()) * step, elapsed, input != null);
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

    private static float reconcile(float correction, float expected, long elapsed, boolean liveAim) {
        if (liveAim && correction * expected >= 0) return correction;
        float recovery = Math.min(1f, elapsed / 16_666_667f);
        float step = expected + (correction - expected) * recovery;
        if (step * expected > 0 && Math.abs(step) > Math.abs(expected) * 1.2f) return expected * 1.2f;
        return step;
    }
}
