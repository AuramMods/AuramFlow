package art.arcane.auramflow.display;

import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL32C.*;

public final class Coverage {
    private static int main, source, destination, alphaSource, alphaDestination;
    private static boolean capturing;

    private Coverage() {}

    static void begin(int target) {
        int bound = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        if (bound != target) glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
        try (var stack = MemoryStack.stackPush()) {
            var mask = stack.malloc(4);
            glGetBooleanv(GL_COLOR_WRITEMASK, mask);
            boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
            if (scissor) glDisable(GL_SCISSOR_TEST);
            glColorMask(false, false, false, true);
            glClearBufferfv(GL_COLOR, 0, stack.callocFloat(4));
            glColorMask(mask.get(0) != 0, mask.get(1) != 0, mask.get(2) != 0, mask.get(3) != 0);
            if (scissor) glEnable(GL_SCISSOR_TEST);
        } finally {
            if (bound != target) glBindFramebuffer(GL_DRAW_FRAMEBUFFER, bound);
        }
        main = target;
        capturing = bound == target;
        blend(glGetInteger(GL_BLEND_SRC_RGB), glGetInteger(GL_BLEND_DST_RGB),
                glGetInteger(GL_BLEND_SRC_ALPHA), glGetInteger(GL_BLEND_DST_ALPHA));
    }

    public static void blend(int src, int dst, int srcAlpha, int dstAlpha) {
        if (main == 0) return;
        source = src;
        destination = dst;
        alphaSource = srcAlpha;
        alphaDestination = dstAlpha;
        if (!capturing) return;
        if (dst == GL_ONE_MINUS_SRC_ALPHA) glBlendFuncSeparate(src, dst, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        else if (dst == GL_ONE || src == GL_ZERO && dst == GL_ONE_MINUS_SRC_COLOR)
            glBlendFuncSeparate(src, dst, GL_ZERO, GL_ONE);
        else glBlendFuncSeparate(src, dst, srcAlpha, dstAlpha);
    }

    public static void bind(int target, int id) {
        if (main == 0 || target == GL_READ_FRAMEBUFFER || capturing == (id == main)) return;
        capturing = id == main;
        if (capturing) blend(source, destination, alphaSource, alphaDestination);
        else glBlendFuncSeparate(source, destination, alphaSource, alphaDestination);
    }

    static void end() {
        if (capturing) glBlendFuncSeparate(source, destination, alphaSource, alphaDestination);
        main = 0;
        capturing = false;
    }
}
