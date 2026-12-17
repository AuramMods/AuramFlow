package art.arcane.auramflow;

import com.mojang.logging.LogUtils;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.embeddedt.embeddium.api.OptionGUIConstructionEvent;
import org.slf4j.Logger;

@Mod(AuramFlow.ID)
public final class AuramFlow {
    public static final String ID = "auramflow";
    public static final Logger LOG = LogUtils.getLogger();

    @Mod.EventBusSubscriber(modid = ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Client {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                OptionGUIConstructionEvent.BUS.addListener(FlowPage::register);
                LOG.info("AuramFlow: registered Embeddium page, minimap meter={}", Settings.current().meter);
            });
        }
    }
}
