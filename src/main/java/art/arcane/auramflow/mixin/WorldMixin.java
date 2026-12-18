package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class WorldMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void auramflow$begin(float partial, long time, boolean render, CallbackInfo callback) {
        Display.begin();
    }

    @ModifyArg(method = "renderLevel", index = 7, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lcom/mojang/blaze3d/vertex/PoseStack;FJZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;)V"))
    private Matrix4f auramflow$view(Matrix4f projection) {
        Display.camera(projection);
        return projection;
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V", remap = false, ordinal = 0))
    private void auramflow$world(float partial, long time, boolean render, CallbackInfo callback) {
        Display.world(partial);
    }
}
