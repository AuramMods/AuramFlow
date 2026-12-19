package art.arcane.auramflow.display;

final class Shutter {
    private long lastTime, lastSource, lastSwap;
    private float lastExposure;

    float exposure(long id, long sample, long end, long interval, long now) {
        if (interval <= 0 || interval >= Cadence.STALL || lastTime == 0 || now - lastSwap >= Cadence.STALL
                || id < lastSource || id > lastSource + 1 || sample > end || sample < lastTime) return 0;
        if (id == lastSource && sample == lastTime) return lastExposure;
        long start = Math.max(lastTime, end - interval);
        return Math.max(0, (float)(sample - start) / interval);
    }

    void presented(long id, long sample, float exposure, long now) {
        lastSource = id;
        lastTime = sample;
        lastExposure = exposure;
        lastSwap = now;
    }
}
