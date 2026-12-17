package art.arcane.auramflow;

import com.google.common.collect.ImmutableList;
import me.jellysquid.mods.sodium.client.gui.options.Option;
import me.jellysquid.mods.sodium.client.gui.options.OptionGroup;
import me.jellysquid.mods.sodium.client.gui.options.OptionImpl;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import me.jellysquid.mods.sodium.client.gui.options.control.Control;
import me.jellysquid.mods.sodium.client.gui.options.control.ControlElement;
import me.jellysquid.mods.sodium.client.gui.options.control.CyclingControl;
import me.jellysquid.mods.sodium.client.gui.options.control.SliderControl;
import me.jellysquid.mods.sodium.client.gui.options.control.TickBoxControl;
import me.jellysquid.mods.sodium.client.gui.options.storage.OptionStorage;
import me.jellysquid.mods.sodium.client.util.Dim2i;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.network.chat.Component;
import org.embeddedt.embeddium.api.OptionGUIConstructionEvent;
import org.embeddedt.embeddium.client.gui.options.OptionIdentifier;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

final class FlowPage implements OptionStorage<Settings> {
    private Settings draft = Settings.current().copy();
    private final ArrayList<Option<?>> controls = new ArrayList<>();
    private boolean reset, export;
    private static final BooleanSupplier ALWAYS = () -> true;

    static void register(OptionGUIConstructionEvent event) {
        new FlowPage().build(event);
    }

    private <Value> OptionImpl.Builder<Settings, Value> option(Class<Value> type, String key, String name, String tip,
            Function<Settings, Value> get, BiConsumer<Settings, Value> set, BooleanSupplier available) {
        return OptionImpl.createBuilder(type, this).setId(OptionIdentifier.create(AuramFlow.ID, key, type))
                .setName(Component.literal(name)).setTooltip(Component.literal(tip)).setBinding(set, get).setEnabledPredicate(available);
    }

    private <Choice extends Enum<Choice>> Option<Choice> choice(String key, String name, String tip, Class<Choice> type,
            Function<Settings, Choice> get, BiConsumer<Settings, Choice> set, BooleanSupplier available, String... labels) {
        Component[] names = Arrays.stream(labels).map(Component::literal).toArray(Component[]::new);
        return option(type, key, name, tip, get, set, available)
                .setControl(control -> new CyclingControl<>(control, type, names)).build();
    }

    private Option<Boolean> toggle(String key, String name, String tip, Function<Settings, Boolean> get,
                                   BiConsumer<Settings, Boolean> set, BooleanSupplier available) {
        return option(Boolean.class, key, name, tip, get, set, available).setControl(TickBoxControl::new).build();
    }

    private Option<Integer> slider(String key, String name, String tip, int min, int max, String unit,
                                   Function<Settings, Integer> get, BiConsumer<Settings, Integer> set, BooleanSupplier available) {
        return option(Integer.class, key, name, tip, get, set, available)
                .setControl(control -> new SliderControl(control, min, max, key.equals("sample") ? 250 : 1,
                        value -> Component.literal(value + unit))).build();
    }

    private Option<Integer> readout(String key, String name, String tip, Supplier<String> text) {
        return option(Integer.class, key, name, tip, config -> 0, (config, value) -> {}, ALWAYS)
                .setControl(control -> new Readout(control, text)).build();
    }

    private record Readout(Option<Integer> option, Supplier<String> text) implements Control<Integer> {
        @Override public Option<Integer> getOption() { return option; }
        @Override public int getMaxWidth() { return 94; }

        @Override public ControlElement<Integer> createElement(Dim2i bounds) {
            return new ControlElement<>(option, bounds) {
                @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
                    hovered = dim.containsCursor(mouseX, mouseY);
                    drawRect(graphics, dim.x(), dim.y(), dim.getLimitX(), dim.getLimitY(), hovered ? 0xe0000000 : 0x90000000);
                    String value = text.get();
                    drawString(graphics, option.getName(), dim.x() + 6, dim.getCenterY() - 4, 0xffdddddd);
                    drawString(graphics, value, dim.getLimitX() - font.width(value) - 6, dim.getCenterY() - 4, 0xffa2e5ce);
                }

                @Override public void setFocused(boolean active) { focused = active; }
                @Override public boolean isFocused() { return focused; }
                @Override public NarrationPriority narrationPriority() { return focused ? NarrationPriority.FOCUSED : NarrationPriority.NONE; }
                @Override public void updateNarration(NarrationElementOutput output) {
                    output.add(NarratedElementType.TITLE, option.getName().copy().append(": " + text.get()));
                }
            };
        }
    }

    private OptionGroup group(String key, Option<?>... rows) {
        var group = OptionGroup.createBuilder().setId(OptionIdentifier.create(AuramFlow.ID, key));
        for (var row : rows) {
            controls.add(row);
            group.add(row);
        }
        return group.build();
    }

    private void page(OptionGUIConstructionEvent event, String key, String name, OptionGroup... groups) {
        event.addPage(new OptionPage(OptionIdentifier.create(AuramFlow.ID, key), Component.literal(name), ImmutableList.copyOf(groups)));
    }

    private void build(OptionGUIConstructionEvent event) {
        var enabled = toggle("enabled", "Frame generation", "Keep filling refreshes even when the picture is still. Turning this off saves GPU power. Mouse polling and simulation stay at their original rates.",
                config -> config.enabled, (config, value) -> config.enabled = value, ALWAYS);
        var nativeOnly = toggle("native_only", "A/B: real only", "Compare the scene without generation. Clear this and Apply to resume with the same settings.",
                config -> config.nativeOnly, (config, value) -> config.nativeOnly = value, enabled::getValue);
        BooleanSupplier on = () -> enabled.getValue() && !nativeOnly.getValue();
        var meter = toggle("meter", "Minimap FPS", "G = generated, R = real, H = held world image. When holds appear, /s shows all window swaps including holds. FPS counts only G + R.",
                config -> config.meter, (config, value) -> config.meter = value, ALWAYS);
        page(event, "flow", "Overview", group("general", enabled,
                choice("preset", "Preset", "All presets aim for the same FPS. Performance draws simpler frames. Quality waits for more detail. Balanced does a bit of both. Low latency shows new turns sooner.", Settings.Preset.class,
                        config -> config.preset, (config, value) -> config.preset = value, ALWAYS, "Balanced", "Low latency", "Quality", "Performance", "Custom"),
                option(Integer.class, "target", "Target FPS", "Display Hz follows your monitor. Drag right for a fixed target. Minecraft's FPS limit controls real frames. VSync caps the total at your refresh rate.",
                        config -> config.target == 0 ? 20 : config.target, (config, value) -> config.target = value == 20 ? 0 : value, on)
                        .setControl(control -> new SliderControl(control, 20, 600, 10,
                                value -> Component.literal(value == 20 ? "Display Hz" : value + " FPS"))).build(), nativeOnly, meter),
                group("session", readout("status", "Effective", "Shows the current mode and target. Lite uses a cheaper picture to keep up. Rotation means depth is unavailable or off.", FrameMeter.INSTANCE::status),
                        toggle("reset", "Restore defaults", "Apply to reset every page, including stored Custom tuning and meter position. Undo cancels this request.",
                                config -> false, (config, value) -> reset = value, ALWAYS)));

        var mode = choice("mode", "Camera timing", "Predict reacts immediately but can overshoot a turn. Blend waits for the next render before predicting. Auto waits up to one refresh. All three fill longer gaps.", Settings.Mode.class,
                config -> config.mode, (config, value) -> config.mode = value, on, "Auto", "Predict", "Blend");
        var depth = toggle("depth", "Use scene depth", "Use AuramBliss motion and depth for parallax. Turn off for a rotation-only comparison. Requires AuramBliss TAA.",
                config -> config.depth, (config, value) -> config.depth = value, on);
        BooleanSupplier scene = () -> on.getAsBoolean() && depth.getValue();
        var objects = toggle("objects", "Object motion", "Estimate local motion on moving geometry. Disable to compare camera reprojection alone.",
                config -> config.objects, (config, value) -> config.objects = value, scene);
        BooleanSupplier search = () -> scene.getAsBoolean() && objects.getValue();
        page(event, "motion", "Motion", group("camera_motion", mode,
                slider("clamp", "Travel limit", "Clamp camera displacement in display pixels to keep fast turns from exposing wide borders.", 4, 256, " px",
                        config -> config.maxMotion, (config, value) -> config.maxMotion = value, on),
                slider("camera", "Camera strength", "100% follows the camera. Smaller values favor stability and can make the next real frame jump.", 0, 125, "%",
                        config -> config.camera, (config, value) -> config.camera = value, on), depth),
                group("matching", objects,
                        toggle("structures", "Moving blocks", "Search terrain with unexpected depth changes too. This may catch moving structures but costs more at edges.",
                                config -> config.structures, (config, value) -> config.structures = value, search),
                        slider("spacing", "Sample spacing", "Distance between search points. Smaller values track finer details and use more GPU time.", 3, 12, " px",
                                config -> config.spacing, (config, value) -> config.spacing = value, search),
                        slider("radius", "Search radius", "Look farther for fast objects. Large searches may confuse similar surfaces.", 2, 32, " px",
                                config -> config.radius, (config, value) -> config.radius = value, search),
                        slider("passes", "Search steps", "More steps refine a match at extra GPU cost.", 1, 3, "",
                                config -> config.passes, (config, value) -> config.passes = value, search),
                        slider("strength", "Object strength", "Adjust motion left after accounting for the camera. Lower to reduce trails.", 0, 125, "%",
                                config -> config.objectStrength, (config, value) -> config.objectStrength = value, search),
                        slider("confidence", "Min confidence", "Raise to keep fewer, stronger matches. Lower to follow more objects at the risk of false motion.", 10, 100, "%",
                                config -> config.confidence, (config, value) -> config.confidence = value, search)));

        BooleanSupplier blend = () -> scene.getAsBoolean() && mode.getValue() != Settings.Mode.PREDICT;
        page(event, "surfaces", "Surfaces", group("edges",
                slider("tolerance", "Depth tolerance", "Relative depth difference allowed at a match. Lower values reject more background across silhouettes.", 1, 50, "%",
                        config -> config.depthTolerance, (config, value) -> config.depthTolerance = value, scene),
                slider("edge", "Edge reach", "Extend the repair search around uncertain edges. Too much can widen thin objects.", 0, 5, " px",
                        config -> config.edge, (config, value) -> config.edge = value, scene),
                slider("repair", "Hole repair", "Trust nearby background where motion reveals a gap. Zero keeps the source pixel instead of searching.", 0, 100, "%",
                        config -> config.repair, (config, value) -> config.repair = value, scene),
                slider("history", "History weight", "Use more of the older frame when color, depth and material agree. Reduce if trails appear.", 0, 100, "%",
                        config -> config.history, (config, value) -> config.history = value, blend)),
                group("protection",
                        toggle("reactive", "Hold fire animation", "Use fresh fire and emissive colors instead of blending old animation. Object search always excludes these pixels.",
                                config -> config.reactive, (config, value) -> config.reactive = value, on),
                        slider("transparency", "Glass and water", "Higher protection favors rotation over uncertain depth motion through transparent surfaces.", 0, 100, "%",
                                config -> config.transparency, (config, value) -> config.transparency = value, scene),
                        slider("particles", "Particle protection", "Favor rotation over depth for particles. Raise if sparks streak during strafing.", 0, 100, "%",
                                config -> config.particles, (config, value) -> config.particles = value, scene),
                        toggle("hands", "Hand motion", "Smooth first-person swings and held items separately from the camera. Turn off to keep the latest real pose.",
                                config -> config.hands, (config, value) -> config.hands = value, on),
                        toggle("distant", "Voxy depth", "Use distant terrain depth for translation. Turn off if the terrain seam swims.",
                                config -> config.distant, (config, value) -> config.distant = value, scene),
                        toggle("portals", "Portal motion", "Follow the view through linked Optics portals. New or changing links keep real pixels. Turn off to hold all portal views.",
                                config -> config.portals, (config, value) -> config.portals = value, on)));

        var minimap = toggle("minimap", "Rotate minimap", "Rotate the FTB map between renders. Fixed labels and the FPS row stay sharp. North-locked maps do not spin.",
                config -> config.minimap, (config, value) -> config.minimap = value, on);
        var menus = toggle("menus", "Menu fades", "Update Auram's menu transition between renders without repeating input or drawing controls twice.",
                config -> config.menus, (config, value) -> config.menus = value, on);
        var book = toggle("book", "Book motion", "Follow Adapt's book position, zoom and fade. Text and hover changes use the latest content.",
                config -> config.book, (config, value) -> config.book = value, on);
        BooleanSupplier map = () -> on.getAsBoolean() && minimap.getValue();
        page(event, "hud", "HUD", group("animations", minimap,
                slider("map_strength", "Map strength", "Lower if the map overshoots when turning. Zero holds the last pose.", 0, 125, "%",
                        config -> config.mapStrength, (config, value) -> config.mapStrength = value, map),
                slider("map_clamp", "Map turn limit", "Largest extra turn per map update. Smaller angles keep icons steadier on fast spins.", 1, 20, "°",
                        config -> config.mapClamp, (config, value) -> config.mapClamp = value, map), menus, book,
                slider("gui_strength", "Transition strength", "Scale intermediate menu and book motion. Zero disables these layer captures.", 0, 125, "%",
                        config -> config.guiStrength, (config, value) -> config.guiStrength = value, () -> on.getAsBoolean() && (menus.getValue() || book.getValue()))),
                group("stats",
                        choice("format", "FPS format", "Split shows output, generated, real and any holds. Detailed adds GPU tier. Compact shows G/R. Total shows G + R only.", Settings.Format.class,
                                config -> config.format, (config, value) -> config.format = value, meter::getValue, "Split", "Compact", "Total", "Detailed"),
                        choice("anchor", "FPS anchor", "Center on the original FPS position or extend the text to its left or right.", Settings.Anchor.class,
                                config -> config.anchor, (config, value) -> config.anchor = value, meter::getValue, "Center", "Left", "Right"),
                        slider("offset_x", "Horizontal offset", "Move the FPS row right with positive values.", -120, 120, " px",
                                config -> config.offsetX, (config, value) -> config.offsetX = value, meter::getValue),
                        slider("offset_y", "Vertical offset", "Move the FPS row down with positive values.", -80, 80, " px",
                                config -> config.offsetY, (config, value) -> config.offsetY = value, meter::getValue),
                        slider("scale", "FPS scale", "Adjust the readout independently of the map.", 50, 150, "%",
                                config -> config.scale, (config, value) -> config.scale = value, meter::getValue),
                        slider("sample", "Sample window", "Short windows show dips sooner. Longer windows steady the numbers.", 250, 3000, " ms",
                                config -> config.sampleMillis, (config, value) -> config.sampleMillis = value, meter::getValue)));

        page(event, "diagnostics", "Diagnostics", group("inspect",
                choice("debug", "Inspect", "Visualize the shader inputs and the HUD mask. Diagnostic redraws do not count as G. Choose Normal to restore the game.", Settings.Debug.class,
                        config -> config.debug, (config, value) -> config.debug = value, on, "Normal", "Depth", "Motion", "Confidence", "Materials", "Layers", "Object flow"),
                readout("cost", "Last GPU sample", "Time for the latest completed synthesis query, not total frame time. Unavailable on some drivers.", () -> {
                    long micros = FrameMeter.INSTANCE.gpuNanos() / 1000;
                    return micros == 0 ? "No sample" : micros + " µs";
                })), group("feedback",
                toggle("export", "Record 10 seconds", "Apply, return to play and repeat the motion. Saves hardware, settings and swap timings to logs/auramflow-*.json. No images or text.",
                        config -> false, (config, value) -> export = value, () -> Feedback.active() == null),
                readout("file", "Timing capture", "Completed captures stay in the instance logs directory. Include the JSON with your feedback.", Feedback::message)));
    }

    @Override public Settings getData() { return draft; }

    @Override public void save() {
        draft = reset ? new Settings() : draft.resolve(Settings.current());
        draft.save();
        if (export) Feedback.start();
        reset = export = false;
        controls.forEach(Option::reset);
    }
}
