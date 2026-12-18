package art.arcane.auramflow.display;

final class Cadence {
    enum Action { WAIT, REAL, FILL, IDLE }
    static final long STALL = 200_000_000L;
    private long period;
    private long deadline;
    private boolean fasterNative;
    private long cost, misses, lastStart;
    private boolean pacedSwap;

    long deadline() { return deadline; }
    long period() { return period; }
    long misses() { return misses; }
    long lead() { return Math.min(period * 2 / 3, cost); }
    long wake() { return deadline - lead(); }
    boolean pacedSwap() { return pacedSwap; }

    long target(long now, boolean fresh) {
        return deadline == 0 || fresh && fasterNative || now > deadline + period / 2 ? now : deadline;
    }

    void pair(long gap) {
        fasterNative = gap > 0 && gap < period;
    }

    void configure(int fps) {
        long nextPeriod = Math.round(1_000_000_000d / fps);
        if (nextPeriod != period) {
            period = nextPeriod;
            deadline = 0;
            lastStart = cost = 0;
            pacedSwap = false;
            fasterNative = false;
        }
    }

    Action choose(long now, boolean available, long age) {
        if (!available && age >= STALL) return Action.IDLE;
        if (available && fasterNative) return Action.REAL;
        if (now < wake()) return Action.WAIT;
        return available ? Action.REAL : Action.FILL;
    }

    void presented(long start, long end) {
        completed(start, start, start, end, 0, false);
    }

    void completed(long target, long start, long swap, long end, long work, boolean vsync) {
        if (lastStart != 0 && start - lastStart < STALL && end > deadline + period / 2)
            misses += (end - deadline + period / 2) / period;
        lastStart = start;
        long estimate = Math.min(period, work);
        cost += (estimate - cost) / (estimate > cost ? 3 : 16);
        pacedSwap = vsync && end - swap > period / 3;
        long next = target + period;
        if (pacedSwap && Math.abs(end - target) < period / 2) next += (end - target) / 4;
        deadline = Math.max(next, Math.max(end + period / 2, start + period * 3 / 4));
    }
}
