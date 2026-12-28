package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.entity.player.ClientPlayerEntity;
import org.lwjgl.input.Keyboard;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import static testkit.Scenario.*;

/**
 * viewer: plays a little, takes a picture, leaves the world, opens the recording from the title menu and takes the same
 * picture there. Then looks from elsewhere, plays, steps, leaves, and checks that no file of the worlds has changed.
 */
public final class ViewerScenarios {
    /** Any other scenario saves a moment to be watched with -Dtestkit.save=TICK. */
    static final Set<String> NAMES = Set.of("viewer", "watch", "cast", "shelf", "layers", "gauntlet", "openings", "mishaps", "cutoff", "sizes", "drawn", "daylight", "timebar", "archive", "frompause", "echoes", "chart", "prefs", "textures", "viewercrash");
    /** The world on the screen is a recording: nobody else may play in it. */
    static boolean watching;
    /** Of the last frame. */
    public static float partial;
    static Minecraft mc;
    private static long pictured, mark, mark0, start, slowest, lastFrame;
    private static int frames;
    private static boolean saved, dragging;
    private static double[] stood;
    private static Map<String, String> files;
    private static BooleanSupplier until;
    /** What the viewer would have put into the clipboard: that of the user is not touched. */
    public static String copied;
    private static int patience;

    private ViewerScenarios() {
    }

    // ---- the life that is recorded

    static boolean tick(String name, int t, Minecraft game) {
        if (!NAMES.contains(name)) return false;
        ClientPlayerEntity p = game.player;
        if (name.equals("watch")) {
            if (t == 1) set("saveOnJump", false);
            if (t == 1) set("saveOnDamage", false);
            if (t == 30) {
                leave(game);
                watch();
            }
            return true;
        }
        if (name.equals("chart")) {
            chart(t, game);
            return true;
        }
        if (name.equals("echoes")) {
            EchoScenarios.tick(t, game);
            return true;
        }
        if (name.equals("archive") || name.equals("frompause")) {
            ArchiveScenarios.tick(t, game);
            return true;
        }
        if (ReviewScenarios.NAMES.contains(name)) {
            ReviewScenarios.tick(t, game);
            return true;
        }
        if (name.equals("cast") || name.equals("shelf")) {
            if (name.equals("cast")) CastScenarios.tick(t, game);
            else ShelfScenarios.tick(t, game);
            if (t == CastScenarios.END) {
                leave(game);
                cast();
            }
            return true;
        }
        if (name.equals("timebar")) {
            if (TimebarScenarios.tick(t, game)) {
                leave(game);
                watching = true;
                wait(() -> mc.currentScreen instanceof TitleScreen, 100);
                Feed.rest(40);
                Feed.push(17303);
                Feed.rest(5);
                TimebarScenarios.script();
            }
            return true;
        }
        if (name.equals("daylight")) {
            DaylightScenarios.tick(t, game);
            if (t == DaylightScenarios.END) {
                leave(game);
                open();
                DaylightScenarios.script();
                after();
            }
            return true;
        }
        if (name.equals("layers")) {
            LayerScenarios.tick(t, game);
            if (t == LayerScenarios.END) {
                leave(game);
                layers();
            }
            return true;
        }
        if (t == 20) props(game);
        if (t == 60) p.updateKey(game.options.forwardKey.code, true);
        if (t == 75) p.updateKey(game.options.jumpKey.code, true);
        if (t == 78) p.updateKey(game.options.jumpKey.code, false);
        if (t == 80) p.updateKey(game.options.forwardKey.code, false);
        if (t > 60 && t < 80) p.yaw += 4;
        if (t == 120) for (int y = 1; y < 4; y++) game.world.setBlock(X + 3, Y + y, Z + 6, Block.GOLD_BLOCK.id);
        if (t == 200) for (int y = 2; y < 4; y++) game.world.setBlock(X + 3, Y + y, Z + 6, 0);
        if (t == 240) place(p, Y + 1);
        if (t == 250) {
            p.yaw = 25;
            p.pitch = 12;
            game.options.hideHud = true;
            game.options.bobView = false;
        }
        if (t == 330) {
            pictured = (long) recorder("tick");
            shot("live");
            say("pictured t=" + pictured + " time=" + game.world.getTime());
        }
        if (t == 340) {
            stood = new double[]{p.x, p.y, p.z};
            p.pitch = 40; // and the same from above, for the free camera
            p.setPosition(X + 0.5, Y + 16, Z - 12);
        }
        if (t > 340 && t < 420) p.velocityY = 0;
        if (t >= 341 && t < 420) {
            p.setPosition(X + 0.5, Y + 16, Z - 12);
            p.yaw = 0;
        }
        if (t == 415) shot("live-above");
        if (t == 430) {
            place(p, Y + 1);
            game.options.hideHud = false;
        }
        if (t == 440) save("key");
        if (t == 500) {
            leave(game);
            script();
        }
        return true;
    }

    static void props(Minecraft game) {
        int[] ids = {Block.GLASS.id, Block.LOG.id, Block.LEAVES.id, Block.WOOL.id, Block.TORCH.id, Block.CRAFTING_TABLE.id, Block.CHEST.id};
        for (int i = 0; i < ids.length; i++) game.world.setBlock(X - 4 + i, Y + 1, Z + 7, ids[i], ids[i] == Block.WOOL.id ? 14 : ids[i] == Block.TORCH.id ? 5 : 0);
        game.world.setBlock(X - 3, Y + 1, Z + 4, Block.WATER.id);
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) game.world.setBlock(X + 4 + x, Y + 4, Z + 4 + z, Block.PLANKS.id); // a roof, for the shade
        game.world.setBlock(X + 6, Y + 1, Z + 6, Block.TORCH.id, 5);
        for (int i = 0; i < 4; i++) game.world.setBlock(X - 6 + i, Y + 1, Z + 9, Block.WOODEN_STAIRS.id, i);
    }

    private static void open() {
        watching = true;
        wait(() -> mc.currentScreen instanceof TitleScreen, 100);
        wait(ViewerScenarios::written, 400);
        Feed.push(17303);
        Feed.rest(5);
        Feed.then(() -> files = files());
        Feed.then(() -> mark0 = (long) recorder("tick"));
        Feed.push(1);
        wait(() -> screen().endsWith("ViewerScreen"), 1200);
        loaded();
    }

    /** F3 is on in the world, and stays on in the menu, in the recording and in the world again. Where is its chart of frames? */
    private static void chart(int t, Minecraft game) {
        if (t == 1) for (String s : new String[]{"saveOnJump", "saveOnDamage"}) set(s, false);
        if (t == 40) Feed.tap(org.lwjgl.input.Keyboard.KEY_F3);
        if (t == 80) charted("world");
        if (t < 160) Feed.step();
        if (t == 100) save("key");
        if (t != 160) return;
        leave(game);
        watching = true;
        wait(() -> mc.currentScreen instanceof TitleScreen, 100);
        wait(ViewerScenarios::written, 400);
        Feed.rest(40);
        charted("menu");
        Feed.push(17303);
        Feed.rest(10);
        Feed.push(1);
        wait(() -> screen().endsWith("ViewerScreen"), 1200);
        loaded();
        charted("recording");
        Feed.tap(org.lwjgl.input.Keyboard.KEY_ESCAPE);
        Feed.rest(20);
        Feed.then(() -> {
            mc.interactionManager = new net.minecraft.client.SingleplayerInteractionManager(mc);
            mc.startGame("bbx-test", "bbx-test", 0);
            mc.setScreen(null);
        });
        Feed.rest(80);
        charted("again");
        Feed.then(mc::scheduleStop);
    }

    private static void charted(String where) {
        Feed.then(() -> say(where + ": F3 is " + (mc.options.debugHud ? "on" : "off") + ", " + screen()));
        picture(where);
    }

    private static void layers() {
        open();
        Feed.push(9);
        for (int i = 0; i < 5; i++) Feed.push(20 + i);
        Feed.rest(2);
        for (LayerScenarios.Look l : LayerScenarios.LOOKS) {
            Feed.then(() -> ask("go", long.class, l.tick()));
            Feed.then(() -> put(l.x(), l.y(), l.z(), l.yaw(), l.pitch()));
            loaded();
            Feed.then(() -> say("layers " + l.name() + ": " + ask("said", null, null)));
            picture(l.name());
        }
        Feed.push(9);
        Feed.rest(3);
        picture("closed");
        after();
    }

    /** Opens the newest recording and goes to every picture that was taken. */
    private static void cast() {
        watching = true;
        wait(() -> mc.currentScreen instanceof TitleScreen, 100);
        wait(ViewerScenarios::written, 400);
        Feed.push(17303);
        Feed.rest(5);
        Feed.then(() -> files = files());
        Feed.then(() -> mark0 = (long) recorder("tick"));
        Feed.then(() -> start = System.nanoTime());
        Feed.push(1);
        wait(() -> screen().endsWith("ViewerScreen"), 1200);
        Feed.then(() -> say("opened in " + (System.nanoTime() - start) / 1_000_000 + " ms"));
        Feed.then(() -> mc.options.bobView = false);
        loaded();
        for (CastScenarios.Shot s : CastScenarios.SHOTS) {
            Feed.then(() -> ask("look", String.class, s.behind() ? "behind" : "eyes"));
            Feed.then(() -> ask("hide", boolean.class, true));
            Feed.then(() -> ask("go", double.class, s.time()));
            loaded();
            picture("view-" + s.name());
            Feed.then(() -> {
                java.util.Map<String, Integer> kinds = new TreeMap<>();
                for (Object o : mc.world.entities) kinds.merge(o.getClass().getSimpleName(), 1, Integer::sum);
                say("there at " + s.name() + ": " + kinds);
            });
        }
        Feed.then(() -> ask("hide", boolean.class, false));
        if (NAME.equals("shelf")) looks();
        Feed.then(() -> ask("go", double.class, CastScenarios.SHOTS.get(0).time()));
        Feed.then(() -> put(X + 9, Y + 8, Z - 7, 40, 30));
        loaded();
        picture("free");
        steps();
        Feed.then(() -> ask("go", double.class, CastScenarios.SHOTS.get(0).time()));
        Feed.rest(5);
        picture("named");
        Feed.push(8);
        if (NAME.equals("cast")) {
            for (int i = 0; i < 10; i++) {
                long at = 40 + i * 20;
                Feed.then(() -> ask("go", long.class, at));
                Feed.rest(1);
                Feed.then(() -> say("numbers " + at + " " + ask("numbers", null, null)));
            }
            Feed.then(() -> say("chain " + ask("chain", long.class, 60L)));
            Feed.rest(5);
            picture("chain");
            Feed.then(() -> ask("go", long.class, 131L));
            Feed.rest(5);
            picture("numbers");
            Feed.then(() -> Feed.mouse(Feed.LEFT, true, 40, mc.displayHeight - 42, 0)); // the number of the tick
            Feed.then(() -> Feed.mouse(Feed.LEFT, false, 40, mc.displayHeight - 42, 0));
            Feed.rest(3);
            picture("copied");
            Feed.then(() -> say("copied: " + copied));
        }
        Feed.push(8);
        Feed.then(() -> { // points everywhere
            StringBuilder all = new StringBuilder();
            for (int y = 0; y < 24; y++) for (int x = 0; x < 42; x++) {
                Object who = at((x + 0.5) / 21 - 1, 1 - (y + 0.5) / 12);
                if (who != null) all.append(all.isEmpty() ? "" : ", ").append(who).append(" at ").append(x * 854 / 42).append(',').append(y * 480 / 24);
            }
            say("names on the picture free: " + all);
        });
        after();
    }

    /** The moment is written by another thread, and gets its name when it is whole. */
    private static boolean written() {
        String[] found = new File(Minecraft.getRunDirectory(), "blackbox/moments").list((dir, f) -> f.endsWith("key.bbx"));
        return found != null && found.length > 0;
    }

    /** Looks into the chest and the others, there and back in time. */
    private static void looks() {
        for (int i = 0; i < ShelfScenarios.LOOKS.length; i++) {
            int[] l = ShelfScenarios.LOOKS[i];
            int n = i;
            Feed.then(() -> ask("go", long.class, (long) l[3]));
            Feed.then(() -> put(l[0] + 0.5, l[1] + 2.5 + 1.62, l[2] - 1.5, 0, 60));
            loaded();
            Feed.then(() -> Feed.mouse(Feed.LEFT, true, mc.displayWidth / 2, mc.displayHeight / 2, 0));
            Feed.then(() -> Feed.mouse(Feed.LEFT, false, mc.displayWidth / 2, mc.displayHeight / 2, 0));
            Feed.rest(3);
            Feed.then(() -> {
                if (ask("inside", null, null) == null) say("FAILED the click opened nothing, asked it says " + call("open", 0, 0));
            });
            Feed.then(() -> say("inside " + l[0] + " " + l[1] + " " + l[2] + " at " + ask("shown", null, null) + ": " + ask("inside", null, null)));
            Feed.then(() -> shot("inside-" + n));
            Feed.tap(Keyboard.KEY_ESCAPE);
            Feed.rest(2);
        }
    }

    /** A hundred steps back and a hundred on, how long the longest frame was. */
    private static void steps() {
        for (int way : new int[]{Keyboard.KEY_LEFT, Keyboard.KEY_RIGHT}) {
            Feed.then(() -> ask("go", long.class, CastScenarios.END - 100L));
            Feed.rest(20);
            Feed.then(() -> slowest = frames = 0);
            Feed.then(() -> ask("pace", null, null));
            for (int i = 0; i < 100; i++) Feed.tap(way);
            Feed.then(() -> say("a hundred steps " + (way == Keyboard.KEY_LEFT ? "back" : "on") + ": the longest frame " + ask("pace", null, null) + ", now at " + ask("shown", null, null)));
        }
    }

    static void leave(Minecraft game) {
        game.setWorld(null);
        game.setScreen(new TitleScreen());
    }

    // ---- watching it

    /** Whatever recording is in the folder, at -Dtestkit.at=TICK,TICK: how it looks there, and how long it takes. */
    private static void watch() {
        watching = true;
        wait(() -> mc.currentScreen instanceof TitleScreen, 100);
        Feed.push(17303);
        Feed.rest(3);
        Feed.then(() -> start = System.nanoTime());
        Feed.push(1);
        wait(() -> screen().endsWith("ViewerScreen"), 1200);
        Feed.then(() -> say("opened in " + (System.nanoTime() - start) / 1_000_000 + " ms"));
        loaded();
        picture("begin");
        for (String at : System.getProperty("testkit.at", "").split(",")) {
            if (at.isEmpty()) continue;
            Feed.then(() -> ask("go", long.class, Long.parseLong(at)));
            Feed.then(() -> slowest = 0);
            loaded();
            Feed.then(() -> say("at " + at + " the longest frame was " + slowest / 1_000_000 + " ms"));
            picture("at-" + at);
        }
        Feed.push(2);
        for (int i = 0; i < 3; i++) Feed.push(5);
        Feed.then(() -> slowest = frames = 0);
        Feed.then(() -> start = System.nanoTime());
        Feed.then(() -> ask("pace", null, null));
        for (int i = 0; i < 10; i++) {
            Feed.rest(10);
            Feed.then(() -> say("at " + ask("shown", null, null) + " the longest of half a second " + ask("pace", null, null) + ", still to come " + ask("waiting", null, null)));
        }
        Feed.then(() -> say("five seconds at 8x: " + frames + " frames, the longest " + slowest / 1_000_000 + " ms, now at " + ask("shown", null, null)));
        picture("fast");
        Feed.tap(Keyboard.KEY_ESCAPE);
        Feed.rest(10);
        Feed.then(mc::scheduleStop);
    }

    public static void frame() {
        long now = System.nanoTime();
        slowest = Math.max(slowest, now - lastFrame);
        lastFrame = now;
        frames++;
        if (!watching) return;
        Feed.hold();
        TimebarScenarios.frame();
        ArchiveScenarios.frame();
        Feed.moved(dragging ? 6 : 0, dragging ? -2 : 0); // and not where somebody moves the real one
    }

    private static void script() {
        watching = true;
        wait(() -> mc.currentScreen instanceof TitleScreen, 100);
        Feed.rest(20);
        picture("title");
        Feed.push(17303);
        Feed.rest(5);
        picture("list");
        Feed.then(() -> files = files()); // the game itself writes the statistics on the way through its menus
        Feed.then(() -> mark0 = (long) recorder("tick"));
        Feed.push(1);
        wait(() -> screen().endsWith("ViewerScreen"), 400);
        Feed.rest(3);
        picture("opening");
        loaded();
        picture("opened");
        Feed.then(() -> {
            ask("go", long.class, pictured);
            ask("hide", boolean.class, true);
        });
        loaded();
        picture("replay");
        Feed.then(() -> put(X + 0.5, Y + 16, Z - 12, 0, 40));
        loaded();
        picture("replay-above");
        Feed.then(() -> put(X + 20, Y + 14, Z - 16, 40, 25));
        Feed.then(() -> ask("hide", boolean.class, false));
        loaded();
        picture("free");
        Feed.then(() -> Feed.key(Keyboard.KEY_W, true, 'w'));
        Feed.then(() -> Feed.key(Keyboard.KEY_SPACE, true, ' '));
        Feed.rest(20);
        Feed.then(() -> Feed.key(Keyboard.KEY_W, false, 'w'));
        Feed.then(() -> Feed.key(Keyboard.KEY_SPACE, false, ' '));
        Feed.rest(3);
        picture("flown");
        Feed.then(() -> Feed.mouse(Feed.LEFT, true, mc.displayWidth / 2, mc.displayHeight / 2, 0));
        Feed.then(() -> dragging = true);
        Feed.rest(8);
        Feed.then(() -> dragging = false);
        Feed.then(() -> Feed.mouse(Feed.LEFT, false, mc.displayWidth / 2, mc.displayHeight / 2, 0));
        Feed.rest(3);
        picture("turned");
        Feed.tap(Keyboard.KEY_F5);
        Feed.tap(Keyboard.KEY_F5);
        loaded();
        picture("behind");
        Feed.then(() -> ask("go", long.class, 170L));
        Feed.then(() -> put(X + 0.5, Y + 4, Z - 4, 0, 10));
        loaded();
        picture("gold");
        Feed.then(() -> ask("go", long.class, pictured));
        loaded();
        picture("gold-gone");
        Feed.push(6); // to the free camera and round to the eyes
        Feed.then(() -> ask("go", long.class, 60L));
        Feed.push(2);
        Feed.rest(20);
        Feed.then(() -> say("after a second at 1x: " + ask("shown", null, null)));
        Feed.push(5);
        Feed.push(5);
        Feed.then(() -> mark = (long) ask("shown", null, null));
        Feed.rest(20);
        Feed.then(() -> say("a second at 4x: " + ((long) ask("shown", null, null) - mark)));
        picture("playing");
        Feed.push(2);
        for (int i = 0; i < 10; i++) {
            long at = 61 + i * 2;
            Feed.then(() -> ask("go", long.class, at));
            Feed.rest(1);
            Feed.then(() -> say("numbers " + at + " " + ask("numbers", null, null)));
        }
        Feed.push(8);
        Feed.rest(2);
        Feed.then(() -> mark = (long) ask("shown", null, null));
        Feed.tap(Keyboard.KEY_RIGHT);
        Feed.push(3);
        Feed.push(1);
        Feed.rest(2);
        Feed.then(() -> say("two steps on and one back: " + ((long) ask("shown", null, null) - mark)));
        after();
    }

    /** Leaves, and nothing is as if somebody had watched: the files are the same, and playing goes on and is recorded. */
    private static void after() {
        Feed.tap(Keyboard.KEY_ESCAPE);
        Feed.rest(20);
        picture("left");
        Feed.then(() -> {
            say(((long) recorder("tick") == mark0 ? "ok" : "FAILED") + " nothing was recorded while watching");
            Map<String, String> now = files();
            say((now.equals(files) ? "ok " : "FAILED ") + "files of worlds, statistics and recordings: " + now.size() + ", " + (now.equals(files) ? "none changed" : "changed"));
            now.forEach((f, hash) -> {
                if (!hash.equals(files.get(f))) say("changed " + f);
            });
        });
        // and playing goes on as if nothing had been watched
        Feed.then(() -> {
            mark = (long) recorder("tick");
            mc.interactionManager = new net.minecraft.client.SingleplayerInteractionManager(mc);
            mc.startGame("bbx-test", "bbx-test", 0);
            mc.setScreen(null);
        });
        Feed.rest(60);
        Feed.then(() -> say((!mc.world.isRemote && (long) recorder("tick") >= mark + 50 && mc.world.getBlockId(X, Y, Z) == Block.STONE.id ? "ok" : "FAILED") + " the real world is played and recorded again"));
        picture("again");
        Feed.rest(5);
        Feed.then(mc::scheduleStop);
    }

    public static void step(Minecraft game) {
        mc = game;
        if (!watching) {
            // the recorder is asked only when told to: the game is also run without the mod
            long starve = Long.getLong("testkit.starve", -1), saveAt = Long.getLong("testkit.save", -1);
            if (game.world != null && starve >= 0 && (long) recorder("tick") == starve) starve();
            if (game.world != null && !saved && saveAt >= 0 && (long) recorder("tick") == saveAt) {
                saved = true;
                save("key");
            }
            return;
        }
        if (until != null) {
            boolean done = until.getAsBoolean();
            if (!done && --patience > 0) return;
            if (!done) say("FAILED waited too long on " + screen());
            until = null;
        }
        Feed.step();
    }

    /** -Dtestkit.starve=TICK in any scenario: the thread that writes gets no memory, and leaves a hole. */
    private static void starve() {
        try {
            var when = Class.forName("blackbox.core.Writer").getDeclaredField("starveIn");
            when.setAccessible(true);
            ((java.util.concurrent.atomic.AtomicInteger) when.get(null)).set(1);
        } catch (ReflectiveOperationException e) {
            say("FAILED starve: " + e);
        }
    }

    static void wait(BooleanSupplier what, int ticks) {
        Feed.then(() -> {
            until = what;
            patience = ticks;
        });
    }

    static void loaded() {
        Feed.rest(2);
        wait(() -> (int) ask("waiting", null, null) == 0, 600);
        Feed.rest(50); // the pieces are built in the background, and the eyes get used to the light
    }

    static String screen() {
        return mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getName();
    }

    static Object ask(String method, Class<?> type, Object value) {
        try {
            return type == null ? mc.currentScreen.getClass().getMethod(method).invoke(mc.currentScreen) : mc.currentScreen.getClass().getMethod(method, type).invoke(mc.currentScreen, value);
        } catch (ReflectiveOperationException e) {
            say("FAILED " + method + " on " + screen() + ": " + (e.getCause() == null ? e : e.getCause()));
            return 0;
        }
    }

    static void put(double x, double y, double z, float yaw, float pitch) {
        try {
            mc.currentScreen.getClass().getMethod("put", double.class, double.class, double.class, float.class, float.class).invoke(mc.currentScreen, x, y, z, yaw, pitch);
        } catch (ReflectiveOperationException e) {
            say("FAILED put: " + e);
        }
    }

    private static Object at(double right, double up) {
        return call("at", right, up);
    }

    static Object call(String method, double right, double up) {
        try {
            return mc.currentScreen.getClass().getMethod(method, double.class, double.class).invoke(mc.currentScreen, right, up);
        } catch (ReflectiveOperationException e) {
            say("FAILED at: " + e);
            return null;
        }
    }

    static void picture(String name) {
        Feed.then(() -> shot(name));
    }

    static void shot(String name) {
        String said = net.minecraft.client.Screenshot.take(Minecraft.getRunDirectory(), mc.displayWidth, mc.displayHeight);
        File taken = new File(new File(Minecraft.getRunDirectory(), "screenshots"), said.substring(said.lastIndexOf(' ') + 1));
        if (!taken.renameTo(new File(taken.getParentFile(), name + ".png"))) say("FAILED picture " + name);
    }

    /** Every file of the worlds and the statistics with its content. */
    static Map<String, String> files() {
        Map<String, String> all = new TreeMap<>();
        Path root = Minecraft.getRunDirectory().toPath();
        for (String dir : new String[]{"saves", "stats", "blackbox/moments"}) try (Stream<Path> found = Files.walk(root.resolve(dir))) {
            for (Path f : (Iterable<Path>) found.filter(Files::isRegularFile)::iterator) {
                byte[] hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f));
                all.put(root.relativize(f).toString(), HexFormat.of().formatHex(hash) + " " + Files.getLastModifiedTime(f));
            }
        } catch (IOException | java.security.GeneralSecurityException e) {
            say("FAILED files: " + e);
        }
        return all;
    }
}
