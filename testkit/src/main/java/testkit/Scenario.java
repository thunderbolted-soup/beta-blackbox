package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.ClientPlayerEntity;

import java.lang.reflect.Method;
import java.util.Arrays;

/**
 * -Dtestkit.scenario=boot | fall | walk | fault | key | nosave | sunk | idle | cost, or see {@link CauseScenarios}, {@link HurtScenarios}, {@link MoveScenarios},
 * {@link ThreadScenarios}, {@link LevelScenarios}, {@link InputScenarios}, {@link InteractScenarios}, {@link SoundScenarios}, {@link SettingsScenarios}, {@link MobScenarios},
 * {@link CoverScenarios}, {@link PlayScenarios}, {@link WorldScenarios}, {@link CrewScenarios}, {@link InsideScenarios}, {@link OddScenarios},
 * {@link FaultScenarios}, {@link LightScenarios}, {@link PauseScenarios}, {@link MechanicsScenarios}, {@link RenderScenarios}
 */
public final class Scenario {
    static final String NAME = System.getProperty("testkit.scenario", "idle");
    /** What measures frames runs as if the window had focus. */
    public static final boolean AWAKE = java.util.Set.of("cost", "slowdisk", "shots", "play").contains(NAME) || Measure.ON;
    static final int X = 8, Y = 100, Z = 8;
    /** Times faster than normal. */
    public static float speed = Float.parseFloat(System.getProperty("testkit.speed", "1"));
    private static int t;
    private static int frames;
    private static long mark, lastFrame;
    private static final long[] TIMES = new long[200_000];
    private static int times;
    private static final long[] TICKS = new long[1024];
    private static int ticks;
    private static final StringBuilder COST = new StringBuilder();

    private Scenario() {
    }

    static void say(String s) {
        System.out.println("TESTKIT " + s);
    }

    static Object recorder(String method) {
        try {
            Object r = Class.forName("blackbox.mod.Blackbox").getMethod("recorder").invoke(null);
            Method m = r.getClass().getMethod(method);
            return m.invoke(r);
        } catch (Exception e) {
            say("FAILED " + method + ": " + e);
            return null;
        }
    }

    static void platform(Minecraft mc, int radius) {
        for (int x = X - radius; x <= X + radius; x++) {
            for (int z = Z - radius; z <= Z + radius; z++) {
                mc.world.setBlock(x, Y, z, Block.STONE.id);
                for (int y = Y + 1; y < Y + 5; y++) mc.world.setBlock(x, y, z, 0);
            }
        }
    }

    static void place(ClientPlayerEntity p, double feet) {
        p.velocityX = p.velocityY = p.velocityZ = 0;
        // a hair above the floor: a hair below it the player falls straight through
        p.setPosition(X + 0.5, feet + 1.63, Z + 0.5);
    }

    public static void tick(Minecraft mc) {
        if (ViewerScenarios.watching) return; // that world is a recording
        if (PlayScenarios.ON) {
            PlayScenarios.tick(mc);
            return;
        }
        t++;
        Measure.tick(t, mc);
        if (t > 1 && t % Integer.getInteger("testkit.truth", Integer.MAX_VALUE) == 0) WorldScenarios.truth(mc, 8);
        if (t > 1 && t % Integer.getInteger("testkit.people", Integer.MAX_VALUE) == 0) WorldScenarios.people();
        if (t == Integer.getInteger("testkit.profileFrom", 1) && Boolean.getBoolean("testkit.profile")) Profile.begin();
        SaveScenarios.also(t);
        MechanicsScenarios.also(t);
        ClientPlayerEntity p = mc.player;
        mc.options.difficulty = 0;
        // -Dtestkit.built=true: every built section goes to the disk, not only to the last minute in memory
        if (t == 5 && Boolean.getBoolean("testkit.built")) {
            blackbox.core.Levels now = ((blackbox.core.Settings) recorder("settings")).levels;
            LevelScenarios.levels(now.with(blackbox.core.Category.RENDER, blackbox.core.Level.DEBUG, blackbox.core.Level.DEBUG));
        }
        if (t == 5) {
            platform(mc, 10);
            place(p, Y + 1);
            say("ready");
        }
        if (t == 6 && !ViewerScenarios.NAMES.contains(NAME)) mc.world.setTime(Integer.getInteger("testkit.time", 6000)); // once: scheduled block ticks wait for the clock
        switch (NAME) {
            case "boot" -> { // only starts and stops: tools/startups.py
                if (t == Integer.getInteger("testkit.ticks", 20)) mc.scheduleStop();
            }
            case "fall" -> {
                if (t == 60) place(p, Y + 13);
                if (t == 180) mc.scheduleStop();
            }
            case "walk" -> {
                speed = 3;
                if (t > 20) {
                    p.yaw += 3;
                    if (t == 21) p.updateKey(mc.options.forwardKey.code, true);
                    if (t % 100 == 81) p.updateKey(mc.options.jumpKey.code, true);
                    if (t % 100 == 0) p.updateKey(mc.options.jumpKey.code, false);
                }
                if (t == 1220) {
                    save("key");
                }
                if (t == 1300) mc.scheduleStop();
            }
            case "fault" -> {
                if (t == 60) recorder("injectFault");
                if (t == 160) {
                    say("alive after fault, recorder active=" + recorder("active"));
                    mc.scheduleStop();
                }
            }
            case "key" -> {
                if (t == 60) press(java.awt.event.KeyEvent.VK_F9);
                if (t == 160) mc.scheduleStop();
            }
            case "cost" -> cost(mc);
            case "renderers" -> renderers(mc);
            case "sunk" -> { // the feet a hair below the surface of thick ground, then walking
                if (t == 10) for (int x = X - 10; x <= X + 10; x++) for (int z = Z - 10; z <= Z + 10; z++)
                    for (int y = Y - 5; y < Y; y++) mc.world.setBlock(x, y, z, Block.STONE.id);
                if (t == 60) p.setPosition(X + 0.5, Y + 1 + 1.62, Z + 0.5);
                if (t > 65) p.input.updateKey(mc.options.forwardKey.code, true);
                if (t == 130) save("key");
                if (t == 200) mc.scheduleStop();
            }
            case "nosave" -> {
                if (t == 50) set("saveOnDamage", false);
                if (t == 60) place(p, Y + 13);
                if (t == 200) set("saveOnDamage", true);
                if (t == 210) place(p, Y + 13);
                if (t == 330) mc.scheduleStop();
            }
            default -> {
                if (CauseScenarios.tick(NAME, t, mc) || HurtScenarios.tick(NAME, t, mc) || MoveScenarios.tick(NAME, t, mc)
                        || ThreadScenarios.tick(NAME, t, mc) || LevelScenarios.tick(NAME, t, mc) || InputScenarios.tick(NAME, t, mc)
                        || InteractScenarios.tick(NAME, t, mc) || SoundScenarios.tick(NAME, t, mc)
                        || SettingsScenarios.tick(NAME, t, mc) || MobScenarios.tick(NAME, t, mc) || CoverScenarios.tick(NAME, t, mc)
                        || WorldScenarios.tick(NAME, t, mc) || CrewScenarios.tick(NAME, t, mc) || InsideScenarios.tick(NAME, t, mc) || OddScenarios.tick(NAME, t, mc)
                        || FaultScenarios.tick(NAME, t, mc) || PauseScenarios.tick(NAME, t, mc) || MechanicsScenarios.tick(NAME, t, mc) || LightScenarios.tick(NAME, t, mc)
                        || RenderScenarios.tick(NAME, t, mc) || ReviewMechanics.tick(NAME, t, mc) || ViewerScenarios.tick(NAME, t, mc)) return;
                if (t % 5 == 0) say("tick " + recorder("tick"));
            }
        }
    }

    static void set(String setting, Object value) {
        try {
            Object main = Class.forName("blackbox.mod.Config").getField("MAIN").get(null);
            main.getClass().getField(setting).set(main, value);
        } catch (Exception e) {
            say("FAILED setting: " + e);
        }
    }

    private static int races;

    /**
     * Halite race: makes the game forget which renderer chests have, then walks the renderer map on
     * the game thread while chunk builders look chests up again.
     */
    private static void renderers(Minecraft mc) {
        if (t == 30) for (int x = X - 10; x <= X + 10; x += 2) for (int z = Z - 10; z <= Z + 10; z += 2) mc.world.setBlock(x, Y + 1, z, Block.CHEST.id);
        if (t > 40 && t < 400) {
            var dispatcher = net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher.INSTANCE;
            mc.world.setBlocksDirty(X - 10, Y, Z - 10, X + 10, Y + 2, Z + 10);
            long until = System.nanoTime() + 15_000_000;
            try {
                java.lang.reflect.Field map = java.util.Arrays.stream(dispatcher.getClass().getDeclaredFields())
                        .filter(f -> f.getType() == java.util.Map.class).findFirst().orElseThrow();
                map.setAccessible(true);
                while (System.nanoTime() < until) {
                    synchronized (dispatcher) {
                        ((java.util.Map<?, ?>) map.get(dispatcher)).keySet().removeIf(k -> ((Class<?>) k).getName().endsWith("ChestBlockEntity") || k == net.minecraft.block.entity.ChestBlockEntity.class);
                    }
                    try {
                        dispatcher.setWorld(mc.world);
                    } catch (java.util.ConcurrentModificationException e) {
                        races++;
                    }
                }
            } catch (ReflectiveOperationException e) {
                say("FAILED renderers: " + e);
            }
        }
        if (t == 400) {
            say("races=" + races);
            mc.scheduleStop();
        }
    }

    static void save(String reason) {
        try {
            Class.forName("blackbox.mod.Blackbox").getMethod("save", String.class).invoke(null, reason);
        } catch (Exception e) {
            say("FAILED save: " + e);
        }
    }

    /**
     * Real keys and a real mouse go to whatever window Windows has in front, whatever Display.isActive says. Only with
     * -Dtestkit.hands=true, and that only when the user is there and has agreed.
     */
    static java.awt.Robot hands() throws java.awt.AWTException {
        if (!Boolean.getBoolean("testkit.hands")) throw new IllegalStateException("real keys are locked: -Dtestkit.hands=true, only when the user agrees");
        return new java.awt.Robot();
    }

    private static void press(int key) {
        new Thread(() -> {
            try {
                say("window active=" + org.lwjgl.opengl.Display.isActive());
                java.awt.Robot robot = hands();
                robot.keyPress(key);
                robot.delay(80);
                robot.keyRelease(key);
            } catch (Exception e) {
                say("FAILED key: " + e);
            }
        }).start();
    }

    /**
     * Recording on and off in turn, 24 ticks each, in the same place. The first ticks of a turn are not counted. The
     * first minute is not either: the code is still being compiled then. -Dtestkit.turn=300: every turn lasts until the
     * chunks around are copied, and what is counted comes after that.
     */
    private static void cost(Minecraft mc) {
        int first = Integer.getInteger("testkit.first", 1200), turn = Integer.getInteger("testkit.turn", 24), settle = turn > 200 ? 120 : 4, turns = Integer.getInteger("testkit.turns", 120); // on off off on, so that a slow drift cancels out
        int mobs = Integer.getInteger("testkit.mobs", 0);
        if (mobs > 0) { // or peaceful takes the zombies away; at night they do not burn, behind a wall they do not fall
            mc.options.difficulty = 1;
            mc.player.health = 20;
            if (t == 90) {
                set("saveOnDamage", false);
                mc.world.setTime(18000);
                for (int i = -11; i <= 11; i++) for (int y = Y; y < Y + 4; y++) for (int side = -11; side <= 11; side += 22) {
                    mc.world.setBlock(X + i, y, Z + side, Block.STONE.id);
                    mc.world.setBlock(X + side, y, Z + i, Block.STONE.id);
                }
            }
            if (t % 600 == 0) say("mobs near " + mc.world.entities.stream().filter(e -> e instanceof net.minecraft.entity.MobEntity m && m.getDistance(mc.player) < 32).count() + " of " + mc.world.entities.size());
        }
        if (t == 100) CauseScenarios.mobs(mc, mobs);
        if (t > 100) { // round and round, one circle a turn, so that every turn sees and does the same
            if (t == 101) mc.player.updateKey(mc.options.forwardKey.code, true);
            mc.player.yaw += 360F / turn;
        }
        if (t < first) return;
        int n = (t - first) / turn, at = (t - first) % turn;
        if (at == 0 && n < turns) {
            boolean on = n % 4 == 0 || n % 4 == 3;
            set("recording", on);
            mark = on ? 1 : 0;
        }
        if (at == settle) times = frames = ticks = 0;
        if (at == turn - 1 && n < turns) {
            long[] sorted = Arrays.copyOf(TIMES, times);
            Arrays.sort(sorted);
            long sum = 0;
            for (long v : sorted) sum += v;
            COST.append(String.format(java.util.Locale.ROOT, "%s mean=%.3fms p99=%.3fms frames=%d tick=%.4fms%n", mark == 1 ? "on " : "off",
                    sum / 1e6 / times, sorted[times * 99 / 100] / 1e6, times, median(TICKS, ticks) / 1e6));
        }
        if (n >= turns) {
            for (String line : COST.toString().split("\\R")) say("cost " + line);
            try { // the mod's own counter, over the last ten recorded seconds
                Class<?> c = Class.forName("blackbox.mod.Cost");
                say("counter " + c.getMethod("perTick").invoke(null) + " ms, most " + c.getMethod("most").invoke(null) + " " + c.getMethod("mostPerTick").invoke(null) + " ms");
            } catch (ReflectiveOperationException e) {
                say("FAILED counter: " + e);
            }
            mc.scheduleStop();
        }
    }

    private static double median(long[] values, int count) {
        long[] sorted = Arrays.copyOf(values, count);
        Arrays.sort(sorted);
        return count == 0 ? 0 : sorted[count / 2];
    }

    /** How long the whole Minecraft.tick took. */
    public static void ticked(long nanos) {
        Measure.ticked(nanos);
        if (ticks < TICKS.length) TICKS[ticks++] = nanos;
    }

    public static void frame() {
        LevelScenarios.frame();
        SoundScenarios.frame();
        CoverScenarios.frame();
        PlayScenarios.frame();
        long now = System.nanoTime();
        if (lastFrame != 0) Measure.frame(now - lastFrame);
        if (lastFrame != 0 && times < TIMES.length) TIMES[times++] = now - lastFrame;
        lastFrame = now;
        frames++;
    }
}
