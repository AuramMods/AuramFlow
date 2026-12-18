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
    private final AtomicReference<Snapshot> pending = new AtomicReference<>();
    private final Thread thread = new Thread(this, "AuramFlow presenter");
    private final Output output;
    final Screenshots screenshots = new Screenshots();
    private final Cadence clock = new Cadence();
    private final LoadControl load = new LoadControl();
    private LoadControl.Tier tier = LoadControl.Tier.FULL;
    private boolean stationary;
    private boolean sceneChanged;
    private boolean scanning;
    private Snapshot previous, current, held;
    private Snapshot checking;
    private long deferred, discarded, waitNanos;
    private long pairGpu, drawGpu, blitGpu;
    volatile View.Look look;
    private final Trajectory trajectory = new Trajectory();
    private float lastPrediction;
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
        Snapshot stale = pending.getAndSet(frame);
        if (stale != null) {
            FrameMeter.INSTANCE.drop();
            discard(stale);
        }
        LockSupport.unpark(thread);
    }

    private void retire(Snapshot snapshot) {
        if (snapshot == null) return;
        snapshot.fence = Display.fence();
        free.add(snapshot);
    }

    private void measure(long now) {
        drawGpu = output.timer.sample();
        pairGpu = output.reconstruction.sample();
        blitGpu = output.blit.sample();
        long elapsed = drawGpu + blitGpu + pairGpu;
        if (elapsed > 0) load.observe(now, clock.period(), elapsed, false);
        var next = current.settings.debug == Settings.Debug.NORMAL ? load.tier(now) : LoadControl.Tier.FULL;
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

    @Override public void run() {
        try {
            output.attach();
            while (!stopping) step();
        } catch (Throwable failure) {
            failed = true;
            AuramFlow.LOG.error("AuramFlow: presenter failed, returning to real frames", failure);
        } finally {
            screenshots.stop();
            try {
                if (glfwGetCurrentContext() == output.window) {
                    output.release();
                    retire(previous);
                    retire(current);
                    retire(held);
                    discard(checking);
                }
            } finally {
                GL.setCapabilities(null);
                glfwMakeContextCurrent(0);
            }
        }
    }

    private void collect() {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (checking == null) checking = pending.getAndSet(null);
            if (checking == null || !checking.completed()) return;
            if (held != null) {
                FrameMeter.INSTANCE.drop();
                discard(held);
            }
            held = checking;
            checking = null;
            clock.configure(held.fps);
            clock.pair(held.compatible(current) ? held.view.time() - current.view.time() : 0);
        }
    }

    private void rest(long nanos) {
        long start = System.nanoTime();
        if (checking != null) nanos = Math.min(nanos, 350_000L);
        if (nanos == Long.MAX_VALUE) LockSupport.park();
        else if (nanos > 0) LockSupport.parkNanos(nanos);
        waitNanos += System.nanoTime() - start;
    }

    private void step() {
        collect();
        if (current == null && held == null) {
            rest(Long.MAX_VALUE);
            return;
        }
        long now = System.nanoTime();
        long age = current == null ? 0 : now - current.submitted;
        switch (clock.choose(now, held != null, age)) {
            case IDLE -> rest(Long.MAX_VALUE);
            case WAIT -> rest(clock.wake() - now);
            case REAL, FILL -> present(now);
        }
    }

    private void advance() {
        retire(previous);
        previous = current;
        current = held;
        held = null;
        boolean continuous = current.compatible(previous);
        trajectory.pair(current.view, continuous ? previous.view : null, current.submitted, clock.period(), current.settings.mode);
        stationary = continuous && (!current.moving(previous, 1) || current.view.idleSway(previous.view, current.height));
        sceneChanged = false;
        scanning = stationary && current.follows(previous) && current.settings.debug == Settings.Debug.NORMAL;
    }

    private void present(long now) {
        boolean fresh = held != null;
        long target = clock.target(now, fresh);
        if (checking != null) deferred++;
        if (fresh) advance();
        measure(now);
        var settings = current.settings;
        Snapshot before = current.compatible(previous) ? previous : current;
        boolean nativeFrame = fresh && (before == current || current.view.time() - before.view.time() <= clock.period());
        boolean normal = settings.debug == Settings.Debug.NORMAL;
        if (fresh && before != current && (!nativeFrame || !normal)) {
            output.reconstruction.begin();
            try {
                if (scanning) output.warp().scan(current, before);
                else output.warp().prepare(current, before);
            } finally { output.reconstruction.end(); }
        } else if (fresh) scanning = false;
        View.Look input = look;
        long sampled = System.nanoTime();
        View.Turn preview = input == null || !normal ? null : input.preview(current.view, before.view, Math.max(sampled, target), 100);
        var motion = trajectory.evaluate(current.view, before.view, target, stationary && preview == null ? 0 : 100, preview, nativeFrame);
        float phase = motion.phase();
        View.Turn turn = motion.applied();
        if (scanning && output.warp().scanReady()) {
            sceneChanged = output.warp().sceneChanged();
            scanning = false;
        }
        boolean offset = Math.abs(turn.yaw()) + Math.abs(turn.pitch()) > .0001f;
        boolean translated = current.follows(before) && current.surface != 0
                && current.view.distance(before.view) > .00015;
        boolean scene = stationary && phase != 0 && (sceneChanged || scanning || phase < 0 && settings.portals);
        boolean warp = offset || translated && phase != 0 || scene;
        boolean changed = offset && motion.rotated() || (translated || scene && sceneChanged) && (fresh || phase != lastPrediction);
        if (fresh && !warp && normal) {
            output.blit.begin();
            try { output.real(current.composite, current.width, current.height, current.width, current.height); }
            finally { output.blit.end(); }
        } else synthesize(current, before, phase, warp, turn);
        FrameMeter.Kind kind = normal && warp && changed ? FrameMeter.Kind.GENERATED
                : fresh && !warp ? FrameMeter.Kind.REAL : FrameMeter.Kind.REPEAT;
        output.renderStart = current.renderStart;
        long finished = System.nanoTime();
        if (!clock.pacedSwap() && target > finished) {
            glFlush();
            long remaining;
            while (!stopping && (remaining = target - System.nanoTime()) > 0) LockSupport.parkNanos(remaining);
        }
        long swap = System.nanoTime();
        if (stopping || swap - current.submitted >= Cadence.STALL) {
            discarded++;
            FrameMeter.INSTANCE.late();
            return;
        }
        if (FrameMeter.INSTANCE.recording()) {
            var view = current.view;
            FrameMeter.INSTANCE.motion(new FrameMeter.Motion(view.time(), motion.time(), view.yaw(), view.pitch(),
                    motion.requested().yaw(), motion.requested().pitch(), turn.yaw(), turn.pitch(),
                    view.projection().m00(), view.projection().m11(), sampled, preview == null ? 0 : input.time()));
            FrameMeter.INSTANCE.timing(new FrameMeter.Timing(target, now, finished, swap, current.ready,
                    current.captureCpu, current.copyCost, pairGpu, drawGpu, blitGpu, waitNanos + swap - finished,
                    deferred, discarded, clock.misses(), clock.lead(), load.reason(now)));
        }
        output.swap(kind, current.id, current.submitted, phase, screenshots.take(), current.width, current.height);
        lastPrediction = phase;
        long returned = System.nanoTime();
        waitNanos = 0;
        long cost = finished - now + (fresh && !warp && normal ? output.blit.last() : output.timer.last()) + (fresh ? pairGpu : 0);
        clock.completed(target, now, swap, returned, cost, output.interval != 0);
        if (returned - target > clock.period() / 2) {
            FrameMeter.INSTANCE.late();
            load.observe(returned, clock.period(), 0, true);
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
        discard(pending.getAndSet(null));
        free.forEach(Snapshot::close);
        free.clear();
    }
}
