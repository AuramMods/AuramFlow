package art.arcane.auramflow.mixin;

import art.arcane.auramflow.display.Display;
import net.minecraftforge.client.loading.ClientModLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = ClientModLoader.class, remap = false)
abstract class ClientModLoaderMixin {
    @ModifyArg(method = "lambda$begin$1", index = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/fml/ModLoader;gatherAndInitializeMods(Lnet/minecraftforge/fml/ModWorkManager$DrivenExecutor;Ljava/util/concurrent/Executor;Ljava/lang/Runnable;)V"))
    private static Runnable auramflow$loadingTick(Runnable tick) {
        return Display.loadingTick(tick);
    }
}
