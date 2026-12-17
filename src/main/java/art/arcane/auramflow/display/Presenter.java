package art.arcane.auramflow.display;

import art.arcane.auramflow.AuramFlow;
import art.arcane.auramflow.FrameMeter;
import art.arcane.auramflow.Settings;
import org.lwjgl.opengl.GL;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL32C.*;

final class Presenter implements Runnable {
    private final ArrayBlockingQueue<Snapshot> free = new ArrayBlockingQueue<>(4);
    private record Offer(Snapshot frame, int fps) {}
    private final AtomicReference<Offer> pending = new AtomicReference<>();
    private final Thread thread = new Thread(this, "AuramFlow presenter");
    private final Output output;
    private final Cadence clock = new Cadence();
    private final LoadControl load = new LoadControl();
    private LoadControl.Tier tier = LoadControl.Tier.FULL;
    private boolean stationary;
    private boolean sceneChanged;
    private boolean scanning;
    private Snapshot previous, current, held;
    volatile View.Look look;
    private View.Turn lastPreview;
    private float lastPrediction;
    private long lastReal;
    private volatile boolean stopping;
    volatile boolean failed;

    Presenter(Output output) {
        this.output = output;
        for (int index = 0; index < 4; index++) free.add(new Snapshot());
        thread.setDaemon(true);
        thread.start();
    }

    Snapshot acquire() { return free.poll(); }

    void discard(Snapshot snapshot) {
        if (snapshot == null) return;
        if (snapshot.fence != 0) {
            glDeleteSync(snapshot.fence);
            snapshot.fence = 0;
        }
        free.add(snapshot);
    }

    void submit(Snapshot frame) {
        Offer stale = pending.getAndSet(new Offer(frame, frame.fps));
        if (stale != null) {
            FrameMeter.INSTANCE.drop();
            discard(stale.frame);
        }
        LockSupport.unpark(thread);
    }

    private void retire(Snapshot snapshot) {
        if (snapshot == null) return;
        snapshot.fence = Display.fence();
        free.add(snapshot);
    }

    private void measure(Snapshot frame, long now) {
        long elapsed = output.timer.sample();
        boolean late = now - frame.submitted > 2 * clock.period() || current != null && frame.id > current.id + 1;
        if (late) FrameMeter.INSTANCE.late();
        load.observe(now, clock.period(), elapsed, late);
        var next = frame.settings.debug == Settings.Debug.NORMAL ? load.tier(now) : LoadControl.Tier.FULL;
        if (tier != next) {
            tier = next;
            output.warp().light(tier != LoadControl.Tier.FULL);
        }
        FrameMeter.INSTANCE.load(tier.name(), elapsed);
    }

    private void synthesize(Snapshot source, Snapshot before, float fraction, boolean worldMotion, View.Turn preview) {
        output.timer.begin();
        try { output.warp().draw(source, before, fraction, worldMotion, preview); }
        finally { output.timer.end(); }
    }

    private FrameMeter.Kind kind(Settings config, boolean worldMotion) {
        return worldMotion && config.debug == Settings.Debug.NORMAL ? FrameMeter.Kind.GENERATED : FrameMeter.Kind.REPEAT;
    }

    @Override public void run() {
        try {
            output.attach();
            while (!stopping) step();
        } catch (Throwable failure) {
            failed = true;
            AuramFlow.LOG.error("AuramFlow: presenter failed, returning to real frames", failure);
        } finally {
            try {
                if (glfwGetCurrentContext() == output.window) {
                    output.release();
                    retire(previous);
                    retire(current);
                    retire(held);
                }
            } finally {
                GL.setCapabilities(null);
                glfwMakeContextCurrent(0);
            }
        }
    }

    private void accept(Offer next) {
        retire(previous);
        previous = null;
        held = next.frame;
        held.recycle();
        long now = System.nanoTime();
        clock.configure(next.fps);
        measure(held, now);
        boolean continuous = held.follows(current) && held.fps == current.fps;
        stationary = continuous && (!held.moving(current, 1) || held.view.idleSway(current.view, held.height));
        long gap = continuous ? held.view.time() - current.view.time() : 0;
        clock.pair(gap, held.settings.mode, stationary, lastPreview == null ? lastPrediction : 1);
        sceneChanged = false;
        scanning = stationary && clock.interpolate(0) < 0 && held.settings.debug == Settings.Debug.NORMAL;
        if (scanning) output.warp().scan(held, current);
    }

    private void step() {
        if (held == null) {
            Offer next = pending.getAndSet(null);
            if (next != null) accept(next);
        }
        if (current == null && held == null) {
            LockSupport.park();
            return;
        }
        long now = System.nanoTime();
        long age = current == null ? 0 : now - current.submitted;
        switch (clock.choose(now, held != null, age)) {
            case IDLE -> LockSupport.park();
            case WAIT -> {
                long remaining = clock.deadline() - now;
                LockSupport.parkNanos(remaining > 1_000_000L ? remaining * 65 / 100 : remaining);
            }
            case REAL -> presentPair(now);
            case FILL -> predict(now);
        }
    }

    private void presentPair(long now) {
        float fraction = clock.interpolate(now - held.submitted);
        View.Look input = look;
        boolean turning = input != null && input.source() == held.view && held.settings.camera > 0;
        if (!turning && fraction < 0 && pending.get() == null && held.settings.debug == Settings.Debug.NORMAL) {
            if (scanning && output.warp().scanReady()) {
                sceneChanged = output.warp().sceneChanged();
                scanning = false;
            }
            if (!stationary || sceneChanged || scanning) {
                synthesize(held, current, fraction, true, null);
                if (!stopping && pending.get() == null && System.nanoTime() - held.submitted < Cadence.STALL) {
                    output.renderStart = held.renderStart;
                    output.swap(kind(held.settings, !stationary || sceneChanged), held.id, held.submitted, fraction);
                    clock.blended(fraction);
                    clock.presented(now, System.nanoTime());
                    return;
                }
            }
        }
        previous = current;
        current = held;
        held = null;
        lastPrediction = 0;
        lastPreview = null;
        lastReal = now;
        if (current.settings.debug != Settings.Debug.NORMAL) output.warp().draw(current, current.follows(previous) ? previous : current, 0, false, null);
        else output.real(current.composite, current.width, current.height, current.width, current.height);
        output.renderStart = current.renderStart;
        output.swap(FrameMeter.Kind.REAL, current.id, current.submitted, 0);
        long returned = System.nanoTime();
        clock.presented(now, returned);
        if (returned - now > 2 * clock.period()) load.observe(returned, clock.period(), 0, true);
    }

    private void predict(long now) {
        float fraction = clock.predict(now - lastReal);
        View.Look input = look;
        var settings = current.settings;
        View.Turn preview = input == null || settings.debug != Settings.Debug.NORMAL ? null
                : input.preview(current.view, fraction, current.height, settings.maxMotion, settings.camera);
        boolean worldMotion = preview != null ? !preview.equals(lastPreview)
                : !stationary && current.moving(previous, fraction - lastPrediction);
        if (pending.get() != null) return;
        synthesize(current, previous == null ? current : previous, fraction, worldMotion, preview);
        if (pending.get() != null || stopping) return;
        if (System.nanoTime() - current.submitted >= Cadence.STALL) {
            FrameMeter.INSTANCE.late();
            return;
        }
        output.swap(kind(current.settings, worldMotion), current.id, current.submitted, fraction);
        lastPreview = preview;
        if (worldMotion) lastPrediction = fraction;
        clock.presented(now, System.nanoTime());
    }

    void close() {
        stopping = true;
        LockSupport.unpark(thread);
        boolean interrupted = false;
        while (thread.isAlive()) {
            try { thread.join(); }
            catch (InterruptedException interruption) { interrupted = true; }
        }
        if (interrupted) Thread.currentThread().interrupt();
        Offer last = pending.getAndSet(null);
        if (last != null) discard(last.frame);
        free.forEach(Snapshot::close);
        free.clear();
    }
}
