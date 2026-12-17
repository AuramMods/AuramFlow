package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
abstract class WindowMixin {
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwMakeContextCurrent(J)V", remap = false), index = 0)
    private long auramflow$context(long window) {
        return Display.open(window);
    }

    @ModifyArg(method = "updateVsync", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapInterval(I)V", remap = false), index = 0)
    private int auramflow$interval(int interval) {
        return Display.interval(interval);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void auramflow$close(CallbackInfo callback) {
        Display.close();
    }
}
