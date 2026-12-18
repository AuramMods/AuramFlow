package art.arcane.auramflow;

import com.google.common.collect.ImmutableList;
import me.jellysquid.mods.sodium.client.gui.options.OptionGroup;
import me.jellysquid.mods.sodium.client.gui.options.OptionImpl;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import me.jellysquid.mods.sodium.client.gui.options.control.TickBoxControl;
import me.jellysquid.mods.sodium.client.gui.options.storage.OptionStorage;
import net.minecraft.network.chat.Component;
import org.embeddedt.embeddium.api.OptionGUIConstructionEvent;
import org.embeddedt.embeddium.client.gui.options.OptionIdentifier;

final class FlowPage implements OptionStorage<FlowPage> {
    private boolean enabled = Settings.current().enabled;

    static void register(OptionGUIConstructionEvent event) {
        var toggle = OptionImpl.createBuilder(Boolean.class, new FlowPage())
                .setId(OptionIdentifier.create(AuramFlow.ID, "enabled", Boolean.class))
                .setName(Component.literal("Frame generation"))
                .setTooltip(Component.literal("Add frames between Minecraft renders to match your display’s refresh rate. Turn off to show only Minecraft renders."))
                .setBinding((page, value) -> page.enabled = value, page -> page.enabled)
                .setControl(TickBoxControl::new).build();
        var group = OptionGroup.createBuilder().setId(OptionIdentifier.create(AuramFlow.ID, "general"))
                .add(toggle).build();
        event.addPage(new OptionPage(OptionIdentifier.create(AuramFlow.ID, "flow"),
                Component.literal("AuramFlow"), ImmutableList.of(group)));
    }

    @Override public FlowPage getData() { return this; }
    @Override public void save() { new Settings(enabled).save(); }
}
