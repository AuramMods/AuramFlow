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
    private Trajectory trajectory;
    private float lastPhase;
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

    @Override public void run() {
        try {
            output.attach();
            CommandThread.realtime(4000, 2000);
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
        if (previous == null || previous.settings.maxLatencyMs != current.settings.maxLatencyMs)
            trajectory = new Trajectory(current.settings.maxLatencyMs);
        boolean continuous = current.compatible(previous);
        stationary = continuous && (!current.moving(previous, 1) || current.view.idleSway(previous.view, current.height));
        sceneChanged = false;
        scanning = stationary && current.follows(previous) && current.settings.debug == Settings.Debug.NORMAL;
    }

    private void present(long now) {
        long target = clock.target(now, held != null);
        boolean fresh = held != null && (current == null || trajectory.takeNext(current, held, target, clock.period()));
        if (checking != null) deferred++;
        if (fresh) advance();
        measure(now);
        var settings = current.settings;
        Snapshot before = current.compatible(previous) && settings == previous.settings ? previous : current;
        long sampled = System.nanoTime();
        var motion = trajectory.evaluate(current.view, before.view, target, current.submitted, clock.period(), stationary);
        float phase = motion.phase();
        boolean normal = settings.debug == Settings.Debug.NORMAL;
        boolean post = normal && output.finish.active(current.post);
        boolean nativeOnly = normal && current.post != null && !post;
        if (nativeOnly) phase = 0;
        if (fresh && !nativeOnly && before != current && (phase != 0 || !normal)) {
            output.reconstruction.begin();
            try {
                if (scanning) output.warp().scan(current, before);
                else output.warp().prepare(current, before);
            } finally { output.reconstruction.end(); }
        } else if (fresh) scanning = false;
        View.Turn turn = motion.turn();
        if (scanning && output.warp().scanReady()) {
            sceneChanged = output.warp().sceneChanged();
            scanning = false;
        }
        boolean offset = Math.abs(turn.yaw()) + Math.abs(turn.pitch()) > .0001f;
        boolean translated = current.follows(before) && current.surface != 0
                && current.view.distance(before.view) > .00015;
        boolean scene = stationary && phase != 0 && (sceneChanged || scanning || phase < 0 && settings.portals);
        boolean warp = !nativeOnly && (offset || translated && phase != 0 || scene);
        boolean changed = !nativeOnly && (motion.rotated() || (translated || sceneChanged) && (fresh || phase != lastPhase));
        boolean blit = normal && !warp && (phase == 0 || !current.animating(before));
        var timer = blit ? output.blit : output.timer;
        timer.begin();
        try {
            if (post) {
                if (warp) output.warp().draw(current, before, phase, true, turn, output.finish.target(current.width, current.height));
                output.finish.draw(current, before, phase, turn, warp, motion.time());
            } else if (blit) output.real(current.composite, current.width, current.height, current.width, current.height);
            else output.warp().draw(current, before, phase, warp, turn);
        } finally { timer.end(); }
        FrameMeter.Kind kind = fresh && !warp ? FrameMeter.Kind.REAL
                : normal && changed ? FrameMeter.Kind.GENERATED : FrameMeter.Kind.REPEAT;
        output.renderStart = current.renderStart;
        long finished = System.nanoTime();
        long submitAt = clock.submitAt(target);
        if (submitAt > finished) {
            glFlush();
            long remaining;
            while (!stopping && (remaining = submitAt - System.nanoTime()) > 0) LockSupport.parkNanos(remaining);
        }
        long swap = System.nanoTime();
        if (stopping || swap - current.submitted >= Cadence.STALL) {
            discarded++;
            FrameMeter.INSTANCE.late();
            return;
        }
        FrameMeter.INSTANCE.finish(post ? current.post.revision() : null, post ? output.finish.exposure() : 0);
        if (FrameMeter.INSTANCE.recording()) {
            var view = current.view;
            FrameMeter.INSTANCE.motion(new FrameMeter.Motion(view.time(), motion.time(), view.yaw(), view.pitch(),
                    turn.yaw(), turn.pitch(), turn.yaw(), turn.pitch(),
                    view.projection().m00(), view.projection().m11(), sampled, 0));
            FrameMeter.INSTANCE.timing(new FrameMeter.Timing(target, now, finished, swap, current.ready,
                    current.captureCpu, current.copyCost, pairGpu, drawGpu, blitGpu, waitNanos + swap - finished,
                    deferred, discarded, clock.misses(), clock.lead(), load.reason(now)));
        }
        output.swap(kind, current.id, current.submitted, phase, screenshots.take(), current.width, current.height);
        lastPhase = phase;
        long returned = System.nanoTime();
        waitNanos = 0;
        long cost = finished - now + (blit ? output.blit.last() : output.timer.last()) + (fresh ? pairGpu : 0);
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
