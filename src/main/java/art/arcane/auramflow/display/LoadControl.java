package art.arcane.auramflow.display;

final class LoadControl {
    enum Tier { FULL, LIGHT, REST }
    private int pressure, backlog;
    private long resume, probe;
    private long lastDrop;

    Tier tier(long now) {
        if (now < resume) return Tier.REST;
        return now < probe || pressure >= 4 ? Tier.LIGHT : Tier.FULL;
    }

    boolean overloaded(long swapAge, long period, long queueBudget) {
        long limit = Math.max(2 * period, queueBudget + period / 2);
        backlog = swapAge > limit ? backlog + 3 : Math.max(0, backlog - 1);
        return backlog >= 9;
    }

    void observe(long now, boolean late, long drops, long cooldown) {
        if (drops != lastDrop) {
            lastDrop = drops;
            pressure += 4;
        } else if (late) pressure += 2;
        else pressure = Math.max(0, pressure - 1);
        if (pressure >= 10) {
            resume = now + cooldown;
            probe = resume + cooldown / 2;
            pressure = 0;
        } else if (pressure >= 4) probe = Math.max(probe, now + cooldown / 2);
    }
}
