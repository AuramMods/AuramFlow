package art.arcane.auramflow.display;

final class LoadControl {
    enum Tier { FULL, LIGHT }
    private int pressure;
    private long probe;

    Tier tier(long now) {
        return now < probe ? Tier.LIGHT : Tier.FULL;
    }

    void observe(long now, long period, long gpuTime, boolean late) {
        boolean slow = late || gpuTime > period / 2;
        pressure = slow ? Math.min(6, pressure + 2) : Math.max(0, pressure - 1);
        if (pressure >= 4) probe = now + 500_000_000L;
    }
}
