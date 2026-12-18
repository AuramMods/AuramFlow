package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Screenshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Screenshot.class)
abstract class ScreenshotMixin {
    @WrapOperation(method = "_grab", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Screenshot;takeScreenshot(Lcom/mojang/blaze3d/pipeline/RenderTarget;)Lcom/mojang/blaze3d/platform/NativeImage;"))
    private static NativeImage auramflow$capture(RenderTarget target, Operation<NativeImage> original) {
        NativeImage frame = Display.screenshot(target);
        return frame == null ? original.call(target) : frame;
    }
}
