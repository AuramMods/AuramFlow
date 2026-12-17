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
    private long lost;
    private boolean objectMotion;
    private Snapshot previous, current, held;
    private float lastPrediction;
    private long lastReal;
    private volatile boolean stopping;
    volatile boolean failed;
    volatile boolean backlogged;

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
        var options = frame.settings;
        long elapsed = output.timer.sample();
        if (current != null) lost += Math.max(0, frame.id - current.id - 1);
        boolean late = now - frame.submitted > options.queueMillis * 1_000_000L;
        if (late) FrameMeter.INSTANCE.late();
        boolean slow = elapsed > options.gpuTenths * 100_000L || late;
        load.observe(now, slow, lost, options.recovery * 1_000_000L);
        var next = options.adaptive && options.debug == Settings.Debug.NORMAL ? load.tier(now) : LoadControl.Tier.FULL;
        if (tier != next) {
            tier = next;
            output.warp().light(tier != LoadControl.Tier.FULL);
        }
        FrameMeter.INSTANCE.load(tier.name(), elapsed);
    }

    private void synthesize(Snapshot source, Snapshot before, float fraction, boolean worldMotion) {
        output.timer.begin();
        try { output.warp().draw(source, before, fraction, worldMotion); }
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

    private void step() {
        Offer next = pending.get();
        if (next == null && current == null) {
            LockSupport.park();
            return;
        }
        clock.configure(next != null ? next.fps : current.fps);
        long now = System.nanoTime();
        long age = current == null ? 0 : now - current.submitted;
        var config = current == null ? Settings.current() : current.settings;
        boolean animate = current != null && current.animating(previous)
                && (config.mode != Settings.Mode.INTERPOLATE || !current.moving(previous, 1));
        boolean motion = current != null && !backlogged && tier != LoadControl.Tier.REST && (animate || config.mode != Settings.Mode.INTERPOLATE
                && (current.moving(previous, 1) || objectMotion));
        var action = clock.choose(now, next != null || held != null, motion, age, config.maxAge * 1_000_000L, config.fills);
        switch (action) {
            case IDLE -> LockSupport.park();
            case WAIT -> LockSupport.parkNanos(clock.deadline() - now);
            case REAL -> {
                if (held == null) {
                    if (!pending.compareAndSet(next, null)) return;
                    retire(previous);
                    previous = null;
                    held = next.frame;
                    held.recycle();
                    measure(held, now);
                    clock.pair(held.follows(current) ? held.submitted - current.submitted : 0);
                    lastPrediction = -1;
                }
                if (!backlogged && config.mode == Settings.Mode.INTERPOLATE && tier != LoadControl.Tier.REST && held.follows(current) && clock.streak() < config.fills
                        && pending.get() == null && held.fps == current.fps) {
                    long delay = Math.min(config.queueMillis, config.delay) * 1_000_000L;
                    long maxAge = config.maxAge * 1_000_000L;
                    float fraction = clock.interpolate(now, current.submitted, held.submitted, delay, maxAge);
                    if (fraction < 0 && fraction > lastPrediction && held.moving(current, fraction - lastPrediction)) {
                        synthesize(held, current, fraction, true);
                        if (!stopping && pending.get() == null && System.nanoTime() - held.submitted < Math.min(delay, maxAge)) {
                            output.renderStart = held.renderStart;
                            output.swap(kind(config, true), held.id, held.submitted, fraction);
                            lastPrediction = fraction;
                            clock.presented(now, System.nanoTime(), false);
                        }
                        return;
                    }
                }
                previous = current;
                current = held;
                held = null;
                objectMotion = false;
                lastPrediction = 0;
                lastReal = now;
                if (current.settings.debug != Settings.Debug.NORMAL) output.warp().draw(current, current.follows(previous) ? previous : current, 0, false);
                else output.real(current.composite, current.width, current.height, current.width, current.height);
                output.renderStart = current.renderStart;
                output.swap(FrameMeter.Kind.REAL, current.id, current.submitted, 0);
                long returned = System.nanoTime();
                clock.presented(now, returned, true);
                if (current.settings.adaptive && current.settings.debug == Settings.Debug.NORMAL
                        && load.overloaded(returned - current.submitted, clock.period(), current.settings.queueMillis * 1_000_000L)) {
                    backlogged = true;
                    return;
                }
                if (current.entityMotion && current.settings.objects && tier == LoadControl.Tier.FULL && current.follows(previous)
                        && !current.moving(previous, 1) && current.settings.mode != Settings.Mode.INTERPOLATE && pending.get() == null) {
                    output.timer.begin();
                    try { output.warp().prepare(current, previous); }
                    finally { output.timer.end(); }
                    objectMotion = true;
                }
            }
            case FILL -> {
                long gap = current.view.time() - previous.view.time();
                long horizon = config.horizon * 1_000_000L;
                if (config.mode == Settings.Mode.AUTO) horizon = Math.min(horizon, gap * (tier == LoadControl.Tier.FULL ? 95 : 65) / 100);
                float fraction = Math.min(1.15f, (float)Math.min(now - lastReal, horizon) / gap);
                boolean worldMotion = config.mode != Settings.Mode.INTERPOLATE && (current.moving(previous, fraction - lastPrediction)
                        || objectMotion && output.warp().objects(current));
                if (fraction <= lastPrediction + 0.01f || !worldMotion && !animate) {
                    LockSupport.park();
                    return;
                }
                if (pending.get() != null) return;
                if (age + config.slack * 100_000L >= config.maxAge * 1_000_000L) {
                    LockSupport.park();
                    return;
                }
                synthesize(current, previous, fraction, worldMotion);
                if (pending.get() != null || stopping) return;
                if (System.nanoTime() - current.submitted > config.maxAge * 1_000_000L) {
                    FrameMeter.INSTANCE.late();
                    LockSupport.park();
                    return;
                }
                output.swap(kind(config, worldMotion), current.id, current.submitted, fraction);
                lastPrediction = fraction;
                clock.presented(now, System.nanoTime(), false);
            }
        }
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
