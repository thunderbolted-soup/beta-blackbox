package blackbox.mod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.ScreenScaler;

/** The red square at the top while a demo is being recorded. */
public final class DemoMark extends DrawContext {
    private static final DemoMark PAINT = new DemoMark();

    static void draw(Minecraft mc, long ticks) {
        if (ticks < 0) return;
        String text = Words.get("blackbox.hud.demoMark", time(ticks / 20));
        // in the middle: the right corner belongs to achievements, the left one to F3
        int left = (new ScreenScaler(mc.options, mc.displayWidth, mc.displayHeight).getScaledWidth() - mc.textRenderer.getWidth(text) + 11) / 2;
        PAINT.fill(left - 11, 5, left - 4, 12, 0xFFE02020);
        mc.textRenderer.drawWithShadow(text, left, 5, 0xFFFFFF);
    }

    public static String time(long seconds) {
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }
}
