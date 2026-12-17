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
    private Snapshot previous, current, held;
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
        boolean motion = current != null && config.mode != Settings.Mode.INTERPOLATE && current.moving(previous, 1);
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
                    clock.pair(held.follows(current) ? held.submitted - current.submitted : 0);
                    lastPrediction = -1;
                }
                if (config.mode == Settings.Mode.INTERPOLATE && held.follows(current) && clock.streak() < config.fills
                        && pending.get() == null && held.fps == current.fps) {
                    long delay = config.delay * 1_000_000L;
                    long maxAge = config.maxAge * 1_000_000L;
                    float fraction = clock.interpolate(now, current.submitted, held.submitted, delay, maxAge);
                    if (fraction < 0 && fraction > lastPrediction && held.moving(current, fraction - lastPrediction)) {
                        output.warp().draw(held, current, fraction);
                        if (!stopping && pending.get() == null && System.nanoTime() - held.submitted < Math.min(delay, maxAge)) {
                            output.swap(FrameMeter.Kind.GENERATED, held.id, held.submitted, fraction);
                            lastPrediction = fraction;
                            clock.presented(now, System.nanoTime(), false);
                        }
                        return;
                    }
                }
                previous = current;
                current = held;
                held = null;
                lastPrediction = 0;
                lastReal = now;
                if (current.settings.debug != Settings.Debug.NORMAL) output.warp().draw(current, current.follows(previous) ? previous : current, 0);
                else output.real(current.composite, current.width, current.height, current.width, current.height);
                output.swap(FrameMeter.Kind.REAL, current.id, current.submitted, 0);
                clock.presented(now, System.nanoTime(), true);
            }
            case FILL -> {
                float fraction = Math.min(1.15f, (float)Math.min(now - lastReal, config.horizon * 1_000_000L) / (current.view.time() - previous.view.time()));
                if (fraction <= lastPrediction + 0.01f || !current.moving(previous, fraction - lastPrediction)) {
                    LockSupport.park();
                    return;
                }
                if (pending.get() != null) return;
                output.warp().draw(current, previous, fraction);
                if (pending.get() != null || stopping) return;
                if (System.nanoTime() - current.submitted > config.maxAge * 1_000_000L) {
                    LockSupport.park();
                    return;
                }
                output.swap(FrameMeter.Kind.GENERATED, current.id, current.submitted, fraction);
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
