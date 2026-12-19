package art.arcane.auramflow.mixin;

import art.arcane.auramflow.AuramFlow;
import art.arcane.auramflow.display.Display;
import art.arcane.auramflow.display.CameraEffects;
import art.arcane.auramflow.display.PostSource;
import com.google.common.collect.ImmutableSet;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.irisshaders.iris.gl.buffer.ShaderStorageBufferHolder;
import net.irisshaders.iris.gl.image.GlImage;
import net.irisshaders.iris.gl.texture.TextureAccess;
import net.irisshaders.iris.pathways.CenterDepthSampler;
import net.irisshaders.iris.pipeline.FinalPassRenderer;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shadows.ShadowRenderTargets;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.targets.RenderTargets;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.irisshaders.iris.uniforms.custom.CustomUniforms;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;
import java.util.Set;
import java.util.function.Supplier;

@Pseudo
@Mixin(value = FinalPassRenderer.class, remap = false)
abstract class FinalPassMixin {
    @Shadow @Final private RenderTargets renderTargets;
    @Unique private boolean auramflow$export;
    @Unique private boolean auramflow$alternate;
    @Unique private boolean auramflow$gradedAlt;
    @Unique private PostSource auramflow$post;
    @Unique private final CameraEffects auramflow$effects = new CameraEffects();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void auramflow$resolve(WorldRenderingPipeline pipeline, ProgramSet pack, RenderTargets targets, TextureAccess noise,
            ShaderStorageBufferHolder buffers, FrameUpdateNotifier notifier, ImmutableSet<Integer> flipped, CenterDepthSampler center,
            Supplier<ShadowRenderTargets> shadows, Object2ObjectMap<String, TextureAccess> custom, Object2ObjectMap<String, TextureAccess> iris,
            Set<GlImage> images, ImmutableSet<Integer> used, CustomUniforms uniforms, CallbackInfo callback) {
        var temporal = pack.getComposite()[6];
        auramflow$export = temporal != null && temporal.getFragmentSource().orElse("").contains("auramFlowSurfaceV1")
                && Arrays.equals(temporal.getDirectives().getDrawBuffers(), new int[]{5, 2});
        auramflow$alternate = flipped.contains(2);
        auramflow$gradedAlt = flipped.contains(7);
        var grade = pack.getComposite().length > 13 ? pack.getComposite()[13] : null;
        if (Display.available() && grade != null) {
            try {
                auramflow$post = PostSource.resolve((PostSource.Provider) pack.getPack(), grade.getFragmentSource().orElse(""));
            } catch (RuntimeException failure) {
                AuramFlow.LOG.warn("AuramFlow: cannot load presentation source, keeping standalone final", failure);
            }
        }
        if (Display.available()) AuramFlow.LOG.info("AuramFlow: AuramBliss motion v1={}, alternate={}", auramflow$export, auramflow$alternate);
    }

    @Inject(method = "renderFinalPass", at = @At(value = "INVOKE",
            target = "Lnet/irisshaders/iris/pathways/FullScreenQuadRenderer;renderQuad()V"))
    private void auramflow$surface(CallbackInfo callback) {
        boolean clean = auramflow$post != null && auramflow$post.clean();
        Display.post(clean ? null : auramflow$post);
        if (!auramflow$export) return;
        var texture = renderTargets.get(2);
        Display.surface(auramflow$alternate ? texture.getAltTexture() : texture.getMainTexture(),
                texture.getWidth(), texture.getHeight(), System.identityHashCode(this), ShadowRenderer.MODELVIEW);
        if (clean) {
            var scene = renderTargets.get(7);
            Display.clean(auramflow$post, auramflow$gradedAlt ? scene.getMainTexture() : scene.getAltTexture(),
                    scene.getWidth(), scene.getHeight(), auramflow$effects, SystemTimeUniforms.TIMER.getFrameTimeCounter());
        }
    }
}
