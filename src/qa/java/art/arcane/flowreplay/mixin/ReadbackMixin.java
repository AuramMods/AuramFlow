package art.arcane.flowreplay.mixin;

import art.arcane.auramflow.FrameMeter;
import art.arcane.flowreplay.Recorder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "art.arcane.auramflow.display.Output", remap = false)
abstract class ReadbackMixin {
    @Inject(method = "present", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapBuffers(J)V"))
    private static void replay$copy(long window, FrameMeter.Kind kind, long id, long time, long start, float phase, CallbackInfoReturnable<Boolean> callback) {
        Recorder.before(kind, id);
    }

    @Inject(method = "present", at = @At(value = "INVOKE", target = "Lart/arcane/auramflow/FrameMeter;presented(JLart/arcane/auramflow/FrameMeter$Kind;JJJF)V", shift = At.Shift.AFTER))
    private static void replay$log(long window, FrameMeter.Kind kind, long id, long time, long start, float phase, CallbackInfoReturnable<Boolean> callback) {
        Recorder.after(kind, id, time, phase);
    }
}
