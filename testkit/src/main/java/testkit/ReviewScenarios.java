package testkit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.TitleScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static testkit.Scenario.*;
import static testkit.ViewerScenarios.ask;
import static testkit.ViewerScenarios.loaded;
import static testkit.ViewerScenarios.mc;
import static testkit.ViewerScenarios.picture;
import static testkit.ViewerScenarios.screen;

/**
 * The review of the viewer, by somebody who did not write it. The recordings are put into blackbox/moments of the run
 * beforehand, and it is started with --keep yes.
 * gauntlet: opens every one of them, goes everywhere in it, does everything with it, leaves.
 * openings: opens the newest -Dtestkit.times=100 times and counts memory and threads.
 * mishaps: the window changes its size, the screen or the world is taken away from under the viewer; then somebody plays.
 * cutoff: the game is closed while a recording is on the screen.
 * drawn: in an ordinary game, how long the game takes on the way to the renderer of an entity that draws nothing.
 * sizes: every part of the screen that can be open, in a window of -Dtestkit.size=WxH.
 * textures: the textures are changed, every set there is, while a recording is on the screen and while the list is.
 * viewercrash: the game breaks down while a recording is on the screen. The files of the worlds as they were before are in
 * the run, in files-before.txt, to be compared by whoever starts it.
 * prefs: the speed of the free camera and the hints, as the settings say.
 */
final class ReviewScenarios {
    static final java.util.Set<String> NAMES = java.util.Set.of("gauntlet", "openings", "mishaps", "cutoff", "sizes", "drawn", "prefs", "textures", "viewercrash");
    private static Map<String, String> before;
    private static int files, at;

    private ReviewScenarios() {
    }

    static void tick(int t, Minecraft game) {
        if (t == 1) for (String s : new String[]{"saveOnJump", "saveOnDamage", "saveOnDeath"}) set(s, false);
        if (NAME.equals("drawn")) {
            if (t == 100) drawn();
            return;
        }
        if (t != 40) return;
        ViewerScenarios.leave(game);
        ViewerScenarios.watching = true;
        ViewerScenarios.wait(() -> mc.currentScreen instanceof TitleScreen, 100);
        Feed.then(() -> before = state());
        Feed.push(17303);
        Feed.rest(3);
        switch (NAME) {
            case "gauntlet" -> Feed.then(() -> {
                files = saved().size();
                say("recordings in the list: " + files);
                Feed.then(ReviewScenarios::next);
            });
            case "openings" -> openings();
            case "mishaps" -> mishaps();
            case "cutoff" -> cutoff();
            case "textures" -> textures();
            case "viewercrash" -> crash();
            case "prefs" -> prefs();
            default -> sizes();
        }
    }

    // ---- everything with every recording

    private static void next() {
        if (at >= files) {
            Feed.then(() -> same("after all of them"));
            play();
            Feed.then(mc::scheduleStop);
            return;
        }
        choose(at++);
        long[] start = {System.nanoTime()};
        Feed.push(1);
        ViewerScenarios.wait(() -> screen().endsWith("ViewerScreen") || trouble() != null, 1200);
        Feed.then(() -> {
            if (!screen().endsWith("ViewerScreen")) {
                say(name() + ": not opened, says \"" + trouble() + "\"");
                Feed.then(ReviewScenarios::next);
                return;
            }
            say(name() + ": opened in " + (System.nanoTime() - start[0]) / 1_000_000 + " ms");
            everywhere(at == 1);
        });
    }

    private static void everywhere(boolean first) {
        if (first) { // the lists of numbers and layers stay open for the next ones
            Feed.push(8);
            Feed.push(9);
            for (int i = 0; i < 5; i++) Feed.push(20 + i);
        }
        Feed.rest(10);
        String n = name();
        Feed.then(() -> ViewerScenarios.shot(n + "-first"));
        for (int way : new int[]{Keyboard.KEY_RIGHT, Keyboard.KEY_LEFT}) for (int i = 0; i < 5; i++) Feed.tap(way);
        for (double part : new double[]{0, 1, 0.5, 0.25, 0.75}) {
            Feed.then(() -> ask("go", long.class, tick(part)));
            Feed.rest(3);
            for (int i = 0; i < 3; i++) Feed.tap(Keyboard.KEY_F5); // through all views
            double x = part;
            Feed.then(() -> { // presses everywhere
                for (int i = 0; i < 40; i++) ViewerScenarios.call("open", i % 8 / 4.0 - 0.9, i / 8 / 3.0 - 0.8);
            });
            Feed.rest(2);
            if (x == 0.5) {
                loaded();
                Feed.then(() -> ViewerScenarios.shot(n + "-middle"));
            }
        }
        Feed.push(2);
        for (int i = 0; i < 3; i++) Feed.push(5);
        Feed.rest(40);
        for (int i = 0; i < 3; i++) Feed.push(4);
        Feed.then(() -> say(n + ": still there " + screen().endsWith("ViewerScreen") + ", at " + ask("shown", null, null)));
        Feed.then(() -> ViewerScenarios.shot(n + "-last"));
        Feed.then(() -> ask("close", null, null));
        Feed.rest(5);
        Feed.then(() -> say(n + ": " + memory()));
        Feed.then(ReviewScenarios::next);
    }

    private static long tick(double part) {
        long first = (long) ask("first", null, null), last = (long) ask("last", null, null);
        return first + Math.round((last - first) * part);
    }

    // ---- again and again

    private static void openings() {
        int times = Integer.getInteger("testkit.times", 100);
        for (int i = 1; i <= times; i++) {
            int n = i;
            Feed.push(1);
            ViewerScenarios.wait(() -> screen().endsWith("ViewerScreen"), 1200);
            Feed.rest(i % 10 == 1 ? 40 : 6);
            Feed.then(() -> ask("close", null, null));
            Feed.rest(3);
            if (i % 10 == 1 || i == times) Feed.then(() -> say("opened " + n + " times: " + memory()));
        }
        Feed.then(() -> same("after " + times + " openings"));
        play();
        Feed.then(mc::scheduleStop);
    }

    static String memory() {
        for (int i = 0; i < 3; i++) System.gc();
        Runtime r = Runtime.getRuntime();
        Map<String, Integer> threads = new TreeMap<>();
        for (Thread t : Thread.getAllStackTraces().keySet()) threads.merge(t.getName().replaceAll("[0-9].*", "").trim(), 1, Integer::sum);
        long direct = 0;
        for (var b : ManagementFactory.getPlatformMXBeans(java.lang.management.BufferPoolMXBean.class)) direct += Math.max(0, b.getMemoryUsed());
        return (r.totalMemory() - r.freeMemory()) / 1_000_000 + " MB, buffers " + direct / 1_000_000 + " MB, threads " + ManagementFactory.getThreadMXBean().getThreadCount() + " " + threads;
    }

    // ---- what nobody should do

    private static void mishaps() {
        open();
        loaded();
        for (int[] size : new int[][]{{1920, 1080}, {320, 240}, {854, 480}}) {
            Feed.then(() -> resize(size[0], size[1]));
            Feed.rest(20);
            Feed.then(() -> say("window " + mc.displayWidth + "x" + mc.displayHeight + ", " + screen()));
            picture("size-" + size[0]);
        }
        Feed.push(2);
        Feed.then(() -> mc.setScreen(null)); // as a key of some mod may do
        Feed.rest(20);
        Feed.then(() -> say((screen().endsWith("ViewerScreen") ? "ok" : "FAILED") + " somebody has closed the screen of the viewer, there is " + screen() + ", world " + mc.world));
        Feed.then(() -> { // what is left of the way out of any world
            if (!screen().endsWith("ViewerScreen")) mc.setScreen(new net.minecraft.client.gui.screen.GameMenuScreen());
        });
        Feed.rest(5);
        Feed.then(() -> { // the way the game goes when memory runs out
            mc.cleanHeap();
            mc.setScreen(new TitleScreen());
        });
        Feed.rest(20);
        Feed.then(() -> same("after the world was taken away"));
        play();
        Feed.rest(5);
        Feed.then(() -> { // it can be watched after all that
            ViewerScenarios.leave(mc);
            before = state();
        });
        Feed.rest(5);
        Feed.push(17303);
        Feed.rest(3);
        open();
        loaded();
        picture("after-all");
        Feed.then(() -> ask("close", null, null));
        Feed.rest(5);
        Feed.then(() -> same("after watching again"));
        Feed.then(mc::scheduleStop);
    }

    private static void cutoff() {
        open();
        Feed.push(2);
        Feed.rest(30);
        Feed.then(() -> {
            written("files-before.txt");
            say("closing the game");
        });
        Feed.then(mc::scheduleStop);
    }

    private static void written(String name) {
        try {
            StringBuilder s = new StringBuilder();
            ViewerScenarios.files().forEach((f, hash) -> s.append(f).append('\t').append(hash).append('\n'));
            java.nio.file.Files.writeString(Minecraft.getRunDirectory().toPath().resolve(name), s);
        } catch (java.io.IOException e) {
            say("FAILED files: " + e);
        }
    }

    private static void crash() {
        open();
        loaded();
        Feed.push(2);
        Feed.rest(30);
        Feed.then(() -> {
            written("files-before.txt");
            say("breaking down on " + screen());
            throw new RuntimeException("testkit: the game breaks down while somebody watches");
        });
    }

    private static void textures() {
        open();
        Feed.then(() -> ask("go", long.class, tick(0.5)));
        loaded();
        picture("textures-before");
        Feed.then(() -> {
            var packs = mc.texturePacks.getAvailable();
            var was = mc.texturePacks.selected;
            say("sets of textures: " + packs.size() + ", now " + was.name);
            for (int i = 0; i < packs.size(); i++) {
                int n = i;
                var pack = (net.minecraft.client.resource.pack.TexturePack) packs.get(i);
                Feed.then(() -> {
                    mc.texturePacks.select(pack);
                    mc.textureManager.reload();
                });
                Feed.rest(20);
                ViewerScenarios.wait(() -> screen().endsWith("ViewerScreen"), 1200); // StationAPI covers the screen while it reads the textures anew
                loaded();
                Feed.then(() -> say("with " + pack.name + ": " + screen() + ", " + memory()));
                picture("textures-" + n);
            }
            Feed.then(() -> ask("close", null, null));
            Feed.rest(5);
            Feed.then(() -> {
                mc.texturePacks.select(was);
                mc.textureManager.reload();
            });
            Feed.rest(20);
            picture("textures-list");
            Feed.push(1);
            ViewerScenarios.wait(() -> screen().endsWith("ViewerScreen"), 1200);
            Feed.then(() -> ask("go", long.class, tick(0.5)));
            loaded();
            picture("textures-again");
            Feed.then(() -> ask("close", null, null));
            Feed.rest(5);
            Feed.then(() -> same("after the textures"));
            play();
            Feed.then(mc::scheduleStop);
        });
    }

    private static double[] from;
    private static long since;

    private static void prefs() {
        open();
        loaded();
        for (int speed : new int[]{12, 48, 4}) {
            Feed.then(() -> {
                set("cameraSpeed", speed);
                ViewerScenarios.put(mc.player.x, mc.player.y + 20, mc.player.z, 0, 0);
            });
            Feed.rest(5);
            Feed.then(() -> Feed.key(Keyboard.KEY_W, true, 'w'));
            Feed.rest(5);
            Feed.then(() -> {
                from = new double[]{mc.camera.x, mc.camera.z};
                since = System.nanoTime();
            });
            Feed.rest(40);
            Feed.then(() -> {
                double far = Math.hypot(mc.camera.x - from[0], mc.camera.z - from[1]), seconds = (System.nanoTime() - since) / 1e9;
                say(String.format(java.util.Locale.ROOT, "cameraSpeed %d: %.1f blocks in %.2f s, %.1f blocks a second", speed, far, seconds, far / seconds));
                Feed.key(Keyboard.KEY_W, false, 'w');
            });
        }
        Feed.then(() -> set("cameraSpeed", 12));
        for (boolean on : new boolean[]{true, false}) {
            Feed.then(() -> set("viewerHints", on));
            Feed.rest(5);
            picture("hints-" + on);
        }
        Feed.then(() -> set("viewerHints", true));
        Feed.then(() -> ask("close", null, null));
        Feed.rest(5);
        Feed.then(mc::scheduleStop);
    }

    private static void drawn() {
        var all = net.minecraft.client.render.entity.EntityRenderDispatcher.INSTANCE;
        net.minecraft.entity.Entity e = new net.minecraft.entity.LightningEntity(mc.world, X, Y + 20, Z);
        Map<Object, Object> renderers = null;
        for (var f : all.getClass().getDeclaredFields()) if (Map.class.isAssignableFrom(f.getType())) try {
            f.setAccessible(true);
            @SuppressWarnings("unchecked") Map<Object, Object> m = (Map<Object, Object>) f.get(all);
            if (m.containsKey(net.minecraft.entity.LightningEntity.class)) renderers = m;
        } catch (ReflectiveOperationException x) {
            say("FAILED renderers: " + x);
        }
        Object was = renderers.put(net.minecraft.entity.LightningEntity.class, new net.minecraft.client.render.entity.EntityRenderer() {
            @Override
            public void render(net.minecraft.entity.Entity entity, double x, double y, double z, float yaw, float pitch) {
            }

            @Override
            public void postRender(net.minecraft.entity.Entity entity, double x, double y, double z, float yaw, float pitch) {
            }
        });
        for (int turn = 0; turn < 12; turn++) {
            long start = System.nanoTime();
            for (int i = 0; i < 500_000; i++) all.render(e, 1);
            say("one entity on its way to the renderer: " + (System.nanoTime() - start) / 500_000.0 + " ns");
        }
        renderers.put(net.minecraft.entity.LightningEntity.class, was);
        mc.scheduleStop();
    }

    // ---- how it looks

    private static void sizes() {
        String[] size = System.getProperty("testkit.size", "854x480").split("x");
        Feed.then(() -> resize(Integer.parseInt(size[0]), Integer.parseInt(size[1])));
        Feed.rest(20);
        picture("list");
        Feed.push(5); // delete, and no
        Feed.rest(5);
        picture("ask");
        Feed.push(1);
        Feed.rest(5);
        open();
        loaded();
        picture("plain");
        Feed.then(() -> ask("go", long.class, Long.getLong("testkit.at", tick(0.5))));
        Feed.push(8);
        loaded();
        picture("numbers");
        Feed.push(9);
        for (int i = 0; i < 5; i++) Feed.push(20 + i);
        Feed.rest(5);
        picture("layers");
        Feed.push(6);
        Feed.rest(30);
        picture("behind");
        Feed.push(9);
        Feed.then(() -> { // whatever holds something and is on the screen
            for (int i = 0; i < 4000 && ViewerScenarios.call("open", i % 80 / 40.0 - 1, i / 80 / 25.0 - 1) == null; i++) ;
        });
        Feed.rest(3);
        picture("inside");
        Feed.tap(Keyboard.KEY_ESCAPE); // the chest closes: numbers and the words of the layers at once
        Feed.rest(3);
        picture("words");
        Feed.then(() -> ask("close", null, null));
        Feed.rest(5);
        Feed.then(() -> { // the settings of the viewer are at the end of the first page
            try {
                Class<?> page = Class.forName("blackbox.mod.screen.MainPage");
                Object made = page.getConstructor(net.minecraft.client.gui.screen.Screen.class).newInstance(mc.currentScreen);
                mc.setScreen((net.minecraft.client.gui.screen.Screen) made);
                List<?> rows = (List<?>) page.getField("rows").get(made);
                page.getMethod("scrollTo", Class.forName("blackbox.mod.screen.Row")).invoke(made, rows.get(rows.size() - 1));
            } catch (ReflectiveOperationException e) {
                say("FAILED settings: " + e);
            }
        });
        Feed.rest(5);
        picture("settings");
        Feed.then(mc::scheduleStop);
    }

    // ---- small things

    private static void open() {
        Feed.push(1);
        ViewerScenarios.wait(() -> screen().endsWith("ViewerScreen"), 1200);
        Feed.rest(5);
    }

    static void resize(int wide, int high) {
        try {
            Display.setDisplayMode(new DisplayMode(wide, high));
        } catch (org.lwjgl.LWJGLException e) {
            say("FAILED size: " + e);
        }
        // the window has no focus: the game learns it here, as it would from Windows
        if (mc.displayWidth != wide || mc.displayHeight != high) try {
            var m = Minecraft.class.getDeclaredMethod(net.fabricmc.loader.api.FabricLoader.getInstance().getMappingResolver()
                    .mapMethodName("intermediary", "net.minecraft.client.Minecraft", "method_2108", "(II)V"), int.class, int.class);
            m.setAccessible(true);
            m.invoke(mc, wide, high);
        } catch (ReflectiveOperationException e) {
            say("resize goes by itself: " + e);
        }
    }

    /** Plays in the real world: nothing of the viewer may be left. */
    private static void play() {
        Feed.then(() -> {
            mc.interactionManager = new net.minecraft.client.SingleplayerInteractionManager(mc);
            mc.startGame("bbx-test", "bbx-test", 0);
            mc.setScreen(null);
            at = (int) (long) recorder("tick");
        });
        Feed.rest(40);
        Feed.then(() -> {
            long ticks = (long) recorder("tick") - at;
            boolean ok = !mc.world.isRemote && ticks >= 25 && mc.player.getClass() != null && !mc.player.getClass().getName().contains("viewer");
            say((ok ? "ok" : "FAILED") + " playing goes on: " + ticks + " ticks recorded, " + mc.player.getClass().getSimpleName() + ", " + screen() + ", culling " + culling());
        });
        picture("played");
    }

    private static void same(String when) {
        Map<String, String> now = state();
        StringBuilder other = new StringBuilder();
        for (String k : new java.util.TreeSet<>(java.util.stream.Stream.concat(before.keySet().stream(), now.keySet().stream()).toList()))
            if (!java.util.Objects.equals(before.get(k), now.get(k))) other.append(k).append(": ").append(before.get(k)).append(" -> ").append(now.get(k)).append("; ");
        say((other.isEmpty() ? "ok " : "FAILED ") + when + ": " + (other.isEmpty() ? "everything as before" : other));
    }

    private static Map<String, String> state() {
        Map<String, String> all = new TreeMap<>();
        all.put("thirdPerson", "" + mc.options.thirdPerson);
        all.put("hideHud", "" + mc.options.hideHud);
        all.put("bob", "" + mc.options.bobView);
        all.put("distance", "" + mc.options.viewDistance);
        all.put("difficulty", "" + mc.options.difficulty);
        all.put("culling", culling());
        all.put("world", "" + mc.world);
        all.put("player", "" + mc.player);
        all.put("camera", "" + mc.camera);
        all.put("hands", mc.interactionManager == null ? "none" : mc.interactionManager.getClass().getName());
        try {
            all.put("on", "" + Class.forName("blackbox.mod.viewer.Viewer").getMethod("on").invoke(null));
        } catch (ReflectiveOperationException e) {
            say("FAILED on: " + e);
        }
        ViewerScenarios.files().forEach((f, hash) -> all.put(f, hash.substring(0, 12))); // the game itself writes the statistics anew on its way through the menus
        return all;
    }

    private static String culling() {
        try {
            return "" + Class.forName("dev.tr7zw.entityculling.EntityCullingMod").getField("enabled").get(null);
        } catch (ReflectiveOperationException e) {
            return "none";
        }
    }

    private static Object field(String name) {
        try {
            var f = mc.currentScreen.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(mc.currentScreen);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static List<?> saved() {
        Object all = field("all");
        return all == null ? new ArrayList<>() : (List<?>) all;
    }

    private static String chosen = "";

    private static void choose(int n) {
        try {
            mc.currentScreen.getClass().getMethod("pick", int.class).invoke(mc.currentScreen, n);
            var trouble = mc.currentScreen.getClass().getDeclaredField("trouble");
            trouble.setAccessible(true);
            trouble.set(mc.currentScreen, null);
            chosen = saved().get(n).toString().replaceAll(".*[\\\\/]([^\\\\/]*)\\.bbx.*", "$1");
        } catch (ReflectiveOperationException e) {
            say("FAILED choose: " + e);
        }
    }

    private static String name() {
        return chosen;
    }

    private static Object trouble() {
        return field("trouble");
    }
}
