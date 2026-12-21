package art.arcane.auramflow.display;

import art.arcane.auramflow.Settings;
import org.joml.Intersectionf;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Locale;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL32C.*;

public final class Reference {
    private static final long START = 1_000_000_000L;
    private final int width, height;
    private final ByteBuffer image, overlay, pixels, latest;
    private final FloatBuffer motion;
    private final Matrix4f projection;
    private final Settings settings = new Settings();
    private final String variant;
    private final Path directory;
    private final boolean timing;
    private final PostSource post;
    private long serial;

    private Reference(String[] arguments) throws IOException {
        directory = Files.createDirectories(Path.of(arguments[0]));
        variant = arguments[1];
        post = variant.equals("scaled") || variant.equals("joint")
                ? new PostSource("", false, true, variant, variant.equals("scaled") ? .6f : 1f) : null;
        timing = arguments[2].equals("timing");
        width = Integer.parseInt(arguments[3]);
        height = width * 9 / 16;
        image = BufferUtils.createByteBuffer(width * height * 4).order(java.nio.ByteOrder.BIG_ENDIAN);
        overlay = BufferUtils.createByteBuffer(image.capacity()).order(java.nio.ByteOrder.BIG_ENDIAN);
        latest = BufferUtils.createByteBuffer(image.capacity());
        pixels = BufferUtils.createByteBuffer(image.capacity());
        motion = BufferUtils.createFloatBuffer(image.capacity());
        projection = new Matrix4f().perspective((float)Math.toRadians(110), (float)width / height, .05f, 512);
        settings.objects = !variant.equals("off");
        settings.hands = !variant.equals("off");
        if (arguments.length > 4) settings.spacing = Integer.parseInt(arguments[4]);
    }

    public static void main(String[] arguments) throws IOException {
        Locale.setDefault(Locale.ROOT);
        var suite = new Reference(arguments);
        if (!glfwInit()) throw new IllegalStateException("GLFW init failed");
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_FOCUSED, GLFW_FALSE);
        glfwWindowHint(GLFW_COCOA_RETINA_FRAMEBUFFER, GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 2);
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
        long window = glfwCreateWindow(suite.width, suite.height, "Flow reference", 0, 0);
        if (window == 0) throw new IllegalStateException("No GL context");
        try {
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            System.out.println(glGetString(GL_RENDERER) + " " + glGetString(GL_VERSION));
            if (arguments[2].equals("prime")) {
                suite.checkFirstDraw();
                return;
            }
            if (arguments[2].equals("resolve")) {
                suite.checkResolve();
                suite.checkSceneCoverage();
                return;
            }
            if (suite.timing && suite.variant.equals("grid")) {
                suite.compareCosts();
                return;
            }
            if (!suite.timing) {
                suite.checkTurnEdges();
                suite.checkPairCoverage();
            }
            if (suite.timing || suite.settings.objects) suite.checkDebris();
            if (suite.settings.objects) suite.checkShadow();
            boolean block = suite.checkOrbit(false);
            boolean tree = suite.checkOrbit(true);
            if (!block || !tree) throw new AssertionError("Orbit visibility: block=" + block + ", tree=" + tree);
            suite.checkShoreAndMap();
            suite.run("spin", 20, 120, 48);
            suite.run("entity", 60, 360, 72);
            suite.run("weather", 60, 360, 72);
            suite.run("hand", 20, 120, 48);
            if (!arguments[2].equals("quick")) {
                for (int rate : new int[]{120, 240, 360}) suite.run("mixed", 0, rate, rate / 2);
                suite.run("reverse", 55, 360, 120);
                suite.run("interrupted", 60, 360, 108);
                suite.run("portal", 20, 120, 42);
                suite.run("rain", 60, 360, 72);
                suite.run("snow", 20, 120, 48);
                suite.run("rush", 60, 360, 72);
            }
        } finally {
            glfwDestroyWindow(window);
            glfwTerminate();
        }
    }

    private void checkFirstDraw() {
        String fragment = """
                #define FLOW_GRADE
                vec3 auramGrade(sampler2D source, vec2 point, bool aether) { return texture(source, point).rgb; }
                vec3 auramPresentV1(vec2 point) { return texture(mergedWorld, point).rgb; }
                """;
        glViewport(1, 2, width - 3, height - 4);
        glScissor(3, 4, 5, 6);
        glClearBufferfv(GL_COLOR, 0, new float[]{.2f, .4f, .6f, 1});
        glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, latest);
        try (var warp = new Warp(); var finish = new Finish()) {
            for (int revision = 0; revision < 2; revision++) {
                var source = new PostSource(fragment, false, true, "test", .85f);
                if (!finish.select(source) || !finish.needsPrime()) throw new AssertionError("Missing cold program");
                try (var scratch = new FirstDraw()) {
                    scratch.bind();
                    if (revision == 0) warp.prime(scratch);
                    finish.prime(scratch);
                }
                if (!finish.select(source) || finish.needsPrime()) throw new AssertionError("Repeated first draw");
                int[] area = new int[4];
                glGetIntegerv(GL_VIEWPORT, area);
                if (!Arrays.equals(area, new int[]{1, 2, width - 3, height - 4})) throw new AssertionError("Viewport");
                glGetIntegerv(GL_SCISSOR_BOX, area);
                if (!Arrays.equals(area, new int[]{3, 4, 5, 6}) || glIsEnabled(GL_SCISSOR_TEST) || glIsEnabled(GL_DEPTH_TEST)
                        || glGetInteger(GL_CURRENT_PROGRAM) != 0 || glGetInteger(GL_VERTEX_ARRAY_BINDING) != 0
                        || glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) != 0 || glGetInteger(GL_RENDERBUFFER_BINDING) != 0
                        || glGetInteger(GL_ACTIVE_TEXTURE) != GL_TEXTURE0) throw new AssertionError("Display state");
                for (int unit = 12; unit >= 0; unit--) {
                    glActiveTexture(GL_TEXTURE0 + unit);
                    if (glGetInteger(GL_TEXTURE_BINDING_2D) != 0) throw new AssertionError("Scratch input on " + unit);
                }
                glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                if (!latest.equals(pixels)) throw new AssertionError("First draw changed the window");
            }
        }
        int error = glGetError();
        if (error != GL_NO_ERROR) throw new AssertionError("First draw GL error " + error);
    }

    private float yaw(String scene, long time) {
        double seconds = (time - START) * 1e-9;
        return switch (scene) {
            case "spin" -> (float)(1000 * seconds);
            case "rush" -> (float)(330 * seconds - 30);
            case "reverse" -> (float)(400 * (.15 - Math.abs(.15 - seconds)));
            case "mixed", "interrupted", "portal" -> (float)(95 * seconds - 15);
            default -> 0;
        };
    }

    private void paint(String scene, long time, long previous, boolean upload) {
        image.clear();
        overlay.clear();
        motion.clear();
        double seconds = (time - START) * 1e-9;
        double angle = yaw(scene, time), prior = yaw(scene, previous);
        double focal = projection.m11() * height * .5;
        boolean mixed = scene.equals("mixed") || scene.equals("rush");
        boolean rain = scene.equals("rain"), snow = scene.equals("snow");
        boolean entity = mixed || scene.equals("entity");
        boolean weather = mixed || scene.equals("weather") || rain || snow;
        boolean hands = mixed || scene.equals("hand");
        boolean portal = mixed || scene.equals("portal");
        for (int column = 0; column < width; column++) {
            double ray = Math.atan((column + .5 - width * .5) / focal);
            double bearing = Math.toDegrees(ray) + angle;
            double world = width * .5 + focal * Math.tan(Math.toRadians(bearing));
            double oldRay = Math.toRadians(bearing - prior);
            float dx = (float)((Math.tan(oldRay) - Math.tan(ray)) * focal / width);
            double scale = Math.cos(ray) / Math.cos(oldRay);
            for (int row = 0; row < height; row++) {
                int index = (row * width + column) * 4;
                double east = world * 320 / width, up = (row + .5) * 180 / height;
                double screen = (column + .5) * 320 / width;
                int tone = 42 + Math.floorMod((int)Math.floor(bearing * .42), 3) * 18;
                int rgb = tone * 0x010101;
                int kind = 1;
                float depth = 30;
                if (Math.floorMod((int)Math.floor(bearing), 40) < 12) rgb = 0x1937ef;
                if (portal && east > 38 && east < 84 && up > 44 && up < 105) {
                    kind = 9;
                    depth = 3;
                    rgb = east < 41 || east > 81 || up < 47 || up > 102 ? 0x8740ba : 0x5f268a;
                }
                double body = east - 108 - seconds * 380;
                if (entity && body >= 0 && body < 39 && up > 49 && up < 104) {
                    kind = 4;
                    depth = 6;
                    rgb = 0xe01818 + (Math.floorMod((int)body / 3 * 17 + (int)up / 4 * 11, 37) << 8);
                }
                if (entity && east > 157 && east < 164 && up < 117) {
                    kind = 1;
                    depth = 2;
                    rgb = 0x969696;
                }
                double fall = snow ? 72 : 360;
                if (weather && up < 132 && (east % 34 + 34) % 34 < 5 &&
                        ((up + fall * seconds + Math.floor(east / 34) * 13) % 42 + 42) % 42 < (snow ? 5 : 14)) {
                    kind = 7;
                    depth = 1;
                    rgb = 0x24e5de;
                }
                if (hands && up < 74 && Math.abs(screen - 242 - 29 * Math.sin(seconds * 9) + up * (.4 + .3 * Math.sin(seconds * 8))) < 10) {
                    kind = 8;
                    depth = .25f;
                    rgb = 0xf1cf20;
                }
                boolean hud = screen > 146 && screen < 174 && up > 87 && up < 92;
                image.putInt(index, (rgb << 8) | kind);
                overlay.putInt(index, hud ? 0xffffff0a : (rgb << 8) | kind);
                if (upload) {
                    motion.put(index, dx);
                    motion.put(index + 1, (float)(((row + .5) / height - .5) * (scale - 1)));
                    motion.put(index + 2, depth);
                    motion.put(index + 3, kind);
                    if (kind == 7 && (rain || snow)) {
                        motion.put(index, 0);
                        motion.put(index + 1, (float)(fall / 180));
                        motion.put(index + 3, rain ? 10 : 11);
                    }
                }
            }
        }
    }

    private Snapshot frame() {
        var frame = new Snapshot();
        frame.post = post;
        frame.width = width;
        frame.height = height;
        frame.settings = settings;
        frame.world = Snapshot.allocate(false, width, height);
        frame.composite = Snapshot.allocate(false, width, height);
        frame.surface = Snapshot.allocate(true, width, height);
        return frame;
    }

    private void source(Snapshot frame, String scene, long time, long previous) {
        paint(scene, time, previous, true);
        if (!timing) latest.put(0, overlay, 0, overlay.capacity());
        frame.id = ++serial;
        boolean mixed = scene.equals("mixed") || scene.equals("rush");
        frame.hands = scene.equals("hand") || mixed ? new Snapshot.Hands(1, 0) : null;
        float heading = yaw(scene, time);
        frame.view = new View(time, 1, heading, 0, heading, 0, 0, 0, 0, projection);
        frame.tracks.reset(frame.view);
        if (!variant.equals("optical") && (scene.equals("entity") || mixed)) {
            double focal = projection.m11() * 90;
            double east = (160 - 127.5 - (time - START) * 380e-9) * 6 / focal;
            frame.tracks.add(new Tracks.Body(42, new java.util.UUID(0,42), east, -13.5 * 6 / focal, 6,
                    (float)(39 * 6 / focal), (float)(55 * 6 / focal)));
        }
        upload(frame);
    }

    private void upload(Snapshot frame) {
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, frame.world);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, image);
        glBindTexture(GL_TEXTURE_2D, frame.composite);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, overlay);
        glBindTexture(GL_TEXTURE_2D, frame.surface);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, width, height, GL_RGBA, GL_FLOAT, motion);
    }

    private void checkTurnEdges() {
        var current = frame();
        try (var warp = new Warp()) {
            var lens = new Matrix4f().perspective((float)Math.toRadians(70), (float)width / height, .05f, 512);
            current.view = new View(START, 1, 0, 25, 0, 25, 0, 0, 0, lens);
            for (int row = 0; row < height; row++) {
                for (int column = 0; column < width; column++) {
                    int index = (row * width + column) * 4;
                    image.putInt(index, (column * 255 / width << 24) | (row * 255 / height << 16) | 255);
                }
            }
            overlay.put(0, image, 0, image.capacity());
            upload(current);
            for (boolean light : new boolean[]{true, false}) {
                warp.light(light);
                for (float yaw : new float[]{-10, 10}) {
                    warp.draw(current, current, 0, true, new View.Turn(yaw, -.3f * yaw));
                    glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                    int center = (height / 2 * width + width / 2) * 4;
                    if (Math.abs(unsigned(center) - 127) < 8) throw new AssertionError("Missing center rotation");
                    int limit = 2 + (int)Math.ceil(4.0 * 255 / height);
                    for (int index = 0; index < pixels.capacity(); index += 4) {
                        if (index % (width * 4) > 0) checkAdjacent(index, index - 4, limit);
                        if (index >= width * 4) checkAdjacent(index, index - width * 4, limit);
                    }
                }
            }
        } finally { current.close(); }
    }

    private int unsigned(int index) { return Byte.toUnsignedInt(pixels.get(index)); }

    private void checkPairCoverage() {
        var current = frame();
        var before = frame();
        try (var warp = new Warp()) {
            current.id = 4;
            before.id = 1;
            current.view = viewAt(START, 0);
            for (var frame : new Snapshot[]{before, current}) {
                for (int index = 0; index < image.capacity(); index += 4) {
                    int ramp = index / 4 % width * 255 / width;
                    image.putInt(index, (ramp << 24) | (frame == before ? 0xffff : 0xff));
                }
                overlay.put(0, image, 0, image.capacity());
                upload(frame);
            }
            for (boolean light : new boolean[]{true, false}) {
                warp.light(light);
                for (float yaw : new float[]{-78, -6, 6, 78}) {
                    before.view = viewAt(START - 50_000_000, yaw);
                    warp.draw(current, before, -.5f, true, current.view.turn(before.view, -.5f));
                    glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                    int recovered = 0, overlap = 0;
                    for (int column = 0; column < width; column++) {
                        double bearing = Math.atan((2.0 * (column + .5) / width - 1) / projection.m00());
                        double angle = bearing + Math.toRadians(yaw * .5);
                        double horizontal = Math.tan(angle) * projection.m00();
                        boolean older = Math.cos(angle) <= 0 || Math.abs(horizontal) > 1;
                        double other = Math.tan(bearing - Math.toRadians(yaw * .5)) * projection.m00();
                        int index = (height / 2 * width + column) * 4;
                        int blue = unsigned(index + 2);
                        if (older) recovered++;
                        if (blue > 0 && blue < 255) overlap++;
                        double expected = blue == 255 ? other : horizontal + (other - horizontal) * blue / 255;
                        if (older && blue != 255 || blue > 0 && Math.abs(other) > 1
                                || Math.abs(unsigned(index) - (expected + 1) * 127.5) > 2)
                            throw new AssertionError("Incorrect real view or stretched sample at " + column + " for turn " + yaw);
                        if (column > 0 && Math.abs(blue - unsigned(index - 2)) > Math.ceil(8000.0 / width))
                            throw new AssertionError("Hard view boundary at " + column + " for turn " + yaw
                                    + ": " + unsigned(index - 2) + " to " + blue);
                    }
                    if (recovered == 0 || overlap == 0) throw new AssertionError("Missing view overlap or edge coverage");
                }
            }
        } finally {
            before.close();
            current.close();
        }
    }

    private View viewAt(long time, float yaw) {
        return new View(time, 1, yaw, 0, yaw, 0, 0, 0, 0, projection);
    }

    private View orbit(boolean tree, float step, long time) {
        float yaw = 22 + step * 14, pitch = tree ? -28 - step * 7 : 22 - step * 4;
        var lens = new Matrix4f().perspective((float)Math.toRadians(70), (float)width / height, .05f, 512);
        return new View(time, 1, yaw, pitch, yaw, pitch,
                .85 + step * .51, (tree ? .12 : .94) - step * .13, -2.1 + step * .27, lens);
    }

    private record Box(Vector3f low, Vector3f high) {
        Box(float left, float bottom, float front, float right, float top, float back) {
            this(new Vector3f(left, bottom, front), new Vector3f(right, top, back));
        }
    }

    private static final Box[] BLOCK = { new Box(-.5f, -.5f, -.5f, .5f, .5f, .5f) };
    private static final Box[] TREE = {
            new Box(-.32f, -3, -.32f, .32f, 4, .32f),
            new Box(-1.4f, .65f, -.24f, 1.1f, .88f, 0),
            new Box(-1.6f, 1.16f, -.08f, 1.5f, 1.36f, .12f),
            new Box(-1.6f, 1.36f, -.08f, -1.4f, 2.3f, .12f),
            new Box(-1.5f, 1.72f, .45f, 1.5f, 1.9f, .62f),
            new Box(.92f, .88f, -.24f, 1.1f, 2.1f, 0)
    };

    private void terrain(View camera, View previous, boolean tree) {
        var facing = new Matrix4f().rotateY((float)Math.toRadians(-camera.yaw() - 180))
                .rotateX((float)Math.toRadians(-camera.pitch()));
        var prior = new Matrix4f(previous.projection()).rotateX((float)Math.toRadians(previous.pitch()))
                .rotateY((float)Math.toRadians(previous.yaw() + 180));
        var origin = new Vector3f((float)camera.east(), (float)camera.up(), (float)camera.south());
        var boxes = tree ? TREE : BLOCK;
        var hit = new Vector2f();
        var ray = new Vector3f();
        var point = new Vector3f();
        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                float screenX = (column + .5f) / width, screenY = (row + .5f) / height;
                facing.transformDirection(ray.set((2 * screenX - 1) / camera.projection().m00(),
                        (2 * screenY - 1) / camera.projection().m11(), -1));
                float depth = 65000;
                for (var box : boxes) {
                    if (Intersectionf.intersectRayAab(origin, ray, box.low, box.high, hit)) depth = Math.min(depth, hit.x);
                }
                boolean solid = depth < 65000;
                if (!tree && !solid && ray.y < 0) depth = Math.min(depth, (origin.y + .5f) / -ray.y);
                point.set(origin).fma(depth, ray);
                int index = (row * width + column) * 4;
                int faces = (point.x > .49 ? 1 : 0) + (point.y > .49 ? 1 : 0) + (point.z < -.49 ? 1 : 0);
                int ink = !tree && faces >= 2 ? 0xf0 : 0x10;
                int floor = tree ? 255 : (int)(128 + 100 * Math.sin(14 * point.x));
                image.putInt(index, solid ? 0xf00000ff | (ink << 16) : 0x100000ff | (floor << 8));
                point.sub((float)previous.east(), (float)previous.up(), (float)previous.south());
                prior.transformProject(point);
                motion.put(index, .5f * point.x + .5f - screenX).put(index + 1, .5f * point.y + .5f - screenY)
                        .put(index + 2, depth).put(index + 3, depth == 65000 ? 2 : 1);
            }
        }
        overlay.put(0, image, 0, image.capacity());
    }

    private record Chip(Object token, Vector3f center, float radius, Vector3d rotation, int color) {}

    private void debrisScene(Snapshot frame, float step, boolean pan, Object[] tokens) {
        float yaw = pan ? 12 * step - 6 : 0;
        float east = pan ? .32f * step : 0;
        var camera = new View(START + Math.round(step * 66_666_667), 1, yaw, 0, yaw, 0, east, 0, 0, projection);
        var facing = new Matrix4f().rotateY((float)Math.toRadians(-yaw - 180));
        var chips = new Chip[]{
                new Chip(tokens[0], new Vector3f(.78f - 1.6f * step - east, -.24f + .5f * step, 2.8f + step * .25f),
                        .18f - step * .04f, new Vector3d(-25 * step, 48 * step, -36 * step), 0xe04020ff),
                new Chip(tokens[1], new Vector3f(-1.1f + 2 * step - east, .25f - .45f * step, 3.7f),
                        .21f, new Vector3d(0, 335 + 42 * step, 52 * step), 0x30da20ff)
        };
        if (frame != null) {
            frame.view = camera;
            frame.debris.clear();
        }
        var inverse = new Matrix4f[chips.length];
        var origin = new Vector3f[chips.length];
        for (int index = 0; index < chips.length; index++) {
            var chip = chips[index];
            var center = chip.center;
            if (frame != null) frame.debris.capture(chip.token, center.x, center.y, center.z, chip.radius, chip.rotation);
            inverse[index] = new Matrix4f().rotateX((float)Math.toRadians(-chip.rotation.x))
                    .rotateZ((float)Math.toRadians(-chip.rotation.z))
                    .rotateY((float)Math.toRadians(-chip.rotation.y)).scale(1, 1, -1);
            origin[index] = inverse[index].transformDirection(new Vector3f(center).negate());
        }
        var ray = new Vector3f();
        var local = new Vector3f();
        var hit = new Vector2f();
        var extent = new Vector3f();
        var low = new Vector3f();
        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                facing.transformDirection(ray.set(((column + .5f) * 2 / width - 1) / projection.m00(),
                        ((row + .5f) * 2 / height - 1) / projection.m11(), -1));
                boolean fence = !pan && Math.abs(column - width / 2) <= width / 180;
                float depth = fence ? 2 : 10;
                int ink = fence ? 0x2040e0ff : 0x343434ff;
                for (int index = 0; index < chips.length; index++) {
                    var chip = chips[index];
                    inverse[index].transformDirection(ray, local);
                    extent.set(chip.radius);
                    if (Intersectionf.intersectRayAab(origin[index], local, extent.negate(low), extent, hit) && hit.x < depth) {
                        depth = hit.x;
                        ink = chip.color;
                    }
                }
                int pixel = (row * width + column) * 4;
                if (frame != null && depth == 10 && column > 0 && motion.get(pixel - 2) > 2 && motion.get(pixel - 2) < 5)
                    ink = 0xb04030ff;
                image.putInt(pixel, ink);
                overlay.putInt(pixel, row == height / 2 ? 0xffffffff : ink);
                motion.put(pixel, 0).put(pixel + 1, 0).put(pixel + 2, depth).put(pixel + 3, 1);
            }
        }
        if (frame != null) upload(frame);
    }

    private void checkDebris() {
        var before = frame();
        var current = frame();
        var tokens = new Object[]{new Object(), new Object()};
        try (var warp = new Warp()) {
            for (boolean light : new boolean[]{false, true}) for (boolean pan : new boolean[]{false, true}) {
                warp.light(light);
                before.id = current.id + 1;
                current.id = before.id + 1;
                debrisScene(before, 0, pan, tokens);
                debrisScene(current, 1, pan, tokens);
                if (pan) warp.prepare(current, before);
                else warp.scan(current, before);
                if (timing) {
                    timeDraw("Debris light=" + light, warp, current, before, current.view.turn(before.view, -.5f));
                    continue;
                }
                int expected = 0, missing = 0, extra = 0, blocked = 0;
                for (int slot = 1; slot < 6; slot++) {
                    float step = slot / 6f, fraction = step - 1;
                    warp.draw(current, before, fraction, true, current.view.turn(before.view, fraction));
                    glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                    debrisScene(null, step, pan, tokens);
                    for (int index = 0; index < pixels.capacity(); index += 4) {
                        int ink = overlay.getInt(index);
                        if (ink == 0xffffffff || ink == 0x2040e0ff) {
                            if (unsigned(index + 2) < 180) blocked++;
                            continue;
                        }
                        int actual = unsigned(index) > 150 ? 1 : unsigned(index + 1) > 150 ? 2 : 0;
                        int truth = ink == 0xe04020ff ? 1 : ink == 0x30da20ff ? 2 : 0;
                        if (truth != 0) expected++;
                        if (actual != truth && truth != 0) missing++;
                        if (actual != truth && actual != 0) extra++;
                    }
                }
                System.out.printf("Debris light=%s pan=%s expected=%d missing=%d extra=%d blocked=%d%n",
                        light, pan, expected, missing, extra, blocked);
                if (expected == 0 || missing > expected * .1 || extra > expected * .08 || blocked != 0
                        || !pan && (!warp.scanReady() || !warp.sceneChanged())) throw new AssertionError("Block debris motion");
            }
        } finally { before.close(); current.close(); }
    }

    private void shadowScene(Snapshot frame, float step, boolean jump, View prior) {
        float lift = jump ? .24f * step : 0;
        float east = step * (jump ? -.32f : .23f);
        float yaw = jump ? 12 * step : 0;
        var view = new View(START + Math.round(step * 66_666_667), 1, yaw, 65, yaw, 65,
                east, 1.62f + lift, 0, projection);
        var facing = new Matrix4f().rotateY((float)Math.toRadians(-yaw - 180)).rotateX((float)Math.toRadians(-65));
        var previous = prior == null ? view : prior;
        var project = new Matrix4f(projection).rotateX((float)Math.toRadians(65))
                .rotateY((float)Math.toRadians(previous.yaw() + 180));
        var ray = new Vector3f();
        for (int row = 0; row < height; row++) for (int column = 0; column < width; column++) {
            float screenX = (column + .5f) / width, screenY = (row + .5f) / height;
            facing.transformDirection(ray.set((2 * screenX - 1) / projection.m00(), (2 * screenY - 1) / projection.m11(), -1));
            float depth = (float)view.up() / -ray.y;
            float groundX = east + ray.x * depth, groundZ = ray.z * depth;
            float across = Math.abs(groundX - east), along = groundZ - .75f * lift;
            boolean shadow = along > .04 && along < 1.46 && (across < .26 ||
                    across < .5 && along > .63 && along < 1.05 || across < .34 && along > 1.05);
            if (groundX > east + .47 && groundX < east + 1.04 && along > .7 && along < .99) shadow = true;
            int sand = 200 + (int)(15 * Math.sin(33 * groundX) * Math.cos(29 * groundZ));
            int shade = shadow ? sand * 2 / 3 : sand;
            int blue = groundX < -1.25 ? (step < .5f ? 48 : 192) : shade * 3 / 5;
            int index = (row * width + column) * 4;
            image.putInt(index, shade << 24 | (shade * 4 / 5) << 16 | blue << 8 | 255);
            overlay.putInt(index, Math.abs(screenX - .5) < .012 && Math.abs(screenY - .5) < .03 ? 0xffffffff : image.getInt(index));
            project.transformProject(ray.set(groundX - (float)previous.east(), -(float)previous.up(), groundZ));
            motion.put(index, .5f * ray.x + .5f - screenX).put(index + 1, .5f * ray.y + .5f - screenY)
                    .put(index + 2, depth).put(index + 3, 1);
        }
        if (frame == null) return;
        frame.view = view;
        frame.shadow = PlayerShadow.capture(new Matrix4f().rotateX((float)Math.atan2(1, -.75)), east, lift, 0, 1.8f);
        upload(frame);
    }

    private void checkShadow() {
        var before = frame();
        var current = frame();
        try (var warp = new Warp()) {
            for (boolean light : new boolean[]{false, true}) for (boolean jump : new boolean[]{false, true}) {
                warp.light(light);
                shadowScene(before, 0, jump, null);
                shadowScene(current, 1, jump, before.view);
                String label = "Shadow light=" + light + " jump=" + jump;
                double tracked = gradeShadow(label, warp, current, before, jump);
                before.shadow = null;
                double untracked = gradeShadow(label + " untracked", warp, current, before, jump);
                if (!timing && (tracked > (jump ? .12 : .01) || tracked >= untracked * .4)) throw new AssertionError("Player shadow motion");
            }
        } finally { before.close(); current.close(); }
    }

    private double gradeShadow(String label, Warp warp, Snapshot current, Snapshot before, boolean jump) {
        before.id = current.id + 1;
        current.id = before.id + 1;
        warp.prepare(current, before);
        if (timing) {
            timeDraw(label, warp, current, before, current.view.turn(before.view, -.5f));
            return 0;
        }
        int expected = 0, wrong = 0, covered = 0;
        long textureError = 0;
        for (int slot = 1; slot < 6; slot++) {
            float step = slot / 6f, fraction = step - 1;
            warp.draw(current, before, fraction, true, current.view.turn(before.view, fraction));
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            shadowScene(null, step, jump, before.view);
            for (int row = height / 5; row < height * 4 / 5; row++) for (int column = width / 4; column < width * 3 / 4; column++) {
                int index = (row * width + column) * 4;
                if (overlay.getInt(index) == 0xffffffff) {
                    if (unsigned(index + 2) < 250) covered++;
                    continue;
                }
                int red = Byte.toUnsignedInt(image.get(index));
                boolean truth = red < 167;
                if (truth) expected++;
                if ((unsigned(index) < 167) != truth) wrong++;
                if (truth) textureError += Math.abs(unsigned(index) - red);
                if (!jump && column > width * .69 && row > height / 2 && unsigned(index + 2) < 185) covered++;
            }
        }
        System.out.printf("%s expected=%d wrong=%d texture=%.2f covered=%d%n", label, expected, wrong, (double)textureError / expected, covered);
        if (expected == 0 || covered > 0 || before.shadow != null && textureError > expected * 6L)
            throw new AssertionError("Shadow damaged texture or overlay");
        return (double)wrong / expected;
    }

    private void compareCosts() {
        var before = frame();
        var current = frame();
        try (var warp = new Warp()) {
            for (boolean tree : new boolean[]{false,true}) {
                before.id = current.id + 1;
                current.id = before.id + 1;
                before.view = orbit(tree, 0, START);
                current.view = orbit(tree, 1, START + 66_666_667);
                terrain(before.view, before.view, tree);
                upload(before);
                terrain(current.view, before.view, tree);
                upload(current);
                warp.prepare(current, before);
                for (float scale : new float[]{0,1,.85f,.75f,.6f,.5f,1,0}) {
                    current.post = before.post = scale == 0 ? null : new PostSource("", false, true, "qa", scale);
                    timeDraw((tree ? "tree" : "block") + " scale=" + scale, warp, current, before, current.view.turn(before.view, -.5f));
                }
            }
        } finally { before.close(); current.close(); }
    }

    private ByteBuffer readTexture(int texture, boolean field) {
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        var bytes = BufferUtils.createByteBuffer(image.capacity() * (field ? 2 : 1));
        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, field ? GL_HALF_FLOAT : GL_UNSIGNED_BYTE, bytes);
        return bytes;
    }

    private void checkSceneCoverage() {
        var before = frame();
        var current = frame();
        try (var warp = new Warp()) {
            before.post = current.post = new PostSource("", false, true, "qa", .6f);
            for (int coverage : new int[]{0, 128, 255}) {
                source(before, "rain", START, START);
                source(current, "rain", START + 50_000_000, START);
                for (int offset = 0; offset < overlay.capacity(); offset += 4)
                    overlay.putInt(offset, 0x88552200 | coverage);
                upload(current);
                warp.scan(current, before);
                if (warp.sceneChanged() != (coverage < 255))
                    throw new AssertionError("Rain detection under graded HUD coverage " + coverage);
            }
            System.out.println("Rain visible through clear and translucent HUD, hidden behind opaque HUD");
        } finally { before.close(); current.close(); }
    }

    private void checkResolve() {
        var before = frame();
        var current = frame();
        try (var warp = new Warp()) {
            float travel = 6;
            for (int index = 0; index < 2; index++) {
                var frame = index == 0 ? before : current;
                frame.id = index + 1;
                frame.view = new View(START + index * 50_000_000L, 1, 0, 0, 0, 0,
                        index * travel * 8 / (width * projection.m00()), 0, 0, projection);
                for (int pixel = 0; pixel < width * height; pixel++) {
                    int column = pixel % width;
                    int sample = (int)Math.round(120 + 54 * Math.sin((column - index * travel) * .31)) + index * 4;
                    int offset = pixel * 4;
                    image.putInt(offset, sample * 0x01010100 | 255);
                    motion.put(offset, -travel / width).put(offset + 1, 0).put(offset + 2, 4)
                            .put(offset + 3, index == 0 && column < width / 3 ? 9 : 1);
                }
                overlay.put(0, image, 0, image.capacity());
                upload(frame);
            }
            var first = readTexture(before.world, false);
            var second = readTexture(current.world, false);
            var history = readTexture(before.surface, true);
            var field = readTexture(current.surface, true);
            var still = new View.Turn(0,0);
            for (float scale : new float[]{1, .85f, .75f, .6f, .5f}) {
                before.post = current.post = new PostSource("", false, true, "qa", scale);
                long accepted = 0, rejected = 0;
                int samples = 0;
                for (int slot = 1; slot < 6; slot++) {
                    float phase = slot / 6f - 1;
                    warp.draw(current,before,phase,true,still);
                    glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                    for (int column = 12; column < width - 12; column++) {
                        int index = (width * (height / 2) + column) * 4;
                        int error = Math.abs(unsigned(index) - Byte.toUnsignedInt(second.get(index + 4 * (6 - slot))));
                        if (column > width / 2) {
                            accepted += error;
                            samples++;
                        } else if (column < width / 4) rejected += error;
                    }
                }
                if (accepted < samples || rejected != 0) throw new AssertionError("Unvalidated joint history: " + accepted + "/" + rejected);
                for (int inserts : new int[]{0,1,3,5,17}) {
                    for (int slot = 0; slot < inserts; slot++) warp.draw(current,before,-(inserts-slot)/(inserts+1f),true,still);
                    warp.draw(current,before,0,false,still);
                    glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                    if (!pixels.equals(second) || !readTexture(before.world,false).equals(first)
                            || !readTexture(current.world,false).equals(second) || !readTexture(before.surface,true).equals(history)
                            || !readTexture(current.surface,true).equals(field)) throw new AssertionError("Insertion changed real data");
                }
                System.out.printf("Joint %.2f %dx%d accepted delta=%.3f rejected=%d real intact%n", scale,
                        current.post.extent(width), current.post.extent(height), (double)accepted / samples, rejected);
            }
        } finally { before.close(); current.close(); }
    }

    private boolean checkOrbit(boolean tree) throws IOException {
        String scene = tree ? "tree" : "block";
        boolean passed = true;
        var before = frame();
        var current = frame();
        try (var warp = new Warp(); var pairs = timing ? null : FileChannel.open(directory.resolve(scene + ".rgba"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            for (String mode : new String[]{"full", "light", "bare"}) {
                warp.light(!mode.equals("full"));
                for (int direction : new int[]{1, -1}) {
                    before.id = current.id + 1;
                    current.id = before.id + 1;
                    before.view = orbit(tree, direction > 0 ? 0 : 1, START);
                    current.view = orbit(tree, direction > 0 ? 1 : 0, START + 66_666_667);
                    terrain(before.view, before.view, tree);
                    upload(before);
                    terrain(current.view, before.view, tree);
                    upload(current);
                    if (!mode.equals("bare")) warp.prepare(current, before);
                    if (timing) {
                        timeDraw(scene + " " + mode, warp, current, before, current.view.turn(before.view, -.5f));
                        break;
                    }
                    int extra = 0, missing = 0, halo = 0, outlines = 0, ground = 0;
                    for (int slot = 1; slot < 6; slot++) {
                        float fraction = slot / 6f - 1;
                        warp.draw(current, before, fraction, true, current.view.turn(before.view, fraction));
                        glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                        float step = direction > 0 ? 1 + fraction : -fraction;
                        terrain(orbit(tree, step, START + Math.round(slot * 1e9 / 90)), before.view, tree);
                        save(pairs, pixels);
                        save(pairs, image);
                        for (int index = 0; index < image.capacity(); index += 4) {
                            int difference = unsigned(index) - Byte.toUnsignedInt(image.get(index));
                            if (difference > 112) extra++;
                            else if (difference > 14) halo++;
                            if (difference < -112) missing++;
                            if (tree) continue;
                            if (Math.abs(unsigned(index + 1) - Byte.toUnsignedInt(image.get(index + 1))) > 112) outlines++;
                            int column = index / 4 % width;
                            if ((column < width / 8 || column >= width * 7 / 8) && index / 4 / width < height / 2
                                    && Math.abs(unsigned(index + 2) - Byte.toUnsignedInt(image.get(index + 2))) > 48) ground++;
                        }
                    }
                    System.out.printf("Orbit %s %s direction=%d extra=%d missing=%d halo=%d outlines=%d ground=%d%n",
                            scene, mode, direction, extra, missing, halo, outlines, ground);
                    long samples = 5L * width * height;
                    boolean failed = tree ? extra > samples * .003 || missing > samples * .008 || halo > 3 * width
                            : extra + missing > samples * .004 || outlines > 3 * width || ground > samples * .001;
                    if (failed) passed = false;
                }
            }
        } finally { before.close(); current.close(); }
        return passed;
    }

    private void checkShoreAndMap() {
        var before = frame();
        var current = frame();
        int center = width / 2, top = height * 3 / 4, radius = height / 5;
        try (var warp = new Warp()) {
            before.id = 1;
            current.id = 2;
            before.view = viewAt(START, 0);
            double east = -16 * 4 / (projection.m11() * height * .5);
            current.view = new View(START + 50_000_000L, 1, 0, 0, 0, 0, east, 0, 0, projection);
            for (var frame : new Snapshot[]{before, current}) {
                for (int row = 0; row < height; row++) {
                    boolean water = Math.abs(row - height / 2) < height / 24;
                    for (int column = 0; column < width; column++) {
                        int index = (row * width + column) * 4;
                        int stripe = (column - center + (frame == before ? 16 : 0)) & 16;
                        image.putInt(index, stripe == 0 ? 0xe00000ff : 0x100000ff);
                        motion.put(index, 16f / width).put(index + 1, 0).put(index + 2, 4).put(index + 3, water ? 6 : 1);
                    }
                }
                overlay.put(0, image, 0, image.capacity());
                upload(frame);
            }
            captureMap(current, center, top, radius);
            int shoreError = 0, fadeError = 0;
            for (boolean light : new boolean[]{false, true}) {
                warp.light(light);
                for (float yaw : new float[]{0, 9, -9}) {
                    var turn = new View.Turn(yaw, 0);
                    if (timing) {
                        timeDraw("Map light=" + light, warp, current, before, turn);
                        continue;
                    }
                    warp.draw(current, before, -.5f, true, turn);
                    glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                    if (yaw == 0) {
                        for (int column = center; column < center + 16; column++) {
                            int pixel = (height / 2 * width + column) * 4;
                            int expected = column < center + 8 ? 16 : 224;
                            shoreError = Math.max(shoreError, Math.abs(unsigned(pixel) - expected));
                            int land = (height / 4 * width + column) * 4;
                            shoreError = Math.max(shoreError, Math.abs(unsigned(land) - expected));
                        }
                    }
                    int hud = (top * width + center) * 4;
                    if (unsigned(hud + 2) != 255 || unsigned(hud + 5) != 255) throw new AssertionError("Lost map or later HUD");
                    int markerX = (int)(center + .6 * radius * Math.cos(Math.toRadians(yaw)));
                    int markerY = (int)(top + .6 * radius * Math.sin(Math.toRadians(yaw)));
                    if (unsigned((markerY * width + markerX) * 4 + 2) < 200) throw new AssertionError("Map didn't follow yaw");
                    int error = 0, partial = 0;
                    for (int row = top - radius - 2; row < top + radius + 2; row++) {
                        for (int column = center - radius - 2; column < center + radius + 2; column++) {
                            int index = (row * width + column) * 4;
                            if (index == hud) continue;
                            int alpha = unsigned(index + 1);
                            if (alpha > 8 && alpha < 247) partial++;
                            int world = unsigned(((height - 1 - row) * width + column) * 4);
                            error = Math.max(error, Math.abs(unsigned(index) - Math.round(world * (1 - alpha / 255f))));
                        }
                    }
                    if (partial < radius) throw new AssertionError("Missing minimap fade");
                    System.out.printf("Map light=%s yaw=%.0f partial=%d maxError=%d/255%n", light, yaw, partial, error);
                    fadeError = Math.max(fadeError, error);
                }
            }
            if (!timing) System.out.printf("Shore maxError=%d/255%n", shoreError);
            if (shoreError > 2 || fadeError > 20) throw new AssertionError("Shore error=" + shoreError + ", minimap error=" + fadeError);
        } finally {
            before.close();
            current.close();
        }
    }

    private void captureMap(Snapshot current, int center, int top, int radius) {
        int framebuffer = glGenFramebuffers(), array = glGenVertexArrays();
        int program = Warp.link("feather-test.frag");
        try {
            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, current.composite, 0);
            glViewport(0, 0, width, height);
            current.map.begin(new Layer.Pose(Layer.Type.MAP, center, top, radius, 1, 0, 0), width, height);
            glEnable(GL_BLEND);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ZERO);
            glUniform3f(glGetUniformLocation(program, "bounds"), center, top, radius);
            glBindVertexArray(array);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            current.map.finish(Layer.Type.MAP, framebuffer);
            glBindTexture(GL_TEXTURE_2D, current.composite);
            glTexSubImage2D(GL_TEXTURE_2D, 0, center, top, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, overlay.putInt(0, 0x0000ffff));
        } finally {
            glDisable(GL_BLEND);
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
            glDeleteFramebuffers(framebuffer);
            glDeleteVertexArrays(array);
            glDeleteProgram(program);
        }
    }

    private void timeDraw(String label, Warp warp, Snapshot current, Snapshot before, View.Turn turn) {
        long[] samples = new long[100];
        int count = 0;
        try (var timer = new GpuTimer()) {
            for (int pass = 0; pass < samples.length; pass++) {
                timer.begin();
                warp.draw(current, before, -.5f, true, turn);
                timer.end();
                glFlush();
                long elapsed = timer.sample();
                if (elapsed > 0 && pass >= 10) samples[count++] = elapsed;
            }
        }
        java.util.Arrays.sort(samples, 0, count);
        System.out.printf("%s yaw=%.0f samples=%d medianNs=%d%n", label, turn.yaw(), count, samples[count / 2]);
    }

    private void checkAdjacent(int index, int neighbor, int limit) {
        if (Math.abs(unsigned(index) - unsigned(neighbor)) > limit || Math.abs(unsigned(index + 1) - unsigned(neighbor + 1)) > limit)
            throw new AssertionError("Turn seam at " + index / 4 % width + "," + index / 4 / width);
    }

    private void run(String scene, int rate, int refresh, int count) throws IOException {
        var path = new Trajectory(settings.maxLatencyMs);
        var before = frame();
        var current = frame();
        long period = Math.round(1e9 / refresh);
        long next = START;
        long gap = Math.round(1e9 / (rate == 0 ? 60 : rate));
        source(current, scene, START - gap, START - gap * 2);
        String label = scene + "-" + refresh;
        try (var warp = new Warp(); var pair = new GpuTimer(); var draw = new GpuTimer();
             var log = Files.newBufferedWriter(directory.resolve(label + ".csv"));
             var frames = FileChannel.open(directory.resolve(label + ".rgba"), StandardOpenOption.CREATE,
                     StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            warp.light(variant.equals("light"));
            boolean stationary = false;
            log.write("slot,source,sourceTime,deadline,sample,phase,trueYaw,actualYaw,width,height,pairNs,drawNs,withheld,sourceYaw,priorYaw\n");
            for (int slot = 0; slot < count; slot++) {
                long deadline = START + Math.round(slot * 1e9 / refresh);
                if (deadline >= next && path.finished(current.view, deadline)) {
                    Snapshot reuse = before;
                    before = current;
                    current = reuse;
                    source(current, scene, next, before.view.time());
                    stationary = !current.moving(before, 1);
                    pair.begin();
                    if (stationary) warp.scan(current, before);
                    else warp.prepare(current, before);
                    pair.end();
                    int realRate = rate == 0 ? new int[]{45, 72, 90, 53, 67}[(int)(serial % 5)] : rate;
                    next = rate == 0 ? next + Math.round(1e9 / realRate) : START + Math.round((1 + Math.round((next - START) * 1e-9 * rate)) * 1e9 / rate);
                    if (scene.equals("interrupted") && slot == 30) next += 83_333_333;
                }
                var sample = path.evaluate(current.view, before.view, deadline, current.view.time(), period, stationary);
                var turn = sample.turn();
                float phase = sample.phase();
                if (variant.equals("clamp")) turn = current.view.turn(Math.max(-15.94f, Math.min(15.94f,
                        View.delta(before.view.yaw(), current.view.yaw()))), 0, phase);
                if (variant.equals("hold")) { turn = new View.Turn(0, 0); phase = 0; }
                draw.begin();
                warp.draw(current, before, phase, phase != 0 || turn.yaw() != 0, turn);
                draw.end();
                if (timing) glFlush();
                else {
                    glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                    save(frames, pixels);
                    save(frames, latest);
                    paint(scene, sample.time(), sample.time(), false);
                    save(frames, overlay);
                }
                int error = glGetError();
                if (error != 0) throw new IllegalStateException(label + " GL error " + error);
                log.write(String.format("%d,%d,%d,%d,%d,%.6f,%.6f,%.6f,%d,%d,%d,%d,%d,%.6f,%.6f%n", slot, current.id,
                        current.view.time(), deadline, sample.time(), sample.phase(), yaw(scene, sample.time()),
                        current.view.yaw() + turn.yaw(), width, height, pair.sample(), draw.sample(),
                        Math.abs(sample.time() - current.view.time()) > 1 && Math.abs(sample.time() - before.view.time()) > 1 ? 1 : 0,
                        current.view.yaw(), before.view.yaw()));
            }
        } finally {
            current.close();
            before.close();
        }
    }

    private static void save(FileChannel stream, ByteBuffer data) throws IOException {
        data.rewind();
        while (data.hasRemaining()) stream.write(data);
        data.rewind();
    }
}
