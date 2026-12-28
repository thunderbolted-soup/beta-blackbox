package testkit;

import blackbox.core.Category;
import blackbox.core.Level;
import blackbox.core.Levels;
import blackbox.core.Recorder;
import blackbox.core.Settings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.resource.language.TranslationStorage;
import net.minecraft.entity.passive.PigEntity;
import org.lwjgl.input.Keyboard;
import testkit.mixin.ScreenInvoker;

import java.io.File;
import java.io.RandomAccessFile;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

import static testkit.CauseScenarios.*;
import static testkit.Scenario.*;

/**
 * The settings are changed by clicks on the drawn screen while the game runs, then something happens that they are about:
 * pages (pictures of every page), switches (what saves a moment and what goes into it), modes (messages, recording, mode), levels (one category, one mob),
 * disk (a lower limit), minutes, words (another dictionary), hotkeys (keys through the queue of LWJGL), settings (says what is
 * in force and leaves).
 */
final class SettingsScenarios {
    /** Four ticks each: a page has to be drawn before it can be clicked. */
    private static final int STEP = 4;
    private static final List<Runnable> STEPS = new ArrayList<>();
    private static Minecraft mc;
    private static int before, wrong;

    private SettingsScenarios() {
    }

    static boolean tick(String name, int t, Minecraft game) {
        mc = game;
        if (STEPS.isEmpty()) {
            switch (name) {
                case "pages" -> pages();
                case "switches" -> switches();
                case "modes" -> modes();
                case "levels" -> levels();
                case "disk" -> disk();
                case "minutes" -> minutes();
                case "viewerprefs" -> viewerprefs();
                case "words" -> words();
                case "hotkeys" -> hotkeys();
                case "settings" -> then(() -> say("in force " + settings().values));
                default -> {
                    return false;
                }
            }
            then(() -> {
                say(wrong == 0 ? "ALL AS EXPECTED" : "WRONG " + wrong);
                mc.scheduleStop();
            });
        }
        if (t >= 40 && (t - 40) % STEP == 0 && (t - 40) / STEP < STEPS.size()) {
            try {
                STEPS.get((t - 40) / STEP).run();
            } catch (Throwable e) {
                check("step " + (t - 40) / STEP + ": " + e, false);
                e.printStackTrace();
            }
        }
        return true;
    }

    // ---- the pieces of a scenario

    private static void then(Runnable step) {
        STEPS.add(step);
    }

    private static void rest(int steps) {
        for (int i = 0; i < steps; i++) then(() -> { });
    }

    private static void check(String what, boolean right) {
        say((right ? "ok " : "WRONG ") + what);
        if (!right) wrong++;
    }

    private static Settings settings() {
        return (Settings) recorder("settings");
    }

    private static Recorder blackbox() {
        try {
            return (Recorder) Class.forName("blackbox.mod.Blackbox").getMethod("recorder").invoke(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The way a player gets there: ModMenu asks GlassConfigAPI. */
    private static void open() {
        then(() -> {
            try {
                Class<?> menu = Class.forName("net.danygames2014.modmenu.ModMenu");
                var get = Arrays.stream(menu.getMethods()).filter(m -> m.getName().equals("getConfigScreen")).findFirst().orElseThrow();
                mc.setScreen((Screen) get.invoke(null, "blackbox", null));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        then(() -> { });
    }

    private static void close() {
        then(() -> ((ScreenInvoker) mc.currentScreen).testkit$key((char) 27, Keyboard.KEY_ESCAPE));
    }

    private static List<?> rows() throws ReflectiveOperationException {
        return (List<?>) mc.currentScreen.getClass().getField("rows").get(mc.currentScreen);
    }

    private static Object field(Object row, String name) throws ReflectiveOperationException {
        return row.getClass().getField(name).get(row);
    }

    private static String text(Object row, String method) throws ReflectiveOperationException {
        var m = row.getClass().getMethod(method);
        m.setAccessible(true);
        return (String) m.invoke(row);
    }

    private static Object row(String id) {
        try {
            for (Object row : rows()) if (field(row, "id").equals(id)) return row;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        throw new IllegalStateException("no row " + id);
    }

    /** Scrolls to a row and clicks into it, this far from the left edge of its control. */
    private static void click(String id, int dx) {
        then(() -> {
            try {
                mc.currentScreen.getClass().getMethod("scrollTo", Class.forName("blackbox.mod.screen.Row")).invoke(mc.currentScreen, row(id));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        then(() -> {
            try {
                Object row = row(id);
                if (!(Boolean) field(row, "shown")) throw new IllegalStateException(id + " is not drawn");
                String was = text(row, "value");
                ((ScreenInvoker) mc.currentScreen).testkit$click((Integer) field(row, "x") + dx, (Integer) field(row, "y") + 10, 0);
                say("clicked " + id + ": " + was + " -> " + text(row, "value"));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static void change(String id) {
        click(id, 60);
    }

    private static void less(String id) {
        click(id, 5);
    }

    private static void more(String id) {
        click(id, 125);
    }

    /** A button at the bottom of the page: 0 done, 1 details, 2 state. */
    private static void bottom(int button) {
        then(() -> {
            try {
                Field buttons = Arrays.stream(Screen.class.getDeclaredFields()).filter(f -> f.getType() == List.class).findFirst().orElseThrow();
                buttons.setAccessible(true);
                for (Object o : ((List<?>) buttons.get(mc.currentScreen)).toArray()) {
                    ButtonWidget b = (ButtonWidget) o;
                    if (b.id == button) ((ScreenInvoker) mc.currentScreen).testkit$click(b.x + 5, b.y + 5, 0);
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        then(() -> { });
    }

    private static Path folder(String name) {
        return Minecraft.getRunDirectory().toPath().resolve("blackbox").resolve(name);
    }

    private static List<String> moments() {
        try (Stream<Path> files = Files.list(folder("moments"))) {
            return files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".bbx")).sorted().collect(Collectors.toList());
        } catch (java.io.IOException e) {
            return List.of();
        }
    }

    /** Does something and looks whether a moment with this reason came of it. */
    private static void expect(String what, boolean moment, Runnable deed) {
        then(() -> {
            before = moments().size();
            deed.run();
        });
        rest(12);
        then(() -> {
            List<String> now = moments();
            check(what + (moment ? " saves" : " does not save"), now.size() == before + (moment ? 1 : 0));
        });
    }

    private static void shot(String name) {
        then(() -> {
            String said = net.minecraft.client.Screenshot.take(Minecraft.getRunDirectory(), mc.displayWidth, mc.displayHeight);
            File taken = new File(new File(Minecraft.getRunDirectory(), "screenshots"), said.substring(said.lastIndexOf(' ') + 1));
            check("picture " + name, taken.renameTo(new File(taken.getParentFile(), name + ".png")));
        });
    }

    // ---- the scenarios

    private static void look(String name, String... at) {
        for (int i = 0; i < at.length; i++) {
            String id = at[i];
            then(() -> {
                try {
                    mc.currentScreen.getClass().getMethod("scrollTo", Class.forName("blackbox.mod.screen.Row")).invoke(mc.currentScreen, row(id));
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            });
            rest(1);
            shot(name + "-" + (i + 1));
        }
    }

    private static void pages() {
        then(() -> mc.player.damage(null, 1));
        rest(55); // ten seconds, so that the cost is known, and the moment is saved
        open();
        look("main", "recording", "saveOnDamage", "screenshots");
        bottom(1);
        look("details", "category.input", "category.entity", "category.sound", "traceEntity");
        bottom(0);
        bottom(2);
        look("state", "state.now", "state.lost");
        change("state.last");
        rest(8);
        then(() -> check("the last moment is kept", moments().stream().anyMatch(m -> Files.exists(folder("moments").resolve(m + ".keep")))));
        close();
        close();
        then(() -> check("escape leads back to the game", mc.currentScreen == null));
        then(() -> demo());
        rest(20);
        shot("demo");
        then(() -> demo());
        rest(6);
        shot("demo-saved");
    }

    private static void demo() {
        try {
            Class.forName("blackbox.mod.Blackbox").getMethod("toggleDemo").invoke(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean pictures() {
        try (ZipFile zip = new ZipFile(folder("moments").resolve(moments().get(moments().size() - 1)).toFile())) {
            return zip.stream().anyMatch(e -> e.getName().startsWith("screens/"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void hurt() {
        mc.player.damage(null, 1);
    }

    private static void thrown() {
        mc.player.setPosition(X + 0.5 + (mc.player.x > X ? -3 : 3), mc.player.y, Z + 0.5);
    }

    private static void switches() {
        then(() -> mc.player.health = 20);
        // a moment is ready only when the seconds after it have passed, so they go first
        open();
        less("afterSeconds");
        less("afterSeconds");
        close();
        then(() -> check("no seconds after", settings().afterSeconds == 0));
        for (String one : new String[]{"saveOnDamage", "saveOnJump", "saveOnDeath", "saveOnThreads"}) {
            for (boolean on : new boolean[]{false, true}) {
                open();
                change(one);
                close();
                expect(one + "=" + on, on, () -> {
                    check(one + " is " + on, settings().values.get(one).equals(on));
                    switch (one) {
                        case "saveOnDamage" -> hurt();
                        case "saveOnJump" -> thrown();
                        case "saveOnDeath" -> mc.player.damage(null, 100);
                        default -> ThreadScenarios.elsewhere("Testkit Foreign " + on, on
                                ? () -> mc.world.setBlock(X + 3, Y + 1, Z + 3, 1) : () -> mc.world.getBlockId(X, Y, Z));
                    }
                });
                if (one.equals("saveOnDeath")) {
                    then(() -> {
                        mc.player.respawn();
                        mc.setScreen(null);
                    });
                    rest(12); // the respawn is a teleport the game explains, nothing more
                    then(() -> place(mc.player, Y + 1));
                    rest(12);
                }
            }
        }
        for (boolean on : new boolean[]{false, true}) {
            open();
            change("screenshots");
            close();
            expect("a hit with screenshots=" + on, true, SettingsScenarios::hurt);
            then(() -> check("pictures: " + on, pictures() == on));
        }
    }

    private static void modes() {
        long[] at = new long[1];
        open();
        less("afterSeconds");
        less("afterSeconds");
        close();
        for (boolean on : new boolean[]{false, true}) {
            open();
            change("messages");
            close();
            then(SettingsScenarios::demo);
            rest(6);
            shot("messages-" + (on ? "on" : "off"));
            then(SettingsScenarios::demo);
            rest(12);
        }
        open();
        change("recording");
        close();
        rest(2);
        expect("recording off", false, () -> {
            at[0] = (Long) recorder("tick");
            save("key");
            hurt();
        });
        then(() -> check("no ticks are counted", at[0] == (Long) recorder("tick")));
        open();
        change("recording");
        close();
        rest(2);
        expect("recording on", true, () -> save("key"));
        then(() -> check("ticks are counted", at[0] < (Long) recorder("tick")));
        open();
        change("mode");
        close();
        then(() -> check("detailed", settings().levels.equals(Levels.detailed(-1, 0))));
        rest(20);
        open();
        change("mode");
        close();
        then(() -> check("custom", settings().levels.mode == Levels.Mode.CUSTOM));
        open();
        change("mode");
        close();
        then(() -> check("normal again", settings().levels.equals(Levels.NORMAL)));
    }

    private static void levels() {
        int[] pig = new int[1];
        then(() -> {
            for (int i = 0; i < 4; i++) {
                pig[0] = spawn(mc, new PigEntity(mc.world), X - 7.5 + i * 5, Z + 5.5).id;
            }
            say("the one is pig#" + pig[0]);
        });
        open();
        bottom(1);
        change("category.move");
        then(() -> check("the first change makes the mode custom", settings().values.get("mode").equals("custom")));
        change("category.move");
        change("traceEntity");
        then(() -> {
            for (char c : String.valueOf(pig[0]).toCharArray()) ((ScreenInvoker) mc.currentScreen).testkit$key(c, 0); // all in one tick
            ((ScreenInvoker) mc.currentScreen).testkit$key('x', 0);
        });
        shot("details-typed");
        close();
        then(() -> {
            check("after escape the first page is open", mc.currentScreen != null);
            check("move=TRACE", settings().levels.disk(Category.MOVE) == Level.TRACE && settings().levels.disk(Category.AI) == Level.INFO);
            check("one pig: " + settings().levels.entity, settings().levels.entity == pig[0]);
        });
        close();
        then(() -> say("followed from tick " + recorder("tick")));
        rest(15);
        open();
        bottom(1);
        change("traceEntity");
        for (int i = 0; i < 6; i++) then(() -> ((ScreenInvoker) mc.currentScreen).testkit$key((char) 8, Keyboard.KEY_BACK));
        more("traceRadius");
        close();
        then(() -> check("nobody, but 4 blocks around: " + settings().levels.describe(), settings().levels.entity == -1 && settings().levels.radius == 4));
        close();
        then(() -> say("around from tick " + recorder("tick")));
        rest(15);
        open();
        bottom(1);
        change("category.move"); // from the top it goes round to the bottom
        close();
        close();
        then(() -> check("move=WARN", settings().levels.collected(Category.MOVE) == Level.WARN));
        then(() -> say("nothing from tick " + recorder("tick")));
        rest(5);
        then(() -> place(mc.player, Y + 13));
        rest(25);
        then(() -> save("key"));
        rest(60);
    }

    private static void disk() {
        String[] names = {"2001-01-01_00-00-00_key.bbx", "2001-01-02_00-00-00_demo.bbx", "2001-01-02_00-00-00_demo.bbx.keep", "2001-01-03_00-00-00_key.bbx",
                "2001-01-03_00-00-00_key.bbx.keep", "2001-01-04_00-00-00_key.bbx", "2001-01-05_00-00-00_key.bbx", "2001-01-06_00-00-00_key.bbx"};
        then(() -> {
            try {
                Files.createDirectories(folder("moments"));
                for (String n : names) {
                    try (RandomAccessFile f = new RandomAccessFile(folder("moments").resolve(n).toFile(), "rw")) {
                        f.setLength(n.endsWith(".keep") ? 0 : 300L << 20);
                    }
                }
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        });
        rest(4);
        open();
        less("diskGb");
        less("diskGb");
        rest(20);
        then(() -> check("nothing goes while the page is open: " + moments(), moments().size() == 6));
        close();
        rest(8);
        then(() -> {
            check("0.5 GB", settings().diskBytes == 1L << 29);
            // 1200 MB that may go: three are deleted, the newest stays; the demo and the kept one are not counted
            check("left " + moments(), moments().equals(List.of(names[1], names[3], names[7])));
        });
        open();
        bottom(2);
        shot("state-disk");
    }

    private static void minutes() {
        open();
        less("afterSeconds");
        less("afterSeconds");
        close();
        rest(350); // 70 seconds
        then(() -> save("key"));
        rest(10);
        then(() -> say("long moment " + moments()));
        open();
        for (int i = 0; i < 4; i++) less("keepMinutes");
        close();
        then(() -> check("one minute", settings().keepMinutes == 1));
        rest(20);
        then(() -> save("key"));
        rest(10);
        then(() -> say("short moment " + moments()));
    }

    private static void viewerprefs() {
        open();
        more("cameraSpeed");
        more("cameraSpeed");
        change("viewerHints");
        shot("viewerprefs");
        close();
        then(() -> {
            check("speed " + settings().values.get("cameraSpeed") + ", hints " + settings().values.get("viewerHints"), settings().values.get("cameraSpeed").equals(24) && settings().values.get("viewerHints").equals(false));
            try {
                String file = Files.readString(Minecraft.getRunDirectory().toPath().resolve("config/blackbox/blackbox.yml"));
                check("written to the file", file.contains("cameraSpeed: 24") && file.contains("viewerHints: false"));
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** All the words of all the pages. */
    private static String said() {
        try {
            StringBuilder all = new StringBuilder();
            Class<?> main = Class.forName("blackbox.mod.screen.MainPage");
            Object first = main.getConstructor(Screen.class).newInstance((Object) null);
            for (String page : new String[]{"MainPage", "DetailsPage", "StatePage"}) {
                Object p = Class.forName("blackbox.mod.screen." + page).getConstructor(Screen.class).newInstance(first);
                for (Object row : (List<?>) p.getClass().getField("rows").get(p)) {
                    all.append(text(row, "label")).append(" | ").append(text(row, "value")).append(" | ").append(text(row, "comment")).append('\n');
                }
            }
            return all.toString();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Numbers go on changing. */
    private static void same(String what, String a, String b) {
        String[] x = a.replaceAll("[0-9.]+", "0").split("\n"), y = b.replaceAll("[0-9.]+", "0").split("\n");
        for (int i = 0; i < x.length; i++) if (!x[i].equals(y[i])) say("was: " + x[i] + "\nis: " + y[i]);
        check(what, Arrays.equals(x, y));
    }

    private static void language(String name) {
        try {
            Class.forName("net.modificationstation.stationapi.api.resource.language.LanguageManager").getMethod("changeLanguage", String.class).invoke(null, name);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Properties dictionary() {
        try {
            Field f = Arrays.stream(TranslationStorage.class.getDeclaredFields()).filter(x -> x.getType() == Properties.class).findFirst().orElseThrow();
            f.setAccessible(true);
            return (Properties) f.get(TranslationStorage.getInstance());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void words() {
        String[] english = new String[1];
        then(() -> {
            english[0] = said();
            say("english:\n" + english[0]);
            check("no keys instead of words", !english[0].contains("blackbox."));
            for (String line : english[0].split("\n")) { // the usual window is 427 wide, the text gets 229 of it, twice
                int wide = mc.textRenderer.getWidth(line.substring(line.lastIndexOf(" | ") + 3));
                if (wide > 430) check("too long: " + line, false);
            }
            say("width of Russian letters in the font of the game: " + mc.textRenderer.getWidth("Привет"));
            language("ru_RU");
            say("the dictionary now says: " + dictionary().get("blackbox.recording") + ", " + dictionary().get("gui.done"));
            same("Russian that cannot be drawn is English", english[0], said());
            dictionary().replaceAll((k, v) -> k.toString().contains("blackbox") ? "Zz " + v.toString().replaceAll("[^ -~]", "?") : v);
            check("another dictionary, other words", Arrays.stream(said().split("\n")).allMatch(l -> l.startsWith("Zz ")));
        });
        open();
        shot("words-replaced");
        then(() -> {
            dictionary().keySet().removeIf(k -> k.toString().contains("blackbox"));
            same("no dictionary: English and not keys", english[0], said());
        });
        rest(1);
        shot("words-missing");
    }

    // ---- keys

    /** Through the queue of LWJGL. Not through java.awt.Robot: LWJGL says "active" while Windows sends the keys to another program. */
    private static void press(int key) {
        then(() -> Feed.key(key, true, (char) 0));
        then(() -> Feed.key(key, false, (char) 0));
        rest(2);
    }

    private static void hotkeys() {
        then(() -> {
            java.util.Map<Integer, String> taken = new java.util.HashMap<>();
            for (int i : new int[]{1, 59, 60, 61, 63, 65, 66, 87}) taken.put(i, "the game itself"); // written into its code
            for (KeyBinding k : mc.options.allKeys) {
                say("key " + Keyboard.getKeyName(k.code) + " " + k.translationKey);
                if (!k.translationKey.contains("blackbox")) taken.put(k.code, k.translationKey);
            }
            for (KeyBinding k : mc.options.allKeys) {
                if (k.translationKey.contains("blackbox")) check(k.translationKey + " " + Keyboard.getKeyName(k.code) + ", taken by " + taken.get(k.code), !taken.containsKey(k.code));
            }
        });
        press(Keyboard.KEY_F4);
        then(() -> check("F4: detailed", settings().values.get("mode").equals("detailed")));
        shot("hotkey-mode");
        press(Keyboard.KEY_F4);
        then(() -> check("F4: normal", settings().values.get("mode").equals("normal")));
        press(Keyboard.KEY_F10);
        then(() -> check("F10: demo goes on", blackbox().demoTicks() > 0));
        rest(10);
        press(Keyboard.KEY_F10);
        then(() -> check("F10: demo is over", blackbox().demoTicks() < 0 && mc.currentScreen == null));
        press(Keyboard.KEY_F12);
        then(() -> check("F12: settings", mc.currentScreen != null && mc.currentScreen.getClass().getName().endsWith("MainPage")));
        press(Keyboard.KEY_ESCAPE);
        then(() -> check("escape: the game", mc.currentScreen == null));
        press(Keyboard.KEY_F9);
        rest(56);
        then(() -> check("F9 and F10 saved " + moments(), moments().stream().filter(m -> m.contains("key")).count() == 1 && moments().stream().filter(m -> m.contains("_demo")).count() == 1));
    }
}
