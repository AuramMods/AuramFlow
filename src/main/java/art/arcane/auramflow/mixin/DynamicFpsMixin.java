package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dynamic_fps.impl.DynamicFPSMod", remap = false)
abstract class DynamicFpsMixin {
    @Inject(method = "checkForRender()Z", at = @At("RETURN"), require = 0)
    private static void auramflow$renderDecision(CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ()) Display.skipRender();
    }
}
