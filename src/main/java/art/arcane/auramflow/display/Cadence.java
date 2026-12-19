package art.arcane.auramflow.display;

final class Cadence {
    enum Action { WAIT, REAL, FILL, IDLE }
    static final long STALL = 200_000_000L;
    private long period;
    private long deadline;
    private boolean fasterNative;
    private long cost, misses;
    private long swapLead, lastSwap, lastReturn;

    long deadline() { return deadline; }
    long period() { return period; }
    long misses() { return misses; }

    long lead() {
        if (fasterNative) return 0;
        long draw = Math.min(period * 2 / 3, cost);
        return Math.min(period, draw + Math.max(0, deadline - submitAt(deadline)));
    }

    long wake() { return deadline - lead(); }

    long submitAt(long target) {
        if (fasterNative || swapLead == 0) return target;
        long earliest = Math.max(lastSwap + period * 2 / 3, lastReturn + period / 3);
        return Math.max(target - swapLead, earliest);
    }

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
            lastReturn = lastSwap = cost = swapLead = 0;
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
        if (lastReturn != 0 && start - lastReturn < STALL && end > deadline + period / 2)
            misses += (end - deadline + period / 2) / period;
        long estimate = Math.min(period, work);
        cost += (estimate - cost) / (estimate > cost ? 3 : 16);
        long blocked = end - swap;
        boolean pacing = vsync && blocked > period / 3;
        if (!vsync) swapLead = 0;
        else if (pacing) swapLead = Math.min(period * 2 / 3, swapLead + blocked);
        else swapLead = Math.max(0, swapLead - period / 8);
        long next = target + period;
        if (pacing && Math.abs(end - lastReturn - period) < period / 4)
            next += (end - target) / 4;
        deadline = Math.max(next, Math.max(end + period / 2, start + period * 3 / 4));
        lastSwap = swap;
        lastReturn = end;
    }
}
