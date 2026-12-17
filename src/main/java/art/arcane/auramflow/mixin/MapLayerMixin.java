package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.ftb.mods.ftbchunks.client.FTBChunksClient", remap = false)
abstract class MapLayerMixin {
    @Inject(method = "renderHud", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/Tesselator;getInstance()Lcom/mojang/blaze3d/vertex/Tesselator;", remap = true))
    private void auramflow$terrain(GuiGraphics graphics, float partial, CallbackInfo callback,
            @Local(name = "rotationLocked") boolean locked, @Local(name = "minimapRotation") float angle,
            @Local(name = "size") int size, @Local(name = "x") int left, @Local(name = "y") int top) {
        if (!locked) Display.map(graphics, left, top, size, angle);
    }

    @Inject(method = "renderHud", at = @At(value = "FIELD", target = "Ldev/ftb/mods/ftbchunks/client/FTBChunksClientConfig;SHOW_PLAYER_WHEN_UNLOCKED:Ldev/ftb/mods/ftblibrary/snbt/config/BooleanValue;"))
    private void auramflow$icons(GuiGraphics graphics, float partial, CallbackInfo callback) {
        Display.endLayer(graphics, true);
    }
}
