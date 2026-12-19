package art.arcane.flowreplay.mixin;

import art.arcane.flowreplay.Recorder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import static org.lwjgl.opengl.GL32C.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "art.arcane.auramflow.display.Finish", remap = false)
abstract class FinishMixin {
    @Shadow @Final private int real;

    @Inject(method = "draw", at = @At("HEAD"))
    private void replay$native(CallbackInfo callback) {
        if (glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) == real) Recorder.stage(false);
    }

    @Inject(method = "draw", at = @At("RETURN"))
    private void replay$compare(CallbackInfo callback) {
        Recorder.stage(true);
    }
}
