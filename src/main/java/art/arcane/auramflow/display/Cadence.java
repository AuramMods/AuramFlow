package art.arcane.auramflow.display;

import art.arcane.auramflow.Settings;

final class Cadence {
    enum Action { WAIT, REAL, FILL, IDLE }
    static final long STALL = 200_000_000L;
    private long period;
    private long deadline;
    private long interval;
    private long carry;
    private long sceneInterval;
    private int sceneSlot;
    private int steps;
    private float remaining;

    long deadline() { return deadline; }
    long period() { return period; }

    static boolean nativeEnough(double rate, int target, boolean assisting) {
        return rate >= target * (assisting ? .985 : .94);
    }

    void pair(long gap, Settings.Mode timing, boolean stationary, float predicted) {
        steps = 0;
        sceneSlot = 0;
        if (gap <= 0 || gap > STALL) {
            interval = sceneInterval = carry = 0;
            return;
        }
        interval = interval == 0 ? gap : (2 * interval + 3 * gap) / 5;
        sceneInterval = sceneInterval == 0 ? gap : (7 * sceneInterval + gap) / 8;
        if (stationary) {
            sceneSlot = 1;
            return;
        }
        int slots = (int)((gap + carry) / period);
        carry = (gap + carry) % period;
        remaining = 1 - predicted;
        if (slots < 2 || remaining <= .02f) return;
        steps = switch (timing) {
            case PREDICT -> 0;
            case AUTO -> slots >= 3 ? 1 : 0;
            case INTERPOLATE -> Math.min(slots - 1, (int)(25_000_000L / period));
        };
        steps = Math.min(steps, Math.max(0, Math.round(remaining * slots) - 1));
    }

    float interpolate(long age) {
        if (age >= STALL) return 0;
        if (sceneSlot != 0) {
            if (age >= 2 * sceneInterval) return 0;
            float phase = (float)(sceneSlot * period) / Math.max(2 * period, sceneInterval);
            return phase <= .85f ? phase - 1 : -.15f / (1 + (phase - .85f) / .15f);
        }
        if (steps == 0 || age + period > interval + period / 2) return 0;
        return -remaining * steps / (steps + 1);
    }

    void blended(float fraction) {
        if (sceneSlot != 0) {
            sceneSlot++;
            return;
        }
        remaining = -fraction;
        steps--;
    }

    float predict(long elapsed) {
        if (interval == 0 || elapsed <= 0) return 0;
        float phase = (float)elapsed / interval;
        if (phase <= .85f) return phase;
        float extra = phase - .85f;
        return .85f + extra / (1 + extra * 2.5f);
    }

    void configure(int fps) {
        long nextPeriod = Math.round(1_000_000_000d / fps);
        if (nextPeriod != period) {
            period = nextPeriod;
            deadline = 0;
            interval = sceneInterval = carry = 0;
            steps = sceneSlot = 0;
        }
    }

    Action choose(long now, boolean available, boolean motion, long age) {
        if (!available && (!motion || age >= STALL)) return Action.IDLE;
        if (now < deadline) return Action.WAIT;
        return available ? Action.REAL : Action.FILL;
    }

    void presented(long start, long end) {
        long next = deadline == 0 ? start + period : deadline + period;
        deadline = Math.max(next < start ? start + period : Math.max(next, start + period * 3 / 4), end);
    }
}
