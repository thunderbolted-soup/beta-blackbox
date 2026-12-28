package blackbox.mod;

import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Privacy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.*;
import net.minecraft.client.gui.screen.ingame.*;
import net.minecraft.client.gui.screen.option.*;
import net.minecraft.client.gui.screen.pack.PackScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.screen.world.WorldSaveConflictScreen;
import net.minecraft.client.gui.widget.ButtonWidget;

import java.util.Map;

/** Screens, their buttons, chat. And the one place that knows what must not be written: {@link #hides}. */
public final class Screens {
    /**
     * Where keys may be named. A list of what is allowed, not of what is forbidden: a login screen that nobody thought of
     * would give the password away, a harmless one left out only loses the names of its keys. Exactly these classes:
     * a mod's own version of a screen may have fields for text. Screens of the game with such fields are left out too.
     */
    private static final Map<Class<?>, String> OPEN = Map.ofEntries(
            Map.entry(InventoryScreen.class, "inventory"), Map.entry(CraftingScreen.class, "crafting"), Map.entry(FurnaceScreen.class, "furnace"),
            Map.entry(DispenserScreen.class, "dispenser"), Map.entry(DoubleChestScreen.class, "chest"), Map.entry(GameMenuScreen.class, "pause"),
            Map.entry(OptionsScreen.class, "options"), Map.entry(VideoOptionsScreen.class, "video_options"), Map.entry(KeybindsScreen.class, "keybinds"),
            Map.entry(DeathScreen.class, "death"), Map.entry(StatsScreen.class, "stats"), Map.entry(AchievementsScreen.class, "achievements"),
            Map.entry(TitleScreen.class, "title"), Map.entry(SelectWorldScreen.class, "worlds"), Map.entry(PackScreen.class, "texture_packs"),
            Map.entry(ConfirmScreen.class, "confirm"), Map.entry(DownloadingTerrainScreen.class, "loading"),
            Map.entry(WorldSaveConflictScreen.class, "world_conflict"), Map.entry(OutOfMemoryScreen.class, "out_of_memory"),
            Map.entry(FatalErrorScreen.class, "fatal_error"));

    /** Lines stay on the screen this long after they were said. */
    private static final long LINE_NANOS = 11_000_000_000L;

    private static Screen shown;
    private static long typingAt, secretUntil;
    /** pasted: into this screen. everPasted and recalled: the chat of the pack can bring an old line back with the arrows. */
    private static boolean secretSaid, pasted, everPasted, recalled, telling;

    private Screens() {
    }

    private static String name(Screen s) {
        if (s == null) return "none";
        String known = OPEN.get(s.getClass());
        return known != null ? known : s instanceof SleepingChatScreen ? "sleep" : s instanceof ChatScreen ? "chat" : s.getClass().getName();
    }

    private static String me() {
        return Blackbox.game().player == null ? "player" : Who.entity(Blackbox.game().player);
    }

    // ---- what must not be written

    /** Why the keys pressed now must not be named, or null. */
    static String hides() {
        Screen s = Blackbox.game().currentScreen;
        if (s == null) return null;
        if (s instanceof ChatScreen) return "chat";
        if (!OPEN.containsKey(s.getClass())) return "screen";
        return typingAt != 0 && System.nanoTime() - typingAt < 1_000_000_000L ? "text_field" : null;
    }

    /** Something that was hidden may be seen on the screen. */
    static boolean secretVisible() {
        return hides() != null || secretUntil != 0 && System.nanoTime() < secretUntil;
    }

    /** A field for text with the cursor in it was drawn. */
    public static void typing() {
        typingAt = System.nanoTime();
    }

    /** Somebody asked for the clipboard. What is in it is none of our business. */
    public static void pasted() {
        pasted = everPasted = true;
    }

    /** An arrow in the chat: the line may be an old one now, and changed after that. */
    static void recalled() {
        recalled = true;
    }

    // ---- open and close

    /** Minecraft.setScreen. */
    public static void set(Screen next, Runnable original) {
        Minecraft mc = Blackbox.game();
        Screen before = mc.currentScreen;
        if (!Blackbox.watching() || next == null && before == null) { // closing nothing: the mouse is caught, or the death screen comes, see look
            original.run();
            return;
        }
        Causes.Open[] open = {null};
        Blackbox.watch(() -> {
            Event e = new Event(Level.INFO, "ui", "open", me());
            open[0] = Causes.open(e);
            if (e.links.isEmpty()) e.with("by", caller());
        });
        try {
            original.run();
        } finally {
            if (open[0] != null) Blackbox.watch(() -> {
                Screen now = mc.currentScreen, target = now == shown && now != before ? next : now; // it opened another one by itself
                if (target == before) {
                    Causes.drop(open[0]);
                    return;
                }
                change(open[0].event, before, target);
                Causes.close(open[0]);
                shown = now;
            });
        }
    }

    private static void change(Event e, Screen from, Screen to) {
        if (to == null) e.name = "close";
        e.with("screen", name(to == null ? from : to));
        if (to != null) e.with("from", name(from));
        if (to instanceof DeathScreen) Causes.read(e, Causes.Field.HEALTH);
        typingAt = 0;
        pasted = recalled = false;
    }

    /** Catches what did not go through {@link #set}: from another thread, or from before the recording. */
    static void look() {
        Screen now = Blackbox.game().currentScreen;
        if (now == shown) return;
        Event e = new Event(Level.INFO, "ui", "open", me());
        change(e, shown, now);
        Causes.record(e.with("how", "seen_later"));
        shown = now;
    }

    /** Who called, when no event did: three steps, nearest first. */
    private static String caller() {
        StringBuilder s = new StringBuilder();
        int kept = 0;
        for (StackTraceElement f : new Throwable().getStackTrace()) {
            if (f.getClassName().startsWith("blackbox.") || f.getMethodName().contains("$")) continue;
            if (kept++ == 0) continue; // setScreen itself
            if (kept > 2) s.append(" < ");
            s.append(f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1)).append('.').append(f.getMethodName());
            if (kept == 4) break;
        }
        return s.toString();
    }

    // ---- buttons

    private static ButtonWidget last;

    /** The button says that the mouse is on it. Asked while the mouse is being pressed, that means it was hit. */
    public static void hit(ButtonWidget b) {
        if (Inputs.pressing(0) && b != last) Blackbox.watch(() -> {
            Event e = new Event(Level.INFO, "ui", "button", me()).with("screen", name(Blackbox.game().currentScreen)).with("id", b.id);
            if (hides() == null && b.text != null) e.with("text", Privacy.plain(b.text, playerName()));
            Inputs.within(Causes.record(e));
            last = b;
        });
    }

    static void settled() {
        last = null;
    }

    // ---- chat

    private static String playerName() {
        return Blackbox.game().session == null ? null : Blackbox.game().session.username;
    }

    /** A line leaves the chat. */
    public static void say(String line, Runnable original) {
        int[] mark = {-1};
        boolean outer = secretSaid;
        Blackbox.watch(() -> {
            String hidden = Privacy.hides(line, pasted || recalled && everPasted), command = Privacy.command(line);
            Event e = new Event(Level.INFO, "ui", "sent", me());
            if (command != null) e.with("command", command);
            if (hidden == null) e.with("text", Blackbox.withoutPaths(Privacy.plain(line, playerName())));
            else {
                e.with("hidden", hidden);
                secretSaid = true;
                secretUntil = System.nanoTime() + LINE_NANOS;
            }
            pasted = recalled = false;
            mark[0] = Causes.event(Causes.record(e));
        });
        try {
            original.run();
            Blackbox.observe(Effects::look); // the mode of the game may be another now
        } finally {
            Causes.leave(mark[0]);
            secretSaid = outer;
        }
    }

    /** A line appears in the chat. The game cuts a long one into pieces by calling itself. */
    public static void message(String line, Runnable original) {
        if (telling) {
            original.run();
            return;
        }
        shown("message", line);
        telling = true;
        try {
            original.run();
        } finally {
            telling = false;
        }
    }

    public static void overlay(String line) {
        shown("overlay", line);
    }

    private static void shown(String how, String line) {
        if (line != null) Blackbox.watch(() -> {
            String hidden = secretSaid ? "answers_hidden" : Privacy.hidesShown(line);
            Event e = new Event(Level.INFO, "ui", how, "game");
            if (hidden == null) e.with("text", Blackbox.withoutPaths(Privacy.plain(line, playerName())));
            else {
                e.with("hidden", hidden);
                secretUntil = System.nanoTime() + LINE_NANOS;
            }
            Causes.record(e);
        });
    }
}
