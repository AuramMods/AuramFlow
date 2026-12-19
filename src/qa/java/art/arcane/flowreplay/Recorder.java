package art.arcane.flowreplay;

import art.arcane.auramflow.FrameMeter;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;

import static org.lwjgl.opengl.GL32C.*;

public final class Recorder {
    private record Image(int texture, int width, int height, String name) {}
    private static final ArrayList<Image> frames = new ArrayList<>();
    private static final StringBuilder trace = new StringBuilder();
    private static volatile String label;
    private static long start, lastFlush, lastSource = Long.MIN_VALUE;
    private static boolean moving;
    private static String sequence;
    private static int width, height;
    private static final StringBuilder cameras = new StringBuilder();
    private static boolean frozen;
    private static ByteBuffer still;
    private static final ArrayList<Image> comparison = new ArrayList<>();

    public static void stage(boolean finished) {
        String request = label;
        if (request == null || !request.startsWith("spanab")) return;
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        if (!finished && draw == 0) return;
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int active = glGetInteger(GL_ACTIVE_TEXTURE);
        int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
        int target = glGenFramebuffers();
        try {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, draw);
            if (!finished) {
                copyStage("native");
                return;
            }
            if (draw != 0) copyStage("result");
            glBindTexture(GL_TEXTURE_2D, bound);
            glBindFramebuffer(GL_FRAMEBUFFER, target);
            for (int unit : new int[]{0, 3}) {
                if (unit == 0 && draw != 0) continue;
                glActiveTexture(GL_TEXTURE0 + unit);
                int input = glGetInteger(GL_TEXTURE_BINDING_2D);
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, input, 0);
                copyStage(unit == 0 ? "native" : "input");
                glBindTexture(GL_TEXTURE_2D, input);
            }
            int merged = glGetInteger(GL_TEXTURE_BINDING_2D);
            int program = glGetInteger(GL_CURRENT_PROGRAM);
            String[] parameters = request.startsWith("spanabfx")
                    ? new String[]{"exitWater", "oneHeart", "threeHeart", "MinorDamageTaken", "CriticalDamageTaken"}
                    : new String[]{"flowExposure"};
            int[] locations = new int[parameters.length];
            float[] values = new float[parameters.length];
            int control = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, control);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, control, 0);
            glBindTexture(GL_TEXTURE_2D, merged);
            if (draw == 0) {
                glDrawArrays(GL_TRIANGLES, 0, 3);
                copyStage("result");
                glBindTexture(GL_TEXTURE_2D, merged);
            }
            for (int index = 0; index < parameters.length; index++) {
                int location = glGetUniformLocation(program, parameters[index]);
                locations[index] = location;
                if (location == -1) continue;
                values[index] = glGetUniformf(program, location);
                glUniform1f(location, 0);
            }
            if (request.startsWith("spanabfx")) System.out.println("FLOW_CAMERA " + request + " " + java.util.Arrays.toString(values));
            glDrawArrays(GL_TRIANGLES, 0, 3);
            for (int index = 0; index < parameters.length; index++) glUniform1f(locations[index], values[index]);
            comparison.add(new Image(control, width, height, "control"));
        } finally {
            glActiveTexture(active);
            glBindTexture(GL_TEXTURE_2D, bound);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            glDeleteFramebuffers(target);
        }
    }

    private static void copyStage(String name) {
        int texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, texture);
        glCopyTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 0, 0, width, height, 0);
        comparison.add(new Image(texture, width, height, name));
    }

    public static void freeze(boolean enabled) {
        frozen = enabled;
        still = null;
    }

    public static void fixColor(int texture, int columns, int rows) {
        if (!frozen) return;
        int binding = glGetInteger(GL_TEXTURE_BINDING_2D);
        glBindTexture(GL_TEXTURE_2D, texture);
        try {
            int bytes = columns * rows * 4;
            if (still == null || still.capacity() != bytes) {
                still = ByteBuffer.allocateDirect(bytes);
                glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, still);
            } else {
                glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, columns, rows, GL_RGBA, GL_UNSIGNED_BYTE, still);
            }
        } finally {
            glBindTexture(GL_TEXTURE_2D, binding);
        }
    }

    public static void camera(float playerYaw, float playerPitch, float yaw, float pitch, net.minecraft.world.phys.Vec3 eye) {
        cameras.append(FrameMeter.INSTANCE.produced() + 1).append(',').append(System.nanoTime()).append(',')
                .append(playerYaw).append(',').append(playerPitch).append(',').append(yaw).append(',').append(pitch)
                .append(',').append(eye.x).append(',').append(eye.y).append(',').append(eye.z).append('\n');
        if (cameras.length() < 2048) return;
        try {
            Files.writeString(Path.of("flow-camera.csv"), cameras, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception error) { throw new IllegalStateException(error); }
        cameras.setLength(0);
    }

    public static void arm(String name, int screenWidth, int screenHeight) {
        width = screenWidth;
        height = screenHeight;
        label = name;
    }

    public static void before(FrameMeter.Kind kind, long id) {
        start = System.nanoTime();
        String request = label;
        if (request == null) return;
        if (!request.equals(sequence)) {
            frames.forEach(frame -> glDeleteTextures(frame.texture));
            frames.clear();
            moving = false;
            sequence = request;
        }
        if (!request.startsWith("any") && !request.startsWith("span") && !request.startsWith("ui") && !moving) {
            if (id != lastSource) {
                if (!frames.isEmpty()) glDeleteTextures(frames.remove(0).texture);
            } else {
                if (frames.isEmpty()) return;
                moving = kind == FrameMeter.Kind.GENERATED;
                if (!moving) {
                    glDeleteTextures(frames.remove(0).texture);
                    return;
                }
            }
        }
        {
            int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
            int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
            int texture = glGenTextures();
            glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
            glReadBuffer(GL_BACK);
            glBindTexture(GL_TEXTURE_2D, texture);
            glCopyTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 0, 0, width, height, 0);
            glBindTexture(GL_TEXTURE_2D, bound);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            frames.add(new Image(texture, width, height, sequence + "-" + frames.size() + "-" + id + "-" + kind));
            String key = frames.get(frames.size() - 1).name();
            for (Image stage : comparison) frames.add(new Image(stage.texture(), width, height, key + "-" + stage.name()));
            comparison.clear();
        }
    }

    public static void after(FrameMeter.Kind kind, long id, long time, float phase) {
        long now = System.nanoTime();
        lastSource = id;
        trace.append(now).append(',').append(kind).append(',').append(id).append(',').append(time).append(',')
                .append(phase).append(',').append(start).append('\n');
        if (now - lastFlush >= 500_000_000L) {
            try {
                Files.writeString(Path.of("flow.csv"), trace, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (Exception error) { throw new IllegalStateException(error); }
            trace.setLength(0);
            lastFlush = now;
        }
        if (frames.size() < (sequence != null && sequence.startsWith("spanab") ? 50 : sequence != null && sequence.startsWith("span") ? 10 : 6)) return;
        int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
        for (Image frame : frames) {
            glBindTexture(GL_TEXTURE_2D, frame.texture());
            var pixels = MemoryUtil.memAlloc(frame.width() * frame.height() * 4);
            glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            glDeleteTextures(frame.texture());
            CompletableFuture.runAsync(() -> {
                try {
                    var image = new BufferedImage(frame.width(), frame.height(), BufferedImage.TYPE_INT_RGB);
                    for (int row = frame.height() - 1; row >= 0; row--) {
                        for (int column = 0; column < frame.width(); column++) {
                            image.setRGB(column, row, (pixels.get() & 255) << 16 | (pixels.get() & 255) << 8 | (pixels.get() & 255));
                            pixels.get();
                        }
                    }
                    ImageIO.write(image, "png", Path.of(frame.name() + ".png").toFile());
                } catch (Exception error) { error.printStackTrace(); }
                finally { MemoryUtil.memFree(pixels); }
            });
        }
        glBindTexture(GL_TEXTURE_2D, bound);
        frames.clear();
        moving = false;
        if (sequence.equals(label)) label = null;
    }
}
