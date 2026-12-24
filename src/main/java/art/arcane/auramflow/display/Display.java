package art.arcane.auramflow.display;

import art.arcane.auramflow.AuramFlow;
import art.arcane.auramflow.FrameMeter;
import art.arcane.auramflow.Settings;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Item;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL32C.*;

public final class Display {
    private static Display active;
    private final long producer;
    private final Output output;
    private RenderTarget source;
    private int width, height;
    private Presenter presenter;
    private Snapshot writing;
    private final Snapshot direct = new Snapshot();
    private boolean generate, processed;
    private Debris debris = new Debris();
    private GpuTimer captureTimer, compositeTimer, backdropTimer;
    private View view;
    private long sequence, refreshAt;
    private int refresh, target;
    private int surface, pipeline;
    private PostSource post;
    private Matrix4f shadowView;
    private boolean failed;
    private boolean wasEnabled;
    private String reason;
    private static long renderStart;
    private static boolean skipped;
    private static boolean prioritized;

    private Display(long producer, Output output) {
        this.producer = producer;
        this.output = output;
    }

    public static long open(long window) {
        if (Boolean.getBoolean("auramflow.disable")) return window;
        long producer = 0;
        GLFWErrorCallback previous = glfwSetErrorCallback(null);
        try {
            glfwMakeContextCurrent(0);
            CommandThread.install();
            for (int hint : new int[]{GLFW_CLIENT_API, GLFW_CONTEXT_CREATION_API, GLFW_CONTEXT_VERSION_MAJOR,
                    GLFW_CONTEXT_VERSION_MINOR, GLFW_OPENGL_PROFILE, GLFW_OPENGL_FORWARD_COMPAT, GLFW_OPENGL_DEBUG_CONTEXT})
                glfwWindowHint(hint, glfwGetWindowAttrib(window, hint));
            producer = sharedWindow(window);
            if (producer == 0) {
                AuramFlow.LOG.warn("AuramFlow: {}. Retrying with a 3.2 core context", glfwFailure());
                glfwDefaultWindowHints();
                glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
                glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 2);
                glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
                glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
                producer = sharedWindow(window);
                if (producer == 0) throw new IllegalStateException(glfwFailure());
            }
            glfwMakeContextCurrent(window);
            GLCapabilities displayCaps = GL.createCapabilities();
            int texture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
            glBindTexture(GL_TEXTURE_2D, 0);
            long ready = fence();
            try {
                glfwMakeContextCurrent(producer);
                GL.createCapabilities();
                if (!glIsSync(ready) || !glIsTexture(texture)) throw new IllegalStateException("Textures or fences not shared");
                glWaitSync(ready, 0, GL_TIMEOUT_IGNORED);
            } finally {
                glfwMakeContextCurrent(window);
                GL.setCapabilities(displayCaps);
                glDeleteSync(ready);
                glDeleteTextures(texture);
            }
            var output = new Output(window, displayCaps);
            glfwMakeContextCurrent(0);
            GL.setCapabilities(null);
            active = new Display(producer, output);
            AuramFlow.LOG.info("AuramFlow: shared renderer ready");
            return producer;
        } catch (RuntimeException | LinkageError failure) {
            glfwMakeContextCurrent(window);
            if (producer != 0) glfwDestroyWindow(producer);
            AuramFlow.LOG.error("AuramFlow: using native context", failure);
            return window;
        } finally {
            glfwWindowHint(GLFW_VISIBLE, GLFW_TRUE);
            glfwWindowHint(GLFW_FOCUSED, GLFW_TRUE);
            glfwSetErrorCallback(previous);
        }
    }

    private static long sharedWindow(long window) {
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_FOCUSED, GLFW_FALSE);
        return glfwCreateWindow(16, 16, "AuramFlow render context", 0, window);
    }

    private static String glfwFailure() {
        try (var stack = MemoryStack.stackPush()) {
            var description = stack.callocPointer(1);
            int error = glfwGetError(description);
            return "GLFW sharing failed: " + error + " " + MemoryUtil.memUTF8Safe(description.get(0));
        }
    }

    static long fence() {
        long fence = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        if (fence == 0) throw new IllegalStateException("Could not create handoff fence");
        glFlush();
        return fence;
    }

    static void awaitGpu(long fence) {
        glWaitSync(fence, 0, GL_TIMEOUT_IGNORED);
        glDeleteSync(fence);
    }

    public static Runnable loadingTick(Runnable tick) {
        Display display = active;
        return display == null ? tick : () -> display.onWindow(tick, false);
    }

    public static void splash(Runnable action) {
        Display display = active;
        if (display == null) {
            action.run();
            return;
        }
        display.stop();
        display.onWindow(() -> {
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
            try {
                action.run();
            } finally {
                display.output.reset();
            }
        }, true);
    }

    private void onWindow(Runnable action, boolean sharedTexture) {
        boolean resume = CommandThread.end();
        GLCapabilities game = GL.getCapabilities();
        long ready = sharedTexture ? fence() : 0;
        long done = 0;
        try {
            output.attach();
            if (ready != 0) {
                awaitGpu(ready);
                ready = 0;
            }
            try { action.run(); }
            finally { if (sharedTexture) done = fence(); }
        } finally {
            glfwMakeContextCurrent(producer);
            GL.setCapabilities(game);
            if (ready != 0) glDeleteSync(ready);
            if (done != 0) awaitGpu(done);
            if (resume) CommandThread.begin();
        }
    }

    public static int interval(int interval) {
        if (active == null) return interval;
        active.output.interval = interval;
        return 0;
    }

    public static void begin() {
        Coverage.end();
        renderStart = System.nanoTime();
        skipped = false;
        if (active == null) return;
        active.reason = "No world";
        active.view = null;
        active.debris.clear();
        active.surface = active.pipeline = 0;
        active.post = null;
        active.processed = false;
        active.generate = false;
        active.shadowView = null;
        if (active.writing != null) {
            active.presenter.discard(active.writing);
            active.writing = null;
        }
    }

    public static boolean hasCommandThread() { return CommandThread.available(); }

    public static boolean available() { return active != null; }

    public static void post(PostSource post) {
        if (active != null && active.view != null) active.post = post;
    }

    public static NativeImage screenshot(RenderTarget target) {
        if (active == null || active.presenter == null || active.presenter.failed
                || target != Minecraft.getInstance().getMainRenderTarget()) return null;
        return active.presenter.screenshots.grab(target.viewWidth, target.viewHeight);
    }

    public static void map(GuiGraphics graphics, int left, int top, int size, float angle) {
        if (active == null || active.writing == null) return;
        Snapshot frame = active.writing;
        float scale = (float)Minecraft.getInstance().getWindow().getGuiScale();
        graphics.flush();
        active.layer(new Layer.Pose(Layer.Type.MAP, (left + size * .5f) * scale, frame.height - (top + size * .5f) * scale,
                size * .5f * scale, 1, angle, 0));
    }

    public static void transition(GuiGraphics graphics, boolean book, float left, float top, float scale, float opacity) {
        if (active == null || active.writing == null) return;
        float units = (float)Minecraft.getInstance().getWindow().getGuiScale();
        graphics.flush();
        active.layer(new Layer.Pose(book ? Layer.Type.BOOK : Layer.Type.MENU, left * units, top * units,
                scale, opacity, 0, book ? 30 * units : 0));
    }

    private void layer(Layer.Pose pose) {
        writing.layer = pose.type() == Layer.Type.MAP ? writing.map : writing.transition;
        try { writing.layer.begin(pose, writing.width, writing.height); }
        catch (RuntimeException failure) {
            writing.layer.close();
            failed = true;
            AuramFlow.LOG.error("AuramFlow: layer capture failed, stopping synthesis", failure);
        }
    }

    public static void book(RenderTarget target) {
        if (active == null || active.writing == null || target == null) return;
        Layer layer = active.writing.transition;
        if (layer.width == target.viewWidth && layer.height == target.viewHeight)
            layer.finish(Layer.Type.BOOK, target.frameBufferId);
    }

    public static void endLayer(GuiGraphics graphics, boolean map) {
        if (active == null || active.writing == null) return;
        var layer = active.writing.layer;
        if (!layer.pending()) return;
        graphics.flush();
        layer.finish(map ? Layer.Type.MAP : Layer.Type.MENU, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
    }

    public static void surface(int texture, int width, int height, int pipeline, Matrix4f shadowView) {
        if (active == null || active.view == null) return;
        var main = Minecraft.getInstance().getMainRenderTarget();
        if (width == main.viewWidth && height == main.viewHeight) {
            active.surface = texture;
            active.pipeline = pipeline;
            active.shadowView = shadowView;
        }
    }

    public static void camera(Matrix4f projection) {
        if (active != null) active.sample(Minecraft.getInstance(), projection);
    }

    private void sample(Minecraft game, Matrix4f projection) {
        Settings settings = Settings.current();
        if (settings.enabled != wasEnabled) failed = false;
        wasEnabled = settings.enabled;
        if (failed) { reason = "Render error"; return; }
        if (game.level == null || game.getOverlay() != null) { reason = "Loading"; return; }
        if (glfwGetWindowAttrib(output.window, GLFW_ICONIFIED) != 0) {
            reason = "Background";
            return;
        }
        long now = System.nanoTime();
        if (now >= refreshAt) {
            var monitor = game.getWindow().findBestMonitor();
            var mode = monitor == null ? null : glfwGetVideoMode(monitor.getMonitor());
            refresh = mode == null ? game.getWindow().getRefreshRate() : mode.refreshRate();
            refreshAt = now + 500_000_000L;
        }
        generate = settings.enabled && game.isWindowActive();
        target = generate ? settings.effectiveTarget(refresh, output.interval != 0) : 0;
        reason = generate ? "Resize" : settings.enabled ? "Background" : "Disabled";
        if (!generate) stop();
        var camera = game.gameRenderer.getMainCamera();
        var position = camera.getPosition();
        var subject = game.getCameraEntity();
        view = new View(now, System.identityHashCode(game.level), camera.getYRot(), camera.getXRot(),
                subject == null ? camera.getYRot() : subject.getYRot(), subject == null ? camera.getXRot() : subject.getXRot(),
                position.x, position.y, position.z, new Matrix4f(projection));
    }

    public static void debris(Object token, double east, double up, double south, double radius, Vector3d rotation) {
        if (RenderSystem.isOnRenderThread() && active != null && active.generate && active.view != null && active.writing == null)
            active.debris.capture(token, east, up, south, radius, rotation);
    }

    public static void world(float partial) {
        if (active != null && active.view != null) active.capture(Minecraft.getInstance().getMainRenderTarget(), partial);
    }

    public static void clean(PostSource post, int texture, int columns, int rows, CameraEffects effects, float time) {
        if (active == null || active.view == null || active.surface == 0 || active.failed) return;
        var main = Minecraft.getInstance().getMainRenderTarget();
        if (columns != main.viewWidth || rows != main.viewHeight) return;
        active.post = post;
        active.prepare(main, texture, effects, time);
    }

    private void prepare(RenderTarget targetBuffer, int scene, CameraEffects effects, float time) {
        if (failed || !generate && post == null) return;
        if (presenter != null && presenter.failed) {
            failed = true;
            return;
        }
        if (presenter != null && !output.finish.selected(post)) stop();
        if (generate && presenter == null) {
            direct.close();
            try {
                onWindow(() -> output.prepare(post), false);
            } catch (RuntimeException failure) {
                failCapture(failure);
                return;
            }
            presenter = new Presenter(output);
            AuramFlow.LOG.debug("AuramFlow: presenting at up to {} fps, monitor {} Hz, {}x{}", target, refresh, targetBuffer.viewWidth, targetBuffer.viewHeight);
        }
        if (generate && writing == null) writing = presenter.acquire();
        Snapshot frame = generate ? writing : direct;
        if (frame == null) {
            FrameMeter.INSTANCE.drop();
            return;
        }
        try {
            if (FrameMeter.INSTANCE.recording() && captureTimer == null) {
                captureTimer = new GpuTimer();
                compositeTimer = new GpuTimer();
                backdropTimer = new GpuTimer();
            }
            long start = System.nanoTime();
            if (captureTimer != null && FrameMeter.INSTANCE.recording()) {
                captureTimer.sample();
                captureTimer.beginShared();
            }
            try {
                frame.begin(targetBuffer, view, Settings.current(), target, surface, pipeline, sequence + 1,
                        post, scene, Minecraft.getInstance().isPaused());
                if (effects != null) effects.capture(frame, time);
            }
            finally { if (captureTimer != null) captureTimer.end(); }
            frame.captureCpu = System.nanoTime() - start;
        } catch (RuntimeException failure) {
            failCapture(failure);
        }
    }

    private void capture(RenderTarget targetBuffer, float partial) {
        if (post == null || !post.clean()) prepare(targetBuffer, 0, null, 0);
        if (failed) return;
        try {
            if (!generate) {
                if (post != null && direct.id == sequence + 1)
                    onWindow(() -> processed = output.finish.direct(direct, targetBuffer.getColorTextureId()), true);
                return;
            }
            if (writing == null) return;
            long start = System.nanoTime();
            if (writing.backdrop != 0) {
                if (backdropTimer != null && FrameMeter.INSTANCE.recording()) {
                    backdropTimer.sample();
                    backdropTimer.beginShared();
                }
                try { writing.backdrop(targetBuffer); }
                finally { if (backdropTimer != null) backdropTimer.end(); }
            }
            if (post != null) Coverage.begin(targetBuffer.frameBufferId);
            var game = Minecraft.getInstance();
            var player = game.player;
            Debris spare = writing.debris;
            writing.debris = debris;
            debris = spare;
            writing.tracks.reset(view);
            writing.shadow = null;
            if (surface != 0 && writing.settings.objects && game.level != null) {
                var subject = game.options.getCameraType().isFirstPerson() ? game.getCameraEntity() : null;
                writing.tracks.capture(view, game.level.entitiesForRendering(), subject, partial);
                if (player != null && subject == player && !player.isSpectator() && !player.isInvisible()) {
                    var feet = player.getPosition(partial);
                    writing.shadow = PlayerShadow.capture(shadowView, feet.x, feet.y, feet.z, player.getBbHeight());
                }
            }
            writing.captureCpu += System.nanoTime() - start;
            writing.hands = surface != 0 && writing.settings.hands && player != null && game.getCameraEntity() == player
                    && game.options.getCameraType().isFirstPerson() && !game.options.hideGui
                    ? new Snapshot.Hands(Item.getId(player.getMainHandItem().getItem()), Item.getId(player.getOffhandItem().getItem())) : null;
            writing.renderStart = renderStart;
        } catch (RuntimeException failure) {
            failCapture(failure);
        }
    }

    private void failCapture(RuntimeException failure) {
        Coverage.end();
        if (presenter != null) presenter.discard(writing);
        writing = null;
        failed = true;
        AuramFlow.LOG.error("AuramFlow: snapshot failed, returning to real frames", failure);
    }

    public static void blit(RenderTarget target, int width, int height) {
        Coverage.end();
        if (active == null) return;
        active.source = target;
        active.width = width;
        active.height = height;
    }

    public static void skipRender() {
        skipped = true;
    }

    public static void swap(long window) {
        boolean repeat = skipped;
        skipped = false;
        if (active == null || window != active.output.window) {
            if (!repeat) FrameMeter.INSTANCE.produce();
            Output.present(window, repeat ? FrameMeter.Kind.REPEAT : FrameMeter.Kind.REAL,
                    FrameMeter.INSTANCE.produced(), System.nanoTime(), renderStart, 0);
        } else if (repeat) {
            active.source = null;
            active.stop();
            FrameMeter.INSTANCE.state("Render skipped", 0, active.refresh);
        } else if (active.source != null) {
            active.submit(active.source);
            active.source = null;
        }
    }

    private void submit(RenderTarget target) {
        sequence++;
        FrameMeter.INSTANCE.produce();
        if (writing != null && !failed && !presenter.failed && writing.width == width && writing.height == height
                && target.viewWidth == width && target.viewHeight == height) {
            try {
                long start = System.nanoTime();
                writing.copyCost = 0;
                if (compositeTimer != null && FrameMeter.INSTANCE.recording()) {
                    compositeTimer.sample();
                    writing.copyCost = captureTimer.last() + compositeTimer.last() + (writing.backdrop == 0 ? 0 : backdropTimer.last());
                    compositeTimer.beginShared();
                }
                try { writing.finish(target, sequence); }
                finally { if (compositeTimer != null) compositeTimer.end(); }
                writing.captureCpu += System.nanoTime() - start;
                FrameMeter.INSTANCE.state(surface != 0 ? "Interpolate" : "Rotation", writing.fps, refresh);
                presenter.submit(writing);
                writing = null;
                prioritize(true);
                if (Settings.current().commandThread) CommandThread.frame();
                else CommandThread.end();
                return;
            } catch (RuntimeException failure) {
                failed = true;
                AuramFlow.LOG.error("AuramFlow: could not publish snapshot", failure);
            }
        }
        if (presenter != null && writing == null && view != null && !presenter.failed && !failed) return;
        stop();
        FrameMeter.INSTANCE.state(failed ? "Render error" : reason, 0, refresh);
        output.renderStart = renderStart;
        onWindow(() -> {
            try {
                output.real(target.getColorTextureId(), target.viewWidth, target.viewHeight, width, height);
                if (processed) FrameMeter.INSTANCE.finish(post.revision(), output.finish.exposure());
                output.swap(FrameMeter.Kind.REAL, sequence, System.nanoTime(), 0);
            } catch (RuntimeException failure) {
                AuramFlow.LOG.error("AuramFlow: retrying display after failed blit", failure);
                output.release();
                output.real(target.getColorTextureId(), target.viewWidth, target.viewHeight, width, height);
                output.swap(FrameMeter.Kind.REAL, sequence, System.nanoTime(), 0);
            }
        }, true);
    }

    /** The render thread needs its core only while it feeds the presenter. Loading must not hold one. */
    private static void prioritize(boolean on) {
        if (prioritized == on) return;
        prioritized = on;
        CommandThread.realtime(on ? 16600 : 0, 12000);
    }

    private void stop() {
        prioritize(false);
        CommandThread.end();
        if (presenter == null) return;
        presenter.discard(writing);
        writing = null;
        presenter.close();
        FrameMeter.INSTANCE.load("OFF", 0);
        failed |= presenter.failed;
        presenter = null;
    }

    public static void close() {
        if (active == null) return;
        active.stop();
        Coverage.end();
        active.direct.close();
        if (active.captureTimer != null) active.captureTimer.close();
        if (active.compositeTimer != null) active.compositeTimer.close();
        if (active.backdropTimer != null) active.backdropTimer.close();
        active.output.attach();
        active.output.close();
        glfwDestroyWindow(active.producer);
        active = null;
    }
}
