package art.arcane.auramflow.display;

final class Trajectory {
    record Sample(long time, float phase, View.Turn turn, boolean rotated) {}

    private static final double MAX_CATCH_UP = 1.5;
    private final long budget;
    private long display, sample, endpoint, previousGap;
    private double speed = 1;
    private float yaw, pitch;

    Trajectory(int maxLatencyMs) {
        budget = maxLatencyMs * 1_000_000L;
    }

    boolean finished(View source, long deadline) {
        return display == 0 || sample + (deadline - display) * speed >= source.time() - 1_000L;
    }

    boolean takeNext(Snapshot current, Snapshot next, long deadline, long period) {
        if (!next.compatible(current) || next.settings != current.settings || finished(current.view, deadline)) return true;
        long gap = next.view.time() - current.view.time();
        if (gap <= period || deadline - current.submitted >= Cadence.STALL
                || deadline - next.submitted >= budget - gap) return true;
        speed = Math.max(speed, Math.min(MAX_CATCH_UP, (double)previousGap / gap));
        return finished(current.view, deadline);
    }

    Sample evaluate(View source, View before, long deadline, long submitted, long period, boolean stationary) {
        long gap = source.time() - before.time();
        long age = Math.max(0, deadline - submitted);
        long elapsed = deadline - display;
        boolean reset = display == 0 || elapsed >= Cadence.STALL;
        if (gap <= period || age >= budget) {
            sample = source.time();
            speed = 1;
        } else {
            double minimumSpeed = Math.max(1, (double)gap / budget);
            if (reset || endpoint != source.time()) {
                boolean held = !reset && sample == before.time();
                elapsed = reset ? age : elapsed - Math.round((before.time() - sample) / speed);
                sample = before.time();
                long waiting = Math.max(0, age - Math.max(period, gap / 2));
                speed = Math.max(minimumSpeed, Math.min(MAX_CATCH_UP, 1 + (double)waiting / gap));
                if (held && previousGap > 0 && gap > previousGap * 3 / 2) {
                    speed = Math.max(speed, (double)gap / Math.max(2 * period, previousGap));
                }
            }
            sample = Math.min(source.time(), sample + Math.round(Math.max(0, elapsed) * speed));
            sample = Math.max(sample, source.time() - Math.round((budget - age) * minimumSpeed));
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
