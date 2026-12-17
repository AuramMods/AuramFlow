package art.arcane.flowreplay;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.lang.reflect.Method;

final class BookFixture {
    private static final String MENU = "art.arcane.auram.client.menu.";
    private final Object layer, anchor;
    private final Method draw, opening, close;
    private final long start;

    BookFixture(int width, int height) throws ReflectiveOperationException {
        var animation = Class.forName(MENU + "AdaptBookAnimation");
        var origin = Class.forName(MENU + "AdaptBookAnimation$Anchor");
        var frame = Class.forName(MENU + "AdaptBookAnimation$Frame");
        var renderer = Class.forName(MENU + "AdaptBookLayer");
        var constructor = origin.getDeclaredConstructor(double.class, double.class, double.class);
        constructor.setAccessible(true);
        anchor = constructor.newInstance(width * .3, height * .7, 16d);
        layer = renderer.getDeclaredConstructor().newInstance();
        opening = animation.getDeclaredMethod("opening", origin, int.class, int.class, int.class, long.class);
        draw = renderer.getDeclaredMethod("draw", GuiGraphics.class, frame, Runnable.class);
        close = renderer.getDeclaredMethod("close");
        opening.setAccessible(true);
        draw.setAccessible(true);
        close.setAccessible(true);
        start = System.nanoTime();
    }

    boolean render(GuiGraphics graphics) {
        try {
            long elapsed = System.nanoTime() - start;
            if (elapsed > 1_500_000_000L) {
                close.invoke(layer);
                return false;
            }
            int width = graphics.guiWidth(), height = graphics.guiHeight();
            var frame = opening.invoke(null, anchor, width, 30, height, elapsed % 500_000_000L);
            draw.invoke(layer, graphics, frame, (Runnable)() -> {
                graphics.fill(50, 0, width - 50, height - 30, 0xff512930);
                graphics.fill(55, 5, width - 55, height - 35, 0xfff7d49f);
                graphics.drawString(Minecraft.getInstance().font, "AuramFlow • Book motion", 68, 62, 0xff231e21, false);
            });
            return true;
        } catch (ReflectiveOperationException failure) {
            failure.printStackTrace();
            return false;
        }
    }
}
