package blackbox.mod.screen;

import blackbox.core.Category;
import blackbox.core.Level;
import blackbox.mod.Config;
import blackbox.mod.Words;
import net.minecraft.client.gui.screen.Screen;

/** How much is written about what. It shows what is in force, whatever the mode; a change makes the mode the user's own. */
public final class DetailsPage extends Page {
    private static final Level[] LEVELS = {Level.WARN, Level.INFO, Level.DEBUG, Level.TRACE};
    private static final double[] BLOCKS = {0, 4, 8, 16, 32, 64};

    public DetailsPage(Screen back) {
        super(back, "blackbox.details", "blackbox.details.about");
        for (Category c : Category.values()) {
            rows.add(new Row.Choice("category." + c.id, () -> {
                Level now = Config.levels.disk(c);
                return Words.get("blackbox.level." + now.name().toLowerCase(java.util.Locale.ROOT)) + " (" + now + ")";
            }, by -> Config.choose(c, LEVELS[Math.floorMod(Config.levels.disk(c).ordinal() - Level.WARN.ordinal() + by, LEVELS.length)])));
        }
        rows.add(new Row.Number("traceEntity", () -> Config.levels.entity, v -> Config.narrow("traceEntity", v)));
        rows.add(new Row.Steps("traceRadius", BLOCKS, () -> Config.levels.radius, v -> Config.narrow("traceRadius", (int) v),
                v -> v == 0 ? Words.get("blackbox.off") : Words.get("blackbox.blocks", MainPage.number(v))));
    }
}
