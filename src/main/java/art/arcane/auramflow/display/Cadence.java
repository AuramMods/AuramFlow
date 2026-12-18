package art.arcane.auramflow.display;

final class Cadence {
    enum Action { WAIT, REAL, FILL, IDLE }
    static final long STALL = 200_000_000L;
    private long period;
    private long deadline;
    private boolean fasterNative;

    long deadline() { return deadline; }
    long period() { return period; }

    void pair(long gap) {
        fasterNative = gap > 0 && gap < period;
    }

    void configure(int fps) {
        long nextPeriod = Math.round(1_000_000_000d / fps);
        if (nextPeriod != period) {
            period = nextPeriod;
            deadline = 0;
            fasterNative = false;
        }
    }

    Action choose(long now, boolean available, long age) {
        if (!available && age >= STALL) return Action.IDLE;
        if (available && fasterNative) return Action.REAL;
        if (now < deadline) return Action.WAIT;
        return available ? Action.REAL : Action.FILL;
    }

    void presented(long start, long end) {
        long next = deadline == 0 || start < deadline ? start + period : deadline + period;
        deadline = Math.max(next < start ? start + period : Math.max(next, start + period * 3 / 4), end);
    }
}
