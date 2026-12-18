package art.arcane.auramflow;

import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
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
                LOG.info("AuramFlow: registered Embeddium page, enabled={}", Settings.current().enabled);
            });
        }
    }

    @Mod.EventBusSubscriber(modid = ID, value = Dist.CLIENT)
    public static final class Diagnostics {
        @SubscribeEvent
        public static void register(RegisterClientCommandsEvent event) {
            event.getDispatcher().register(Commands.literal("auramflow").then(Commands.literal("record").executes(context -> {
                Feedback.start();
                context.getSource().sendSuccess(() -> Component.literal("AuramFlow: recording 10 seconds of frame timings to logs/auramflow-*.json"), false);
                return 1;
            })));
        }
    }
}
