package art.arcane.auramflow.mixin;

import art.arcane.auramflow.FrameMeter;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderSystem.class)
abstract class FlipMixin {
    @Inject(method = "flipFrame", remap = false, at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapBuffers(J)V", shift = At.Shift.AFTER))
    private static void auramflow$swapped(long window, CallbackInfo callback) {
        FrameMeter.INSTANCE.swapped(System.nanoTime(), FrameMeter.Kind.REAL);
    }
}
