package art.arcane.flowreplay.mixin;

import art.arcane.flowreplay.Recorder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "art.arcane.auramflow.display.Snapshot", remap = false)
abstract class FreezeMixin {
    @Inject(method = "copy", at = @At("RETURN"))
    private void replay$freeze(RenderTarget target, int texture, CallbackInfo callback) {
        Recorder.fixColor(texture, target.viewWidth, target.viewHeight);
    }
}
