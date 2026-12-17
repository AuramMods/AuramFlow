package art.arcane.flowreplay;

import me.jellysquid.mods.sodium.client.gui.SodiumOptionsGUI;
import me.jellysquid.mods.sodium.client.gui.options.Option;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.embeddedt.embeddium.api.OptionGUIConstructionEvent;
import org.embeddedt.embeddium.gui.EmbeddiumVideoOptionsScreen;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

@Mod("flowreplay")
public final class Replay {
    private final Path request = Path.of("flow-command");
    private long next;

    public Replay() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || System.nanoTime() < next) return;
        next = System.nanoTime() + 100_000_000L;
        Minecraft game = Minecraft.getInstance();
        if (game.level == null || !Files.isRegularFile(request)) return;
        try {
            String command = Files.readString(request).strip();
            Files.delete(request);
            if (command.equals("open")) {
                var selection = EmbeddiumVideoOptionsScreen.class.getDeclaredField("tabFrameSelectedTab");
                selection.setAccessible(true);
                ((AtomicReference<Component>)selection.get(null)).set(Component.literal("AuramFlow"));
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
                game.setScreen(null);
            } else if (command.equals("apply") || command.equals("undo")) {
                var method = game.screen.getClass().getDeclaredMethod(command + "Changes");
                method.setAccessible(true);
                method.invoke(game.screen);
            } else {
                var field = game.screen.getClass().getDeclaredField("pages");
                field.setAccessible(true);
                var pages = (List<OptionPage>)field.get(game.screen);
                var page = pages.stream().filter(item -> item.getId().getModId().equals("auramflow")).findFirst().orElseThrow();
                for (Option option : page.getOptions()) {
                    String key = option.getId().getPath();
                    if (command.startsWith(key + "=")) {
                        String value = command.substring(key.length() + 1);
                        Object old = option.getValue();
                        if (old instanceof Boolean) option.setValue(Boolean.valueOf(value));
                        else if (old instanceof Integer) option.setValue(Integer.valueOf(value));
                        else if (old instanceof Enum choice) option.setValue(Enum.valueOf(choice.getDeclaringClass(), value));
                    }
                    System.out.println("FLOW_OPTION " + key + "=" + option.getValue() + " dirty=" + option.hasChanged());
                }
            }
            System.out.println("FLOW_OK " + command + " screen=" + game.screen);
        } catch (Exception failure) {
            failure.printStackTrace();
        }
    }
}
