package art.arcane.auramflow.display;

final class LoadControl {
    enum Tier { FULL, LIGHT }
    private int pressure;
    private long probe;
    private long cooldown = 500_000_000L;
    private String reason;

    String reason(long now) { return now < probe ? reason : "normal"; }

    Tier tier(long now) {
        return now < probe ? Tier.LIGHT : Tier.FULL;
    }

    void observe(long now, long period, long gpuTime, boolean late) {
        boolean slow = late || gpuTime > period / 2;
        pressure = slow ? Math.min(6, pressure + 2) : Math.max(0, pressure - 1);
        if (pressure >= 4 && now >= probe) {
            if (probe > 0 && now - probe < 250_000_000L) cooldown = Math.min(4_000_000_000L, cooldown * 2);
            else cooldown = 500_000_000L;
            probe = now + cooldown;
            reason = late ? "deadline" : "gpu";
            pressure = 0;
        }
    }
}
