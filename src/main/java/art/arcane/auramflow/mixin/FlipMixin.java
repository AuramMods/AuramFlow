package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(RenderSystem.class)
abstract class FlipMixin {
    @Redirect(method = "flipFrame", remap = false, at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapBuffers(J)V"))
    private static void auramflow$swap(long window) {
        Display.swap(window);
    }
}
