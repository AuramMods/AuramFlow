package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Unique private float auramflow$yaw;
    @Unique private float auramflow$pitch;

    @Inject(method = "turnPlayer", at = @At("HEAD"))
    private void auramflow$beforeTurn(CallbackInfo callback) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        auramflow$yaw = player.getYRot();
        auramflow$pitch = player.getXRot();
    }

    @Inject(method = "turnPlayer", at = @At("RETURN"))
    private void auramflow$afterTurn(CallbackInfo callback) {
        var game = Minecraft.getInstance();
        var player = game.player;
        if (player != null && (player.getYRot() != auramflow$yaw || player.getXRot() != auramflow$pitch))
            Display.mouseTurn(game);
    }

    @Inject(method = "releaseMouse", at = @At("HEAD"))
    private void auramflow$release(CallbackInfo callback) {
        Display.releaseMouse();
    }
}
