package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderTarget.class)
abstract class BlitMixin {
    @Inject(method = "_blitToScreen", at = @At("RETURN"))
    private void auramflow$source(int width, int height, boolean disableBlend, CallbackInfo callback) {
        Display.blit((RenderTarget)(Object)this, width, height);
    }
}
