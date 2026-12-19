package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector2f;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "hantonik.fbp.particle.FBPTerrainParticle", remap = false)
abstract class TerrainParticleMixin {
    @Unique private final Object auramflow$chip = new Object();

    @ModifyArg(method = {"m_5744_", "render"}, index = 6, require = 0, at = @At(value = "INVOKE",
            target = "Lhantonik/fbp/util/FBPRenderHelper;renderCubeShaded(Lcom/mojang/blaze3d/vertex/VertexConsumer;[Lorg/joml/Vector2f;DDDDLorg/joml/Vector3d;IFFFFZ)V"))
    private Vector3d auramflow$cube(VertexConsumer vertices, Vector2f[] texture, double east, double up, double south,
            double radius, Vector3d rotation, int light, float red, float green, float blue, float alpha, boolean cartoon) {
        if (alpha > 0) Display.debris(auramflow$chip, east, up, south, radius, rotation);
        return rotation;
    }
}
