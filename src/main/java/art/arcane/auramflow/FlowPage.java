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
                        value -> Component.literal(unit.equals("tenths") ? value / 10 + "." + value % 10 + " ms" : value + unit))).build();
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
        var enabled = toggle("enabled", "Frame generation", "Fill gaps between real renders. Mouse polling and simulation stay at their original rates.",
                config -> config.enabled, (config, value) -> config.enabled = value, ALWAYS);
        var nativeOnly = toggle("native_only", "A/B: real only", "Compare the scene without generation. Clear this and Apply to resume with the same settings.",
                config -> config.nativeOnly, (config, value) -> config.nativeOnly = value, enabled::getValue);
        BooleanSupplier on = () -> enabled.getValue() && !nativeOnly.getValue();
        var mode = choice("mode", "Timing", "Auto shortens prediction under load. Predict uses your horizon. Interpolate waits for two renders and can delay the newer one.", Settings.Mode.class,
                config -> config.mode, (config, value) -> config.mode = value, on, "Auto", "Predict", "Interpolate");
        var meter = toggle("meter", "Minimap FPS", "G counts generated world swaps. R counts real swaps. Total excludes repeats. Turn off to restore the original FPS row.",
                config -> config.meter, (config, value) -> config.meter = value, ALWAYS);
        page(event, "flow", "Overview", group("general", enabled,
                choice("preset", "Preset", "Apply to load a preset. Low latency limits fills. Quality buffers real frames. Performance skips object search. Custom restores your last tuning. Manual edits win.", Settings.Preset.class,
                        config -> config.preset, (config, value) -> config.preset = value, ALWAYS, "Balanced", "Low latency", "Quality", "Performance", "Custom"),
                slider("target", "Target FPS", "Maximum assisted rate. Fast real frames pass through. Game and display limits still apply.", 30, 240, " FPS",
                        config -> config.target, (config, value) -> config.target = value, on), mode, nativeOnly, meter),
                group("session", readout("status", "Effective", "Current path and assisted target, or why generation is idle. Lite skips object search and repair. Rotation has no depth. Backoff shows real frames only.", FrameMeter.INSTANCE::status),
                        toggle("reset", "Restore defaults", "Apply to reset every page, including stored Custom tuning and meter position. Undo cancels this request.",
                                config -> false, (config, value) -> reset = value, ALWAYS)));

        var adaptive = toggle("adaptive", "Auto backoff", "Reduce work after late frames or expensive GPU passes, then try full quality again. Leave on for normal play.",
                config -> config.adaptive, (config, value) -> config.adaptive = value, on);
        BooleanSupplier governor = () -> on.getAsBoolean() && adaptive.getValue();
        BooleanSupplier interpolate = () -> on.getAsBoolean() && mode.getValue() == Settings.Mode.INTERPOLATE;
        page(event, "pacing", "Pacing", group("limits",
                toggle("refresh", "Limit to refresh", "Respect the current monitor even with VSync off. VSync and the game cap always take priority.",
                        config -> config.followRefresh, (config, value) -> config.followRefresh = value, on),
                slider("minimum", "Real FPS floor", "Stop below this render rate. Lower values keep fills active during heavy scenes but motion becomes less reliable.", 15, 90, " FPS",
                        config -> config.minimum, (config, value) -> config.minimum = value, on),
                slider("fills", "Fills per gap", "Limit consecutive intermediate frames. Two can cover a 50 FPS source on a 120 Hz screen.", 1, 4, "",
                        config -> config.fills, (config, value) -> config.fills = value, on),
                slider("age", "Max source age", "Reject stale snapshots. Increase for uneven rendering at the cost of more visible prediction errors.", 5, 60, " ms",
                        config -> config.maxAge, (config, value) -> config.maxAge = value, on),
                slider("queue", "Queue budget", "Late real frames trigger backoff. This also limits how long interpolation may hold a real frame.", 2, 50, " ms",
                        config -> config.queueMillis, (config, value) -> config.queueMillis = value, on),
                slider("delay", "Blend delay", "Interpolation trades input response for smoother motion. Allow at least one display interval in both delay and queue budget.", 4, 40, " ms",
                        config -> config.delay, (config, value) -> config.delay = value, interpolate),
                slider("slack", "Safety margin", "Reserve this much source age for drawing a predicted frame. Raise to skip risky fills sooner.", 0, 40, "tenths",
                        config -> config.slack, (config, value) -> config.slack = value, on)),
                group("governor", adaptive,
                        slider("gpu", "GPU budget", "GPU time per sampled synthesis pass. Reduce for more headroom. Without timer queries the queue still detects load.", 2, 80, "tenths",
                                config -> config.gpuTenths, (config, value) -> config.gpuTenths = value, governor),
                        slider("recovery", "Recovery time", "How long to rest under sustained pressure. A longer recovery avoids rapid quality changes.", 100, 3000, " ms",
                                config -> config.recovery, (config, value) -> config.recovery = value, governor)));

        var depth = toggle("depth", "Use scene depth", "Use AuramBliss motion and depth for parallax. Turn off for a rotation-only comparison. Requires AuramBliss TAA.",
                config -> config.depth, (config, value) -> config.depth = value, on);
        BooleanSupplier scene = () -> on.getAsBoolean() && depth.getValue();
        var objects = toggle("objects", "Object motion", "Estimate local motion on moving geometry. Disable to compare camera reprojection alone.",
                config -> config.objects, (config, value) -> config.objects = value, scene);
        BooleanSupplier search = () -> scene.getAsBoolean() && objects.getValue();
        page(event, "motion", "Motion", group("camera_motion",
                slider("horizon", "Prediction limit", "Maximum time to project ahead. Shorter limits reduce overshoot after sudden stops.", 1, 50, " ms",
                        config -> config.horizon, (config, value) -> config.horizon = value, () -> on.getAsBoolean() && !interpolate.getAsBoolean()),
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

        BooleanSupplier blend = () -> scene.getAsBoolean() && interpolate.getAsBoolean();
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
                                config -> config.reactive, (config, value) -> config.reactive = value, blend),
                        slider("transparency", "Glass and water", "Higher protection favors rotation over uncertain depth motion through transparent surfaces.", 0, 100, "%",
                                config -> config.transparency, (config, value) -> config.transparency = value, scene),
                        slider("particles", "Particle protection", "Favor rotation over depth for particles. Raise if sparks streak during strafing.", 0, 100, "%",
                                config -> config.particles, (config, value) -> config.particles = value, scene),
                        toggle("hands", "Hold hands and items", "Keep the latest first-person pixels fixed. Turn off to allow camera rotation on them.",
                                config -> config.hands, (config, value) -> config.hands = value, on),
                        toggle("distant", "Voxy depth", "Use distant terrain depth for translation. Turn off if the terrain seam swims.",
                                config -> config.distant, (config, value) -> config.distant = value, scene),
                        toggle("portals", "Hold portals", "Keep marked portal pixels fixed instead of rotating the view inside them.",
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
                        choice("format", "FPS format", "Split shows total and G/R. Compact shows just G/R. Detailed adds the current load tier.", Settings.Format.class,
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
