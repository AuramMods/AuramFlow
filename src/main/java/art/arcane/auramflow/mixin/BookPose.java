package art.arcane.auramflow.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "art.arcane.auram.client.menu.AdaptBookAnimation$Frame", remap = false)
public interface BookPose {
    @Accessor("x") float auramflow$left();
    @Accessor("y") float auramflow$top();
    @Accessor("scale") float auramflow$scale();
    @Accessor("opacity") float auramflow$opacity();
}
