package art.arcane.auramflow.mixin;

import art.arcane.auramflow.FrameMeter;
import art.arcane.auramflow.Settings;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "dev.ftb.mods.ftbchunks.client.minimap.components.FPSComponent", remap = false)
abstract class MinimapMixin {
    @ModifyArg(method = "render", index = 2, at = @At(value = "INVOKE", target =
            "Ldev/ftb/mods/ftbchunks/client/minimap/components/FPSComponent;drawCenteredText(Lnet/minecraft/client/gui/Font;Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/network/chat/Component;I)V"))
    private Component auramflow$meter(Component original) {
        Settings settings = Settings.current();
        if (!settings.meter) return original;
        var rates = FrameMeter.INSTANCE.rates(System.nanoTime(), settings.sampleMillis);
        return Component.literal(rates.total() + " FPS  §b" + rates.generated() + "G §7/ §f" + rates.real() + "R");
    }
}
