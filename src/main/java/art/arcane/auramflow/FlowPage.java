package art.arcane.auramflow;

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

final class FlowPage implements OptionStorage<Settings> {
    private final Settings draft = Settings.current().copy();

    static void register(OptionGUIConstructionEvent event) {
        event.addPage(new FlowPage().build());
    }

    private OptionPage build() {
        OptionGroup stats = OptionGroup.createBuilder()
                .setId(OptionIdentifier.create(AuramFlow.ID, "stats"))
                .add(OptionImpl.createBuilder(Boolean.class, this)
                        .setId(OptionIdentifier.create(AuramFlow.ID, "meter", Boolean.class))
                        .setName(Component.literal("Minimap FPS"))
                        .setTooltip(Component.literal("Count completed swaps. G is generated, R is real. Excludes repeats, not a monitor scanout measurement."))
                        .setBinding((config, value) -> config.meter = value, config -> config.meter)
                        .setControl(TickBoxControl::new).build())
                .add(OptionImpl.createBuilder(Integer.class, this)
                        .setId(OptionIdentifier.create(AuramFlow.ID, "sample", Integer.class))
                        .setName(Component.literal("Sample window"))
                        .setTooltip(Component.literal("Short windows reveal dips sooner. Longer windows steady the minimap readout."))
                        .setBinding((config, value) -> config.sampleMillis = value, config -> config.sampleMillis)
                        .setControl(option -> new SliderControl(option, 250, 3000, 250, value -> Component.literal(value + " ms")))
                        .setEnabledPredicate(() -> draft.meter).build()).build();
        return new OptionPage(OptionIdentifier.create(AuramFlow.ID, "flow"), Component.literal("AuramFlow"), ImmutableList.of(stats));
    }

    @Override public Settings getData() { return draft; }
    @Override public void save() { draft.save(); }
}
