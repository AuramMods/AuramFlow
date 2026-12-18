package art.arcane.flowreplay.mixin;

import art.arcane.flowreplay.Recorder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "art.arcane.auramflow.display.Display", remap = false)
abstract class AimControlMixin {
    @Inject(method = "mouseTurn", at = @At("HEAD"), cancellable = true)
    private static void replay$control(CallbackInfo callback) {
        if (Recorder.suppressAim) callback.cancel();
    }
}
