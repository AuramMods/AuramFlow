package art.arcane.auramflow.mixin;

import art.arcane.auramflow.FrameMeter;
import art.arcane.auramflow.Settings;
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
        Settings settings = Settings.current();
        if (!settings.meter) return;
        var meter = FrameMeter.INSTANCE;
        var rates = meter.rates(System.nanoTime(), settings.sampleMillis);
        String split = "§b" + rates.generated() + "G §7/ §f" + rates.real() + "R";
        String total = rates.total() + " FPS";
        String summary = rates.repeats() == 0 ? total + "  " + split
                : rates.swaps() + "/s  " + split + " §7/ " + rates.repeats() + "H";
        var text = Component.literal(switch (settings.format) {
            case TOTAL -> total;
            case COMPACT -> split;
            case SPLIT -> summary;
            case DETAILED -> summary + " §7" + meter.tier();
        });
        var pose = graphics.pose();
        var matrix = pose.last().pose();
        float unit = Math.max(.01f, matrix.m00());
        float scale = settings.scale / 100f;
        float half = font.width(text) * unit * scale * .5f;
        float anchor = switch (settings.anchor) { case CENTER -> 0; case LEFT -> -half; case RIGHT -> half; };
        float center = matrix.m30() + settings.offsetX + anchor;
        float safe = Math.max(half + 2, Math.min(graphics.guiWidth() - 2 - half, center));
        pose.pushPose();
        try {
            pose.translate((safe - matrix.m30()) / unit, settings.offsetY / unit, 0);
            pose.scale(scale, scale, 1);
            graphics.drawString(font, text, -font.width(text) / 2, 0, 0xffffff, true);
        } finally { pose.popPose(); }
        callback.cancel();
    }
}
