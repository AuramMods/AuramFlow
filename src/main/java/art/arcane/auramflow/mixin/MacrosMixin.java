package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import com.google.common.collect.ImmutableList;
import net.irisshaders.iris.gl.shader.StandardMacros;
import net.irisshaders.iris.helpers.StringPair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = StandardMacros.class, remap = false)
abstract class MacrosMixin {
    @Inject(method = "createStandardEnvironmentDefines", at = @At("RETURN"), cancellable = true)
    private static void auramflow$export(CallbackInfoReturnable<ImmutableList<StringPair>> result) {
        if (Display.available()) {
            result.setReturnValue(ImmutableList.<StringPair>builder().addAll(result.getReturnValue())
                    .add(new StringPair("AURAM_FLOW_V1", "1")).build());
        }
    }
}
