package art.arcane.auramflow;

import art.arcane.auramflow.display.Display;
import com.google.common.collect.ImmutableList;
import me.jellysquid.mods.sodium.client.gui.options.OptionGroup;
import me.jellysquid.mods.sodium.client.gui.options.OptionImpl;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import me.jellysquid.mods.sodium.client.gui.options.control.SliderControl;
import me.jellysquid.mods.sodium.client.gui.options.control.TickBoxControl;
import me.jellysquid.mods.sodium.client.gui.options.storage.OptionStorage;
import net.minecraft.network.chat.Component;
import org.embeddedt.embeddium.api.OptionGUIConstructionEvent;
import org.embeddedt.embeddium.client.gui.options.OptionIdentifier;

final class FlowPage implements OptionStorage<FlowPage> {
    private boolean enabled = Settings.current().enabled;
    private int maxLatencyMs = Settings.current().maxLatencyMs;
    private boolean commandThread = Settings.current().commandThread;

    static void register(OptionGUIConstructionEvent event) {
        var storage = new FlowPage();
        var toggle = OptionImpl.createBuilder(Boolean.class, storage)
                .setId(OptionIdentifier.create(AuramFlow.ID, "enabled", Boolean.class))
                .setName(Component.literal("Frame generation"))
                .setTooltip(Component.literal("Add frames between Minecraft renders to match your display’s refresh rate. Turn off to show only Minecraft renders."))
                .setBinding((page, value) -> page.enabled = value, page -> page.enabled)
                .setControl(TickBoxControl::new).build();
        var latency = OptionImpl.createBuilder(Integer.class, storage)
                .setId(OptionIdentifier.create(AuramFlow.ID, "max_latency", Integer.class))
                .setName(Component.literal("Maximum added latency"))
                .setTooltip(Component.literal("How long Flow can spend smoothing each new render. Lower values catch up sooner but can look choppier. 0 ms shows the latest ready render. This does not limit Minecraft or display latency."))
                .setBinding((page, value) -> page.maxLatencyMs = value, page -> page.maxLatencyMs)
                .setControl(option -> new SliderControl(option, 0, Settings.MAX_LATENCY_MS, 1,
                        value -> Component.literal(value + " ms"))).build();
        var group = OptionGroup.createBuilder().setId(OptionIdentifier.create(AuramFlow.ID, "general"))
                .add(toggle).add(latency);
        if (Display.hasCommandThread()) group.add(OptionImpl.createBuilder(Boolean.class, storage)
                .setId(OptionIdentifier.create(AuramFlow.ID, "command_thread", Boolean.class))
                .setName(Component.literal("Render on two threads"))
                .setTooltip(Component.literal("Move Apple’s graphics driver work to a second CPU core while frame generation is on. Turn off if you see flickering or missing objects."))
                .setBinding((page, value) -> page.commandThread = value, page -> page.commandThread)
                .setControl(TickBoxControl::new).build());
        event.addPage(new OptionPage(OptionIdentifier.create(AuramFlow.ID, "flow"),
                Component.literal("Frame Gen"), ImmutableList.of(group.build())));
    }

    @Override public FlowPage getData() { return this; }
    @Override public void save() { new Settings(enabled, maxLatencyMs, commandThread).save(); }
}
