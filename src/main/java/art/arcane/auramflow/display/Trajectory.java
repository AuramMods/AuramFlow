package art.arcane.auramflow.display;

final class Trajectory {
    record Sample(long time, float phase, View.Turn turn, boolean rotated) {}

    private long display, sample, endpoint, previousGap;
    private double speed = 1;
    private float yaw, pitch;

    boolean finished(View source, long deadline) {
        return display == 0 || sample + (deadline - display) * speed >= source.time() - 1_000L;
    }

    Sample evaluate(View source, View before, long deadline, long ready, long period, boolean stationary) {
        long gap = source.time() - before.time();
        long elapsed = deadline - display;
        boolean reset = display == 0 || elapsed >= Cadence.STALL;
        if (gap <= period) {
            sample = source.time();
            speed = 1;
        } else {
            if (reset || endpoint != source.time()) {
                boolean held = !reset && sample == before.time();
                elapsed = reset ? deadline - ready : elapsed - Math.round((before.time() - sample) / speed);
                sample = before.time();
                long waiting = Math.max(0, deadline - ready - Math.max(period, gap / 2));
                speed = 1 + Math.min(.5, (double)waiting / gap);
                if (held && previousGap > 0 && gap > previousGap * 3 / 2) {
                    speed = Math.max(speed, (double)gap / Math.max(2 * period, previousGap));
                }
            }
            sample = Math.min(source.time(), sample + Math.round(Math.max(0, elapsed) * speed));
        }
        endpoint = source.time();
        previousGap = gap;
        float phase = gap <= period ? 0 : (float)(sample - source.time()) / gap;
        View.Turn turn = source.turn(before, stationary ? 0 : phase);
        float nextYaw = (source.yaw() + turn.yaw()) % 360;
        float nextPitch = source.pitch() + turn.pitch();
        boolean rotated = display != 0 && (Math.abs(View.delta(yaw, nextYaw)) > .0001f || Math.abs(pitch - nextPitch) > .0001f);
        yaw = nextYaw;
        pitch = nextPitch;
        display = deadline;
        return new Sample(sample, phase, turn, rotated);
    }
}
