package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraftforge.client.loading.ForgeLoadingOverlay;
import net.minecraftforge.fml.earlydisplay.DisplayWindow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ForgeLoadingOverlay.class)
abstract class ForgeLoadingOverlayMixin {
    @WrapOperation(method = "render", require = 2, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraftforge/fml/earlydisplay/DisplayWindow;render(I)V"))
    private void auramflow$render(DisplayWindow window, int alpha, Operation<Void> original) {
        Display.splash(() -> original.call(window, alpha));
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraftforge/fml/earlydisplay/DisplayWindow;close()V"))
    private void auramflow$close(DisplayWindow window, Operation<Void> original) {
        Display.splash(() -> original.call(window));
    }
}
