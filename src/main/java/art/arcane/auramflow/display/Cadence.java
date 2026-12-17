package art.arcane.auramflow.display;

final class Cadence {
    enum Action { WAIT, REAL, FILL, IDLE }
    private long period;
    private long deadline;
    private int streak;
    private long surplus;

    long deadline() { return deadline; }
    long period() { return period; }
    int streak() { return streak; }

    static boolean nativeEnough(double rate, int target, boolean assisting) {
        return rate >= target * (assisting ? .985 : .94);
    }

    void pair(long duration) {
        surplus = duration > 0 && duration < 5 * period ? Math.min(2 * period, Math.max(0, surplus + duration - period)) : 0;
    }

    float interpolate(long now, long older, long newer, long delay, long maxAge) {
        long duration = newer - older;
        if (duration <= 0 || duration > maxAge || now < newer || surplus < period * 9 / 10) return 0;
        long age = now - newer;
        if (age + period > Math.min(duration, Math.min(delay, maxAge)) + period / 5) return 0;
        float phase = (float)(now - Math.min(delay, duration * 3 / 4) - older) / duration;
        return phase > 0.05f && phase < 0.92f ? phase - 1 : 0;
    }

    void configure(int fps) {
        long nextPeriod = Math.round(1_000_000_000d / fps);
        if (nextPeriod != period) {
            period = nextPeriod;
            deadline = 0;
            streak = 0;
            surplus = 0;
        }
    }

    Action choose(long now, boolean available, boolean motion, long age, long maxAge, int limit) {
        if (!available && (!motion || streak >= limit || age > maxAge)) return Action.IDLE;
        if (now < deadline) return Action.WAIT;
        return available ? Action.REAL : Action.FILL;
    }

    void presented(long start, long end, boolean real) {
        streak = real ? 0 : streak + 1;
        if (!real) surplus = Math.max(0, surplus - period);
        long next = deadline == 0 ? start + period : deadline + period;
        deadline = Math.max(Math.max(next, start + period * 3 / 4), end);
        if (next < start) deadline = Math.max(start + period, end);
    }
}
