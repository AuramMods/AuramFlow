package art.arcane.auramflow.display;

final class Cadence {
    enum Action { WAIT, REAL, FILL, IDLE }
    private long period;
    private long deadline;
    private int streak;

    long deadline() { return deadline; }
    long period() { return period; }
    int streak() { return streak; }

    void configure(int fps) {
        long nextPeriod = Math.round(1_000_000_000d / fps);
        if (nextPeriod != period) {
            period = nextPeriod;
            deadline = 0;
            streak = 0;
        }
    }

    Action choose(long now, boolean available, boolean motion, long age, long maxAge, int limit) {
        if (!available && (!motion || streak >= limit || age > maxAge)) return Action.IDLE;
        if (now < deadline) return Action.WAIT;
        return available ? Action.REAL : Action.FILL;
    }

    void presented(long start, long end, boolean real) {
        streak = real ? 0 : streak + 1;
        long next = deadline == 0 ? start + period : deadline + period;
        deadline = Math.max(Math.max(next, start + period * 3 / 4), end);
        if (next < start) deadline = Math.max(start + period, end);
    }
}
