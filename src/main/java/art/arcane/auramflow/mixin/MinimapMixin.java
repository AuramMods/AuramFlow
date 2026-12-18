package art.arcane.auramflow.mixin;

import art.arcane.auramflow.FrameMeter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.ftb.mods.ftbchunks.client.minimap.components.FPSComponent", remap = false)
abstract class MinimapMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void auramflow$meter(@Coerce Object context, GuiGraphics graphics, Font font, CallbackInfo callback) {
        var text = Component.literal(FrameMeter.INSTANCE.rates(System.nanoTime()).label());
        var pose = graphics.pose();
        var matrix = pose.last().pose();
        float unit = Math.max(.01f, matrix.m00());
        float scale = .9f;
        float half = font.width(text) * unit * scale * .5f;
        float safe = Math.max(half + 2, Math.min(graphics.guiWidth() - 2 - half, matrix.m30()));
        pose.pushPose();
        try {
            pose.translate((safe - matrix.m30()) / unit, 0, 0);
            pose.scale(scale, scale, 1);
            graphics.drawString(font, text, -font.width(text) / 2, 0, 0xffffff, true);
        } finally { pose.popPose(); }
        callback.cancel();
    }
}
