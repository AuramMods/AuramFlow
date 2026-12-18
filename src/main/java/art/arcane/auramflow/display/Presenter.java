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
        clock.pair(held.compatible(current) ? held.view.time() - current.view.time() : 0);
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
            case REAL, FILL -> present(now);
        }
    }

    private void advance() {
        previous = current;
        current = held;
        held = null;
        boolean continuous = current.compatible(previous);
        trajectory.pair(current.view, continuous ? previous.view : null, current.submitted, clock.period(), current.settings.mode);
        stationary = continuous && (!current.moving(previous, 1) || current.view.idleSway(previous.view, current.height));
        sceneChanged = false;
        scanning = stationary && current.follows(previous) && current.settings.debug == Settings.Debug.NORMAL;
        if (scanning) output.warp().scan(current, previous);
    }

    private void present(long now) {
        boolean fresh = held != null;
        if (fresh) advance();
        var settings = current.settings;
        Snapshot before = current.compatible(previous) ? previous : current;
        boolean nativeFrame = fresh && (before == current || current.view.time() - before.view.time() <= clock.period());
        boolean normal = settings.debug == Settings.Debug.NORMAL;
        View.Look input = look;
        View.Turn preview = input == null || !normal ? null
                : input.preview(current.view, 1, current.height, settings.maxMotion, settings.camera);
        var motion = trajectory.evaluate(current.view, before.view, now, settings.camera, preview, nativeFrame);
        float phase = motion.phase();
        View.Turn turn = motion.applied();
        if (scanning && output.warp().scanReady()) {
            sceneChanged = output.warp().sceneChanged();
            scanning = false;
        }
        boolean offset = Math.abs(turn.yaw()) + Math.abs(turn.pitch()) > .0001f;
        boolean translated = current.follows(before) && settings.depth && current.surface != 0 && settings.camera != 0
                && current.view.distance(before.view) > .00015;
        boolean scene = stationary && phase < 0 && (sceneChanged || scanning);
        boolean warp = offset || translated && phase != 0 || scene;
        boolean changed = motion.rotated() || (translated || scene && sceneChanged) && (fresh || phase != lastPrediction);
        if (fresh && !warp && normal) output.real(current.composite, current.width, current.height, current.width, current.height);
        else synthesize(current, before, phase, warp, turn);
        FrameMeter.Kind kind = normal && warp && changed ? FrameMeter.Kind.GENERATED
                : fresh && !warp ? FrameMeter.Kind.REAL : FrameMeter.Kind.REPEAT;
        output.renderStart = current.renderStart;
        if (FrameMeter.INSTANCE.recording()) {
            var view = current.view;
            FrameMeter.INSTANCE.motion(new FrameMeter.Motion(view.time(), motion.time(), view.yaw(), view.pitch(),
                    motion.requested().yaw(), motion.requested().pitch(), turn.yaw(), turn.pitch(),
                    view.projection().m00(), view.projection().m11()));
        }
        output.swap(kind, current.id, current.submitted, phase);
        lastPrediction = phase;
        long returned = System.nanoTime();
        clock.presented(now, returned);
        if (returned - now > 2 * clock.period()) load.observe(returned, clock.period(), 0, true);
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
