package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import art.arcane.auramflow.display.PostSource;
import net.irisshaders.iris.shaderpack.include.AbsolutePackPath;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import java.util.function.Function;
import com.google.common.collect.ImmutableList;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.helpers.StringPair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(value = ShaderPack.class, remap = false)
abstract class MacrosMixin implements PostSource.Provider {
    @Shadow @Final private Function<AbsolutePackPath, String> sourceProvider;

    @Override public String auramflow$presentation() {
        return sourceProvider.apply(AbsolutePackPath.fromAbsolutePath("/lib/auram_present.glsl"));
    }

    @ModifyVariable(method = "<init>(Ljava/nio/file/Path;Ljava/util/Map;Lcom/google/common/collect/ImmutableList;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static ImmutableList<StringPair> auramflow$export(ImmutableList<StringPair> macros) {
        if (!Display.available() || macros.stream().anyMatch(pair -> pair.key().equals("AURAM_FLOW_V1"))) return macros;
        return ImmutableList.<StringPair>builder().addAll(macros).add(new StringPair("AURAM_FLOW_V1", "1"))
                .add(new StringPair("AURAM_FLOW_WEATHER", "1"))
                .add(new StringPair("AURAM_FLOW_CLEAN_V1", "1"))
                .add(new StringPair("AURAM_FLOW_CAMERA_V1", "1"))
                .add(new StringPair("AURAM_FLOW_POST_V1", "1")).build();
    }
}
