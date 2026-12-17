package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import com.mojang.blaze3d.pipeline.TextureTarget;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "art.arcane.auram.client.menu.AdaptBookLayer", remap = false)
abstract class BookLayerMixin {
    @Shadow private TextureTarget target;

    @Inject(method = "draw", at = @At("HEAD"))
    private void auramflow$base(GuiGraphics graphics, @Coerce Object frame, Runnable render, CallbackInfo callback) {
        BookPose pose = (BookPose)frame;
        Display.transition(graphics, true, pose.auramflow$left(), pose.auramflow$top(), pose.auramflow$scale(), pose.auramflow$opacity());
    }

    @Inject(method = "draw", at = @At("RETURN"))
    private void auramflow$book(GuiGraphics graphics, @Coerce Object frame, Runnable render, CallbackInfo callback) {
        Display.book(target);
    }
}
