package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
abstract class EntityMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void auramflow$movement(Entity entity, double east, double up, double south, float yaw, float partial,
            PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo callback) {
        Display.entity(entity);
    }
}
