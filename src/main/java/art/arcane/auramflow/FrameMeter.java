package art.arcane.auramflow;

public final class FrameMeter {
    public static final FrameMeter INSTANCE = new FrameMeter();
    public enum Kind { REAL, GENERATED, REPEAT }
    public record Motion(long viewNanos, long sampleNanos, float sourceYaw, float sourcePitch,
                         float requestedYaw, float requestedPitch, float appliedYaw, float appliedPitch,
                         float projectionX, float projectionY, long sampledNanos, long inputNanos) {}
    private Motion motion;
    public record Timing(long deadlineNanos, long startNanos, long drawEndNanos, long swapNanos, long readyNanos,
                         long copyCpuNanos, long copyGpuNanos, long pairGpuNanos, long drawGpuNanos, long blitGpuNanos,
                         long parkedNanos, long notReady, long discarded, long missed, long leadNanos, String reason) {}
    private Timing timing;
    public void timing(Timing timing) { this.timing = timing; }

    public boolean recording() { return Feedback.active() != null; }
    public void motion(Motion motion) { this.motion = motion; }
    public record Rates(int real, int generated, int repeats) {
        public int total() { return real + generated; }
        public int swaps() { return total() + repeats; }
    }

    private final long[] times = new long[4096];
    private final Kind[] kinds = new Kind[times.length];
    private int cursor;
    private int size;
    private long dropped, failed, produced, late;
    private volatile String status = Boolean.getBoolean("auramflow.disable") ? "Startup off" : "No sharing";
    private volatile int target, refresh;
    private volatile String tier = "OFF";
    private volatile long gpuNanos;

    public void load(String tier, long elapsed) {
        this.tier = tier;
        if (elapsed > 0 || tier.equals("OFF")) gpuNanos = elapsed;
    }
    public String tier() { return tier; }
    public long gpuNanos() { return gpuNanos; }

    public void state(String status, int target, int refresh) {
        this.status = status;
        this.target = target;
        this.refresh = refresh;
    }

    public String status() {
        if (tier.equals("OFF")) return status;
        return status + " " + target + (tier.equals("LIGHT") ? " Lite" : "");
    }

    public synchronized void drop() { dropped++; }
    public synchronized long dropped() { return dropped; }
    public synchronized void failure() { failed++; }
    public synchronized long failed() { return failed; }
    public synchronized void produce() { produced++; }
    public synchronized long produced() { return produced; }
    public synchronized void late() { late++; }

    public synchronized void presented(long now, Kind kind, long id, long submitted, long camera, float phase) {
        swapped(now, kind);
        Feedback capture = Feedback.active();
        if (capture != null) capture.add(now, kind, id, submitted, camera, phase, status, target, refresh, tier,
                gpuNanos, produced, dropped, failed, late, motion, timing);
        motion = null;
        timing = null;
    }

    public synchronized void swapped(long now, Kind kind) {
        times[cursor] = now;
        kinds[cursor] = kind;
        cursor = (cursor + 1) % times.length;
        size = Math.min(size + 1, times.length);
    }

    public synchronized Rates rates(long now, int windowMillis) {
        int real = 0, generated = 0, repeats = 0;
        for (int offset = 1; offset <= size; offset++) {
            int index = (cursor + times.length - offset) % times.length;
            if (now - times[index] >= windowMillis * 1_000_000L) break;
            switch (kinds[index]) {
                case REAL -> real++;
                case GENERATED -> generated++;
                case REPEAT -> repeats++;
            }
        }
        float factor = 1000f / windowMillis;
        return new Rates(Math.round(real * factor), Math.round(generated * factor), Math.round(repeats * factor));
    }
}
