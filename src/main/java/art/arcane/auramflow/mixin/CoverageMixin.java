package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Coverage;
import com.mojang.blaze3d.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GlStateManager.class, remap = false)
abstract class CoverageMixin {
    @Inject(method = "_blendFunc", at = @At("RETURN"))
    private static void auramflow$blend(int source, int destination, CallbackInfo callback) {
        Coverage.blend(source, destination, source, destination);
    }

    @Inject(method = "_blendFuncSeparate", at = @At("RETURN"))
    private static void auramflow$separate(int source, int destination, int srcAlpha, int dstAlpha, CallbackInfo callback) {
        Coverage.blend(source, destination, srcAlpha, dstAlpha);
    }

    @Inject(method = "_glBindFramebuffer", at = @At("RETURN"))
    private static void auramflow$target(int target, int id, CallbackInfo callback) {
        Coverage.bind(target, id);
    }
}
