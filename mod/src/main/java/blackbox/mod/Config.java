package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Level;
import blackbox.core.Levels;
import blackbox.core.Settings;
import blackbox.mod.screen.MainPage;
import net.fabricmc.loader.api.FabricLoader;
import net.glasslauncher.mods.gcapi3.api.ConfigEntry;
import net.glasslauncher.mods.gcapi3.api.ConfigRoot;
import net.glasslauncher.mods.gcapi3.api.PostConfigLoadedListener;
import net.glasslauncher.mods.gcapi3.impl.ConfigRootEntry;
import net.glasslauncher.mods.gcapi3.impl.EventStorage;
import net.glasslauncher.mods.gcapi3.impl.GCCore;
import net.glasslauncher.mods.gcapi3.impl.GlassYamlFile;
import net.glasslauncher.mods.gcapi3.impl.object.ConfigCategoryHandler;
import net.glasslauncher.mods.gcapi3.impl.object.ConfigEntryHandler;
import net.glasslauncher.mods.gcapi3.impl.object.ConfigHandlerBase;
import net.glasslauncher.mods.gcapi3.impl.screen.ScreenBuilder;
import net.minecraft.client.gui.screen.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The settings: {@link #MAIN} is what is in force, GlassConfigAPI keeps it in config/blackbox/blackbox.yml, and
 * {@link Settings} says what the values mean. The texts here are for whoever opens the file; the screen has its own.
 */
@SuppressWarnings("deprecation") // GCCore: the library has no other way to save a config from code
public class Config implements PostConfigLoadedListener {
    private static final Logger LOG = LoggerFactory.getLogger("Blackbox");
    private static final String ID = "blackbox:blackbox";

    @ConfigRoot(value = "blackbox", visibleName = "Beta Blackbox")
    public static final Main MAIN = new Main();

    /** One field for every name in {@link Settings#DEFAULTS}. */
    public static class Main {
        @ConfigEntry(name = "Recording", description = "Remember the last minutes of play")
        public Boolean recording = true;
        @ConfigEntry(name = "Mode", description = "normal, detailed or custom. Custom takes the levels below", maxValue = 64)
        public String mode = "normal";
        @ConfigEntry(name = "Minutes to keep", description = "From 1 to 60", minValue = 1, maxValue = 60)
        public Integer keepMinutes = 10;
        @ConfigEntry(name = "Seconds after saving", description = "From 0 to 60. A moment also gets what happens next", maxValue = 60)
        public Integer afterSeconds = 10;
        @ConfigEntry(name = "Disk space", description = "In GB, from 0.5 to 50. The oldest moments go first; marked ones and demos stay", minValue = 0.5, maxValue = 50)
        public Double diskGb = 2.0;
        @ConfigEntry(name = "Save when hurt", description = "Save a moment when the player loses health")
        public Boolean saveOnDamage = true;
        @ConfigEntry(name = "Save on death")
        public Boolean saveOnDeath = true;
        @ConfigEntry(name = "Save on a crash", description = "Also after the game was killed: then at the next start")
        public Boolean saveOnCrash = true;
        @ConfigEntry(name = "Save on a position jump", description = "When the player is moved in a way that walking cannot explain")
        public Boolean saveOnJump = true;
        @ConfigEntry(name = "Save on a thread violation", description = "When a background thread touches the game")
        public Boolean saveOnThreads = true;
        @ConfigEntry(name = "Screenshots", description = "Pictures of the screen in every moment")
        public Boolean screenshots = true;
        @ConfigEntry(name = "Messages", description = "Moment saved, and the mark of a demo")
        public Boolean messages = true;
        @ConfigEntry(name = "Levels", description = "For the custom mode. One for all, then those that differ: INFO ai=TRACE sound=WARN", maxValue = 1000)
        public String levels = "INFO";
        @ConfigEntry(name = "TRACE of one entity", description = "Its number: 812 in zombie#812. -1 is none", minValue = -1, maxValue = Integer.MAX_VALUE)
        public Integer traceEntity = -1;
        @ConfigEntry(name = "TRACE around the player", description = "In blocks. 0 is everywhere", maxValue = 256)
        public Integer traceRadius = 0;
        @ConfigEntry(name = "Camera speed", description = "Of the free camera in a recording, blocks a second. Ctrl is four times faster", minValue = 1, maxValue = 64)
        public Integer cameraSpeed = 12;
        @ConfigEntry(name = "Hints in the viewer", description = "What the mouse and the keys do, at the top of a recording")
        public Boolean viewerHints = true;
    }

    /**
     * How much detail is recorded. It follows the settings; a test may put another object here, and it acts from the next
     * tick until the user changes something.
     */
    public static volatile Levels levels = Levels.NORMAL;

    private static final Field[] FIELDS = Settings.DEFAULTS.keySet().stream().map(Config::field).toArray(Field[]::new);
    private static final Object[] SEEN = new Object[FIELDS.length];
    private static Settings asked;
    /** Who made the last change, for the event about it. */
    static String by = "file";
    /** What was wrong with the file, until it is recorded. */
    static final List<String> PROBLEMS = new ArrayList<>();
    private static boolean unsaved;

    static { // before the library reads the file: a mistake in it would stop the game
        try {
            repair(FabricLoader.getInstance().getConfigDir().resolve("blackbox/blackbox.yml"));
        } catch (Throwable t) {
            LOG.warn("Cannot check the settings file", t);
        }
    }

    private static Field field(String name) {
        try {
            return Main.class.getField(name);
        } catch (NoSuchFieldException e) {
            throw new IllegalStateException("no setting " + name, e);
        }
    }

    private static Object get(Field f) {
        try {
            return f.get(MAIN);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- the file

    private static void repair(Path file) throws Exception {
        if (!Files.exists(file)) return;
        try {
            GlassYamlFile yaml = new GlassYamlFile(file.toFile());
            yaml.createOrLoad();
            Map<String, Object> found = new LinkedHashMap<>();
            for (String name : Settings.DEFAULTS.keySet()) if (yaml.contains(name)) found.put(name, yaml.get(name));
            Settings good = Settings.of(found, PROBLEMS);
            if (PROBLEMS.isEmpty()) return;
            for (String name : found.keySet()) yaml.set(name, good.values.get(name));
            yaml.save();
        } catch (Exception e) {
            Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
            PROBLEMS.add("the file cannot be read, the usual settings are used, the old file is now " + file.getFileName() + ".broken");
        }
        for (String problem : PROBLEMS) LOG.warn("Settings: {}", problem);
    }

    /** The library has read the file. From now on its screen for this mod is ours. */
    @Override
    public void PostConfigLoaded(int source) {
        if ("detailed".equals(System.getProperty("blackbox.mode"))) MAIN.mode = "detailed";
        MAIN.afterSeconds = Integer.getInteger("blackbox.afterSeconds", MAIN.afterSeconds);
        ConfigRootEntry entry = GCCore.MOD_CONFIGS.get(ID);
        GCCore.MOD_CONFIGS.put(ID, new ConfigRootEntry(entry.modContainer(), entry.configRoot(), entry.configObject(), new Root(entry.configCategoryHandler())));
    }

    /** ModMenu asks the library for a screen, and the library asks this. */
    private static final class Root extends ConfigCategoryHandler {
        Root(ConfigCategoryHandler old) {
            super(old.id, old.name, old.nameKey, old.description, old.descriptionKey, old.parentField, old.parentObject, old.multiplayerSynced, old.values, true);
        }

        @Override
        public ScreenBuilder getConfigScreen(Screen parent, net.fabricmc.loader.api.ModContainer mod) {
            return new MainPage(parent);
        }
    }

    public static ConfigRootEntry entry() {
        return GCCore.MOD_CONFIGS.get(ID);
    }

    /** Writes the file if anything has changed. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void save() {
        if (!unsaved) return;
        unsaved = false;
        try {
            for (ConfigHandlerBase h : entry().configCategoryHandler().values.values()) {
                if (h instanceof ConfigEntryHandler one) one.value = get(field(one.id));
            }
            GCCore.saveConfig(entry().modContainer(), entry().configCategoryHandler(), EventStorage.EventSource.MOD_SAVE);
        } catch (Throwable t) {
            LOG.warn("The settings are in force but could not be saved", t);
        }
    }

    // ---- changes

    /** Acts from the next tick. */
    public static void set(String name, Object value, String by) {
        try {
            Field f = field(name);
            if (value.equals(f.get(MAIN))) return;
            f.set(MAIN, value);
            Config.by = by;
            unsaved = true;
            last = null;
            refresh(); // the next key typed into a field builds on this
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What is seen becomes the user's own mode, with one category changed. */
    public static void choose(Category c, Level level) {
        own(levels.choose(c, level).text());
    }

    public static void narrow(String name, int value) {
        own(levels.text());
        set(name, value, "screen");
    }

    private static void own(String text) {
        int entity = levels.entity, radius = (int) levels.radius;
        set("levels", text, "screen");
        set("traceEntity", entity, "screen"); // of the last own mode, perhaps, and not what is seen now
        set("traceRadius", radius, "screen");
        set("mode", "custom", "screen");
    }

    /** Normal, detailed, and the user's own if they have ever made one. */
    static String nextMode() {
        boolean own = !MAIN.levels.equals("INFO");
        return MAIN.mode.equals("normal") ? "detailed" : MAIN.mode.equals("detailed") && own ? "custom" : "normal";
    }

    /**
     * The settings as they are now, or the same object when nothing changed. While the user is still choosing, less space
     * or fewer minutes wait: they delete, and on the way to the right number one passes smaller ones.
     */
    static Settings current(Settings old, boolean choosing) {
        if (old != null && !choosing && old == last && ++waited < 5) return old; // looking costs more than a whole mob
        waited = 0;
        return last = fresh(old, choosing);
    }

    private static Settings last;
    private static int waited;

    private static Settings fresh(Settings old, boolean choosing) {
        refresh();
        Settings now = asked;
        if (old != null && choosing && (now.diskBytes < old.diskBytes || now.keepMinutes < old.keepMinutes)) {
            Map<String, Object> values = new LinkedHashMap<>(now.values);
            for (String name : Arrays.asList("diskGb", "keepMinutes")) {
                if (((Number) old.values.get(name)).doubleValue() > ((Number) now.values.get(name)).doubleValue()) values.put(name, old.values.get(name));
            }
            now = Settings.of(values, new ArrayList<>());
        }
        if (old != null && old.values.equals(now.values) && old.levels == levels) return old;
        return now.with(levels);
    }

    private static void refresh() {
        boolean same = asked != null;
        for (int i = 0; i < FIELDS.length; i++) {
            Object v = get(FIELDS[i]);
            if (!v.equals(SEEN[i])) same = false;
            SEEN[i] = v;
        }
        if (same) return;
        Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < FIELDS.length; i++) values.put(FIELDS[i].getName(), SEEN[i]);
        Settings now = Settings.of(values, new ArrayList<>());
        if (asked == null || !now.levels.equals(asked.levels)) levels = now.levels;
        asked = now;
    }
}
