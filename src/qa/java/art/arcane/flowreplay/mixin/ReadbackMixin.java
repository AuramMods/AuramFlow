package art.arcane.flowreplay.mixin;

import art.arcane.auramflow.FrameMeter;
import art.arcane.flowreplay.Recorder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "art.arcane.auramflow.display.Output", remap = false)
abstract class ReadbackMixin {
    @Inject(method = "swap", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapBuffers(J)V"))
    private void replay$copy(FrameMeter.Kind kind, long id, long time, float phase, CallbackInfo callback) {
        Recorder.before(kind, id);
    }

    @Inject(method = "swap", at = @At("RETURN"))
    private void replay$log(FrameMeter.Kind kind, long id, long time, float phase, CallbackInfo callback) {
        Recorder.after(kind, id, time, phase);
    }
}
