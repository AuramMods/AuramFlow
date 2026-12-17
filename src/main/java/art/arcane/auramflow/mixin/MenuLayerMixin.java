package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "art.arcane.auram.client.menu.MenuMotion", remap = false)
abstract class MenuLayerMixin {
    @Inject(method = "draw", at = @At("HEAD"))
    private void auramflow$base(GuiGraphics graphics, float opacity, CallbackInfo callback) {
        Display.transition(graphics, false, 0, 0, 1, opacity);
    }

    @Inject(method = "draw", at = @At("RETURN"))
    private void auramflow$cover(GuiGraphics graphics, float opacity, CallbackInfo callback) {
        Display.endLayer(graphics, false);
    }
}
