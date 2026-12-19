package art.arcane.flowreplay;

import me.jellysquid.mods.sodium.client.gui.SodiumOptionsGUI;
import me.jellysquid.mods.sodium.client.gui.options.Option;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.embeddedt.embeddium.api.OptionGUIConstructionEvent;
import org.embeddedt.embeddium.gui.EmbeddiumVideoOptionsScreen;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

@Mod("flowreplay")
public final class Replay {
    private final Path request = Path.of("flow-command");
    private final Experiments experiments = new Experiments();
    private long next;
    private long period, deadline;
    private int minimumRate, maximumRate;
    private float yawSpeed, strafe;
    private long panStart;
    private float panOrigin;
    private boolean movingCow;
    private boolean tooltip;
    private boolean coverage;
    private BookFixture book;
    private long animateAt;
    private String capture;
    private String screenshot;
    private int rendered;

    public Replay() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::render);
        MinecraftForge.EVENT_BUS.addListener(this::overlay);
    }

    private void overlay(net.minecraftforge.client.event.RenderGuiEvent.Post event) {
        if (coverage) {
            var hud = event.getGuiGraphics();
            int left = hud.guiWidth() / 4;
            int top = hud.guiHeight() / 8;
            hud.fill(left, top, left * 2, top * 2, 0x80ff0000);
            hud.fill(left * 2, top, left * 3, top * 2, 0xff00ff00);
            hud.fill(left + left / 2, top, left * 2, top * 2, 0x8000ff00);
            hud.flush();
        }
        if (book != null && !book.render(event.getGuiGraphics())) book = null;
        if (!tooltip) return;
        var game = Minecraft.getInstance();
        var graphics = event.getGuiGraphics();
        graphics.renderTooltip(game.font, Component.literal((rendered / 4) % 2 == 0 ? "§eGold ingot × 17" : "§bIce"),
                graphics.guiWidth() / 2 + 8, graphics.guiHeight() / 2 + 12);
    }

    private void render(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END && screenshot != null) {
            var game = Minecraft.getInstance();
            Recorder.arm("any" + screenshot, game.getWindow().getWidth(), game.getWindow().getHeight());
            net.minecraft.client.Screenshot.grab(game.gameDirectory, screenshot + ".png", game.getMainRenderTarget(),
                    message -> System.out.println("FLOW_SCREENSHOT " + message.getString()));
            screenshot = null;
        }
        if (event.phase == TickEvent.Phase.END && movingCow) {
            var game = Minecraft.getInstance();
            var camera = game.gameRenderer.getMainCamera();
            if (game.player != null) Recorder.camera(game.player.getYRot(), game.player.getXRot(), camera.getYRot(), camera.getXRot(), camera.getPosition());
        }
        if (event.phase != TickEvent.Phase.START) return;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        rendered++;
        if (capture != null && System.nanoTime() >= animateAt) {
            var window = Minecraft.getInstance().getWindow();
            Recorder.arm(capture, window.getWidth(), window.getHeight());
            capture = null;
        }
        if (maximumRate > minimumRate) {
            double wave = .5 + .5 * Math.sin(System.nanoTime() / 350_000_000d);
            period = Math.round(1_000_000_000d / (minimumRate + (maximumRate - minimumRate) * wave));
        }
        if (period > 0) {
            long now = System.nanoTime();
            while (deadline > now && !Thread.currentThread().isInterrupted()) {
                LockSupport.parkNanos(deadline - now);
                now = System.nanoTime();
            }
            deadline = Math.max(deadline + period, System.nanoTime() + period / 2);
        }
        if (yawSpeed != 0) {
            player.setYRot(panStart == 0 ? player.getYRot() + yawSpeed : panOrigin + (System.nanoTime() - panStart) * 1e-9f * yawSpeed);
            player.yRotO = player.getYRot();
        }
        if (strafe != 0) {
            player.setPos(player.getX() + strafe, player.getY(), player.getZ());
            player.xo = player.getX();
            player.xOld = player.getX();
            if (Math.abs(player.getX() - 3.5) > 4) strafe = -strafe;
        }
        if (movingCow) {
            for (var entity : Minecraft.getInstance().level.entitiesForRendering()) {
                if (entity instanceof net.minecraft.world.entity.animal.Cow) {
                    double east = 3.5 + Math.sin(System.nanoTime() / 650_000_000d) * 3.2;
                    entity.setPos(east, 123, -13);
                    entity.xo = east;
                    entity.xOld = east - 0.1;
                }
            }
        }
    }

    private void flick(Minecraft game, double pixels, String label) {
        MouseHandler mouse = game.mouseHandler;
        boolean grabbed = mouse.isMouseGrabbed();
        float initial = game.player.getYRot();
        if (!label.equals("none")) Recorder.arm(label, game.getWindow().getWidth(), game.getWindow().getHeight());
        try {
            ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mouse, true, "f_91520_");
            ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mouse, pixels, "f_91516_");
            long start = System.nanoTime();
            mouse.turnPlayer();
            System.out.println("FLOW_FLICK start=" + start + " yaw=" + initial + " to=" + game.player.getYRot()
                    + " processed=" + System.nanoTime() + " label=" + label);
            long resume = start + 85_000_000L;
            long now = System.nanoTime();
            while (now < resume && !Thread.currentThread().isInterrupted()) {
                LockSupport.parkNanos(resume - now);
                now = System.nanoTime();
            }
            System.out.println("FLOW_FLICK resume=" + System.nanoTime());
        } finally {
            ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mouse, grabbed, "f_91520_");
        }
    }

    private static void windowEvent(long window, String event) {
        switch (event) {
            case "focus", "blur" -> {
                var callback = GLFW.glfwSetWindowFocusCallback(window, null);
                GLFW.glfwSetWindowFocusCallback(window, callback);
                callback.invoke(window, event.equals("focus"));
            }
            case "leave", "enter" -> {
                var callback = GLFW.glfwSetCursorEnterCallback(window, null);
                GLFW.glfwSetCursorEnterCallback(window, callback);
                callback.invoke(window, event.equals("enter"));
            }
            case "minimize", "restore" -> {
                var callback = GLFW.glfwSetWindowIconifyCallback(window, null);
                GLFW.glfwSetWindowIconifyCallback(window, callback);
                callback.invoke(window, event.equals("minimize"));
            }
            default -> throw new IllegalArgumentException(event);
        }
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || System.nanoTime() < next) return;
        next = System.nanoTime() + 100_000_000L;
        Minecraft game = Minecraft.getInstance();
        if (game.level == null || !Files.isRegularFile(request)) return;
        try {
            String command = Files.readString(request).strip();
            Files.delete(request);
            if (command.startsWith("sweep ") || command.startsWith("pan ")) {
                String[] arguments = command.split(" ");
                String[] rates = arguments[1].split(":");
                minimumRate = Integer.parseInt(rates[0]);
                maximumRate = Integer.parseInt(rates[rates.length - 1]);
                period = minimumRate == 0 ? 0 : 1_000_000_000L / minimumRate;
                yawSpeed = Float.parseFloat(arguments[2]);
                strafe = arguments.length == 5 ? Float.parseFloat(arguments[4]) : 0;
                deadline = 0;
                panOrigin = Float.parseFloat(arguments[3]);
                panStart = command.startsWith("pan ") ? System.nanoTime() : 0;
                game.player.setYRot(panOrigin);
                game.player.yRotO = game.player.getYRot();
            } else if (command.startsWith("fov ")) {
                game.options.fov().set(Integer.parseInt(command.substring(4)));
                System.out.println("FLOW_FOV " + game.options.fov().get());
            } else if (command.startsWith("flick ")) {
                String[] arguments = command.split(" ");
                flick(game, Double.parseDouble(arguments[1]), arguments.length > 2 ? arguments[2] : "anyflick");
            } else if (command.startsWith("swing ")) {
                String[] arguments = command.split(" ");
                game.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                capture = arguments[1];
                animateAt = System.nanoTime() + (arguments.length > 2 ? Long.parseLong(arguments[2]) : 55) * 1_000_000L;
            } else if (command.startsWith("debris ")) {
                String[] arguments = command.split(" ");
                if (arguments.length > 3 && arguments[3].equals("crack")) {
                    if (!(game.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit)
                            || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK)
                        throw new IllegalStateException("Aim at a block before testing digging");
                    game.particleEngine.crack(hit.getBlockPos(), hit.getDirection());
                } else {
                    var camera = game.gameRenderer.getMainCamera();
                    var point = camera.getPosition().add(game.player.getLookAngle().scale(3));
                    game.particleEngine.destroy(net.minecraft.core.BlockPos.containing(point),
                            net.minecraft.world.level.block.Blocks.RED_CONCRETE.defaultBlockState());
                }
                capture = arguments[1];
                animateAt = System.nanoTime() + Long.parseLong(arguments[2]) * 1_000_000L;
            } else if (command.startsWith("freeze ")) {
                Recorder.freeze(Boolean.parseBoolean(command.substring(7)));
            } else if (command.startsWith("cow ")) {
                movingCow = Boolean.parseBoolean(command.substring(4));
            } else if (command.startsWith("coverage ")) {
                coverage = Boolean.parseBoolean(command.substring(9));
            } else if (command.startsWith("tooltip ")) {
                tooltip = Boolean.parseBoolean(command.substring(8));
            } else if (command.equals("book")) {
                book = new BookFixture(game.getWindow().getGuiScaledWidth(), game.getWindow().getGuiScaledHeight());
                capture = "uibook";
                animateAt = System.nanoTime() + 525_000_000L;
            } else if (command.equals("pause") || command.equals("unpause")) {
                game.setScreen(command.equals("pause") ? new net.minecraft.client.gui.screens.PauseScreen(true) : null);
                capture = "ui" + command;
                animateAt = System.nanoTime() + 65_000_000;
            } else if (command.startsWith("vsync ")) {
                boolean enabled = Boolean.parseBoolean(command.substring(6));
                game.options.enableVsync().set(enabled);
                game.getWindow().updateVsync(enabled);
            } else if (command.startsWith("cap ")) {
                game.getWindow().setFramerateLimit(Integer.parseInt(command.substring(4)));
            } else if (command.startsWith("resize ")) {
                String[] arguments = command.split(" ");
                org.lwjgl.glfw.GLFW.glfwSetWindowSize(game.getWindow().getWindow(), Integer.parseInt(arguments[1]), Integer.parseInt(arguments[2]));
            } else if (command.startsWith("screenshot ")) {
                screenshot = command.substring(11);
            } else if (command.startsWith("dump ")) {
                Recorder.arm(command.substring(5), game.getWindow().getWidth(), game.getWindow().getHeight());
            } else if (command.equals("quit")) {
                game.stop();
            } else if (command.startsWith("window ")) {
                long now = System.nanoTime();
                System.out.println("FLOW_WINDOW " + command.substring(7) + " now=" + now + " previous="
                        + art.arcane.auramflow.FrameMeter.INSTANCE.rates(now).label());
                windowEvent(game.getWindow().getWindow(), command.substring(7));
            } else if (command.equals("focus")) {
                game.setWindowActive(true);
            } else if (command.equals("blur")) {
                game.setWindowActive(false);
            } else if (command.equals("open") || command.startsWith("open ")) {
                var selection = EmbeddiumVideoOptionsScreen.class.getDeclaredField("tabFrameSelectedTab");
                selection.setAccessible(true);
                ((AtomicReference<Component>)selection.get(null)).set(Component.literal(command.equals("open") ? "Frame Gen" : command.substring(5)));
                var monitor = game.getWindow().findBestMonitor();
                if (monitor != null && monitor.getModeCount() > 0) {
                    game.setScreen(new SodiumOptionsGUI(null));
                } else {
                    System.out.println("FLOW_QA No fullscreen modes, omitting vanilla pages");
                    var pages = new ArrayList<OptionPage>();
                    OptionGUIConstructionEvent.BUS.post(new OptionGUIConstructionEvent(pages));
                    game.setScreen(new EmbeddiumVideoOptionsScreen(null, pages));
                }
            } else if (command.equals("close")) {
                experiments.clear();
                game.setScreen(null);
            } else if (command.equals("apply") || command.equals("undo")) {
                var method = game.screen.getClass().getDeclaredMethod(command + "Changes");
                method.setAccessible(true);
                method.invoke(game.screen);
                if (command.equals("apply")) experiments.apply();
                experiments.clear();
            } else {
                var field = game.screen.getClass().getDeclaredField("pages");
                field.setAccessible(true);
                var pages = (List<OptionPage>)field.get(game.screen);
                var options = pages.stream().filter(item -> item.getId().getModId().equals("auramflow"))
                        .flatMap(page -> page.getOptions().stream()).toList();
                boolean compact = options.stream().anyMatch(option -> option.getId().getPath().equals("enabled"))
                        && options.stream().noneMatch(option -> option.getId().getPath().equals("native_only"));
                String edit = compact && command.startsWith("native_only=")
                        ? "enabled=" + !Boolean.parseBoolean(command.substring(12)) : command;
                boolean matched = command.equals("list");
                for (Option option : options) {
                    String key = option.getId().getPath();
                    if (edit.startsWith(key + "=")) {
                        matched = true;
                        String value = edit.substring(key.length() + 1);
                        Object old = option.getValue();
                        if (old instanceof Boolean) option.setValue(Boolean.valueOf(value));
                        else if (old instanceof Integer) option.setValue(Integer.valueOf(value));
                        else if (old instanceof Enum choice) option.setValue(Enum.valueOf(choice.getDeclaringClass(), value));
                    }
                    System.out.println("FLOW_OPTION " + key + "=" + option.getValue() + " dirty=" + option.hasChanged());
                }
                if (!matched && compact) experiments.stage(command);
                else if (!matched) throw new IllegalArgumentException("No option: " + command);
            }
            var meter = art.arcane.auramflow.FrameMeter.INSTANCE;
            System.out.println("FLOW_OK " + command + " tier=" + meter.tier() + " gpu=" + meter.gpuNanos() + " state=" + meter.status()
                    + " id=" + meter.produced() + " screen=" + game.screen);
        } catch (Exception failure) {
            System.err.println("FLOW_FAIL " + failure);
            failure.printStackTrace();
        }
    }
}
