package art.arcane.auramflow.display;

import art.arcane.auramflow.AuramFlow;
import com.mojang.blaze3d.platform.NativeImage;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import static org.lwjgl.opengl.GL32C.*;

final class Screenshots {
    record Request(int width, int height, CompletableFuture<int[]> result) {}
    private final AtomicReference<Request> pending = new AtomicReference<>();

    NativeImage grab(int width, int height) {
        var request = new Request(width, height, new CompletableFuture<>());
        if (!pending.compareAndSet(null, request)) return null;
        try {
            int[] pixels = request.result.get(Cadence.STALL, TimeUnit.NANOSECONDS);
            if (pixels == null) return null;
            var image = new NativeImage(width, height, false);
            for (int row = 0; row < height; row++) {
                for (int column = 0; column < width; column++) {
                    image.setPixelRGBA(column, height - row - 1, pixels[row * width + column] | 0xff000000);
                }
            }
            return image;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (TimeoutException | ExecutionException failure) {
            AuramFlow.LOG.warn("AuramFlow: display capture unavailable, using Minecraft screenshot", failure);
        } finally {
            pending.compareAndSet(request, null);
        }
        return null;
    }

    Request take() { return pending.getAndSet(null); }

    void stop() {
        Request request = take();
        if (request != null) request.result.complete(null);
    }

    static int[] read(Request request, int width, int height) {
        if (width != request.width || height != request.height) return null;
        int framebuffer = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int pack = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        int alignment = glGetInteger(GL_PACK_ALIGNMENT);
        int stride = glGetInteger(GL_PACK_ROW_LENGTH);
        int rows = glGetInteger(GL_PACK_SKIP_ROWS);
        int columns = glGetInteger(GL_PACK_SKIP_PIXELS);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
        int buffer = glGetInteger(GL_READ_BUFFER);
        try {
            glReadBuffer(GL_BACK);
            glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
            glPixelStorei(GL_PACK_ALIGNMENT, 4);
            glPixelStorei(GL_PACK_ROW_LENGTH, 0);
            glPixelStorei(GL_PACK_SKIP_ROWS, 0);
            glPixelStorei(GL_PACK_SKIP_PIXELS, 0);
            int[] pixels = new int[Math.multiplyExact(width, height)];
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            int error = glGetError();
            if (error == GL_NO_ERROR) return pixels;
            AuramFlow.LOG.warn("AuramFlow: screenshot read failed with GL error {}", error);
            return null;
        } finally {
            glPixelStorei(GL_PACK_ALIGNMENT, alignment);
            glPixelStorei(GL_PACK_ROW_LENGTH, stride);
            glPixelStorei(GL_PACK_SKIP_ROWS, rows);
            glPixelStorei(GL_PACK_SKIP_PIXELS, columns);
            glBindBuffer(GL_PIXEL_PACK_BUFFER, pack);
            glReadBuffer(buffer);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer);
        }
    }
}
