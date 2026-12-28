package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Levels;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;

/**
 * What becomes of a hook that fails. The recording goes on without what the hook would have told, and the player hears
 * that a part is missing. The same failure many times: its category is off until the world is left, for the sake of the
 * game and of the log.
 */
final class Faults {
    static final int MANY = 20;

    /** By the class that a hook is written in. What is not here has no category and cannot be switched off. */
    private static final Map<String, Category> OF = new HashMap<>();

    static {
        of(Category.INPUT, "Inputs");
        of(Category.MOVE, "Movement", "Collisions", "Surroundings");
        of(Category.DAMAGE, "Damage");
        of(Category.ENTITY, "Spawns", "States", "Herd", "Looks", "Life", "Origin");
        of(Category.AI, "Mobs", "Paths");
        of(Category.INTERACT, "Interactions", "Inventories");
        of(Category.WORLD, "BlockChanges", "Mechanics", "Explosions", "Chunks", "Tiles", "NbtWords", "Lights");
        of(Category.RENDER, "Effects", "Window", "Renders", "Seen", "Sides", "GlState");
        of(Category.SOUND, "Sounds");
        of(Category.UI, "Screens", "Options");
        of(Category.STAT, "Statistics");
        of(Category.FIELD, "Fields");
        of(Category.SYSTEM, "Machine", "Watcher", "Journal", "Guard", "Shots");
    }

    private static final Map<String, Integer> SEEN = new HashMap<>();
    private static final Map<Class<?>, Integer> HOOKS = new HashMap<>();
    /** Bits of categories. What is found broken in a tick is off from the next one: hooks come in pairs. */
    private static int off, soon;

    private Faults() {
    }

    private static void of(Category c, String... classes) {
        for (String name : classes) OF.put(name, c);
    }

    static boolean off(Category c) {
        return (off >> c.ordinal() & 1) != 0;
    }

    /** Whether this hook belongs to a category that is off. Costs one comparison while nothing is broken. */
    static boolean skips(Object hook) {
        if (off == 0) return false;
        int bit = HOOKS.computeIfAbsent(hook.getClass(), c -> {
            Category category = of(c.getName());
            return category == null ? 0 : 1 << category.ordinal();
        });
        return (off & bit) != 0;
    }

    /** "blackbox.mod.Damage$$Lambda/0x01" is of Damage. */
    private static Category of(String className) {
        if (!className.startsWith("blackbox.mod.")) return null;
        String name = className.substring("blackbox.mod.".length());
        int end = name.indexOf('$');
        return OF.get(end < 0 ? name : name.substring(0, end));
    }

    /** True when something has been switched off since the last time. */
    static boolean beginTick() {
        if (soon == off) return false;
        off = soon;
        return true;
    }

    /** The world is left: everything gets another chance. */
    static void forget() {
        SEEN.clear();
        soon = 0;
    }

    static Levels limit(Levels levels) {
        if (off != 0) for (Category c : Category.values()) if (off(c)) levels = levels.with(c, Level.WARN, Level.WARN);
        return levels;
    }

    /** @param hook what has failed; its class tells the category if nobody else does */
    static void failed(Throwable t, Category category, Object hook) {
        if (t instanceof OutOfMemoryError) { // nothing is broken here
            Blackbox.recorder().starved();
            return;
        }
        String where = null;
        if (category == null && hook != null) category = of(hook.getClass().getName());
        for (StackTraceElement f : t.getStackTrace()) {
            if (!f.getClassName().startsWith("blackbox.")) continue;
            if (where == null) where = f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName() + ":" + f.getLineNumber();
            if (category == null) category = of(f.getClassName());
            if (category != null) break;
        }
        int times = SEEN.merge(t.getClass().getName() + " " + where + " " + category, 1, Integer::sum);
        if (times == 1) {
            LoggerFactory.getLogger("Blackbox").error("Not recorded because of an error in {}, everything else is", category == null ? "one place" : category.id, t);
            tell(t, category, where, null);
            Blackbox.show("blackbox.hud.part");
        } else if (times == MANY && category != null && (soon >> category.ordinal() & 1) == 0) {
            soon |= 1 << category.ordinal();
            LoggerFactory.getLogger("Blackbox").error("The same error {} times: {} is not recorded until the world is left", MANY, category.id);
            tell(t, category, where, "until the world is left");
            Blackbox.show("blackbox.hud.partOff", Words.get("blackbox.category." + category.id));
        }
    }

    private static void tell(Throwable t, Category category, String where, String off) {
        Event e = new Event(Level.WARN, "system", "not_recorded", "blackbox").with("what", (category == null ? "" : category.id + ", ") + where).with("why", t.getClass().getSimpleName());
        if (off != null) e.with("off", off);
        Watcher.tell(e);
    }
}
