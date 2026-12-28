package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.SignEditScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MonsterEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Keyboard;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.util.Arrays;
import java.util.Random;

import static testkit.Feed.*;
import static testkit.Scenario.say;

/**
 * -Dtestkit.scenario=play: ordinary survival by a tireless player, on natural terrain, with keys and clicks. Walks, digs,
 * builds, fights, opens chests, sleeps, writes a sign, goes to the Nether and back, dies, leaves the world and comes back.
 *
 * <p>-Dtestkit.ticks how long, -Dtestkit.dice which player, -Dtestkit.time the hour it begins, -Dtestkit.recording=off to
 * compare, -Dtestkit.first=nether | reload ... what to do first.
 */
public final class PlayScenarios {
    static final boolean ON = System.getProperty("testkit.scenario", "").equals("play");
    private static final int END = Integer.getInteger("testkit.ticks", 6000);
    private static final Random DICE = new Random(Long.getLong("testkit.dice", 1));
    private static final String[] PLAN = {"walk", "dig", "chest", "walk", "build", "sign", "walk", "tower", "walk", "sleep", "nether", "walk", "reload", "walk", "lava", "walk"};

    private static int at = Math.max(0, Arrays.asList(PLAN).indexOf(System.getProperty("testkit.first", "walk"))), t, left, stuck, away, menus, deaths;
    private static String phase = "";
    private static boolean leaving;

    private static final int[] HISTOGRAM = new int[100_000]; // tenths of a millisecond
    private static final long[] LONGEST = new long[12];
    private static final String[] WHEN = new String[LONGEST.length];
    private static long lastFrame;
    private static int skip = 200;

    private PlayScenarios() {
    }

    /** No world: the way back into it. */
    public static void menu(Minecraft mc, Runnable open) {
        if (!leaving || ++menus < 40) return;
        menus = 0;
        leaving = false;
        say("play: the same world again");
        open.run();
    }

    static void tick(Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        t++;
        mc.options.difficulty = 2;
        if (t == 5) {
            if (System.getProperty("testkit.recording", "on").equals("off")) Scenario.set("recording", false);
            mc.world.setTime(Integer.getInteger("testkit.time", 0));
            kit(p);
            say("play begins");
        }
        if (t < 40) return;
        if (t % 1200 == 0) memory();
        if (t >= END) {
            if (t == END) {
                report();
                mc.scheduleStop();
            }
            return;
        }
        if (mc.currentScreen == null && !mc.focused) mc.lockMouse();
        if (mc.currentScreen instanceof DeathScreen) {
            if (!phase.equals("dead")) {
                say("play: dead at " + t + " while " + phase);
                deaths++;
                begin("dead");
                letGo();
                rest(30);
                push(1);
                rest(5);
                then(() -> kit(mc.player));
            }
            Feed.step();
            return;
        }
        if (phase.equals("walk") || phase.equals("fight") || phase.equals("abroad")) {
            Feed.step();
            go(mc, p);
            if (--left > 0) return;
            letGo();
        } else if (Feed.step()) {
            return;
        }
        if (p.dimensionId != 0 && !phase.equals("abroad")) {
            begin("abroad");
            left = 700;
            return;
        }
        if (phase.equals("abroad") && p.dimensionId != 0) {
            begin("back");
            portal(mc, p);
            return;
        }
        next(mc, p);
    }

    private static void begin(String what) {
        phase = what;
        left = 0;
        say("play t=" + t + " " + what);
    }

    private static void kit(ClientPlayerEntity p) {
        Item[] tools = {Item.IRON_SWORD, Item.IRON_PICKAXE, null, null, Item.SIGN, Item.COOKED_PORKCHOP, Item.IRON_SHOVEL};
        for (int i = 0; i < tools.length; i++) if (tools[i] != null) p.inventory.main[i] = new ItemStack(tools[i], 1);
        p.inventory.main[2] = new ItemStack(Block.COBBLESTONE, 64);
        p.inventory.main[3] = new ItemStack(Block.CHEST, 8);
        p.inventory.main[7] = new ItemStack(Block.TORCH, 32);
        p.inventory.main[8] = new ItemStack(Item.COOKED_PORKCHOP, 1);
    }

    private static void hand(int slot) {
        tap(Keyboard.KEY_1 + slot);
    }

    private static void letGo() {
        for (int k : new int[]{Keyboard.KEY_W, Keyboard.KEY_SPACE}) key(k, false, (char) 0);
        mouse(LEFT, false);
    }

    private static void next(Minecraft mc, ClientPlayerEntity p) {
        begin(PLAN[at++ % PLAN.length]);
        switch (phase) {
            case "walk" -> {
                left = 250 + DICE.nextInt(200);
                hand(0);
            }
            case "dig" -> {
                hand(1);
                for (int i = 0; i < 4; i++) {
                    float yaw = i * 90, pitch = i % 2 == 0 ? 60 : 35;
                    then(() -> CauseScenarios.look(p, yaw, pitch));
                    press(LEFT, 45);
                    rest(3);
                }
                then(() -> CauseScenarios.look(p, 0, 90));
                press(LEFT, 60);
            }
            case "build" -> {
                hand(2);
                for (int i = 0; i < 12; i++) {
                    float yaw = i * 30;
                    then(() -> CauseScenarios.look(p, yaw, 50));
                    press(RIGHT, 2);
                    rest(5);
                }
                hand(7);
                then(() -> CauseScenarios.look(p, 15, 60));
                press(RIGHT, 2);
            }
            case "tower" -> { // blocks under one's own feet, then a step into the air
                hand(2);
                then(() -> CauseScenarios.look(p, 45, 90));
                for (int i = 0; i < 7; i++) {
                    then(() -> key(Keyboard.KEY_SPACE, true, (char) 0));
                    rest(3);
                    then(() -> key(Keyboard.KEY_SPACE, false, (char) 0));
                    rest(2);
                    press(RIGHT, 2);
                    rest(8);
                }
                then(() -> CauseScenarios.look(p, 45, 0));
                then(() -> key(Keyboard.KEY_W, true, (char) 0));
                rest(20);
                then(() -> key(Keyboard.KEY_W, false, (char) 0));
                rest(30);
            }
            case "chest" -> {
                camp(mc, p);
                hand(3);
                then(() -> CauseScenarios.look(p, 0, 45));
                press(RIGHT, 2);
                rest(6);
                press(RIGHT, 2);
                rest(8);
                for (int slot : new int[]{27 + 27 + 2, 0, 27 + 27 + 8, 3}) {
                    then(() -> {
                        if (mc.currentScreen instanceof HandledScreen) InteractScenarios.click(mc, slot, 0);
                    });
                    rest(5);
                }
                then(() -> {
                    if (mc.currentScreen != null) key(Keyboard.KEY_E, true, 'e');
                });
                then(() -> key(Keyboard.KEY_E, false, (char) 0));
                rest(10);
                hand(1);
                press(LEFT, 60);
                rest(20);
            }
            case "sign" -> {
                camp(mc, p);
                hand(4);
                then(() -> CauseScenarios.look(p, 90, 45));
                press(RIGHT, 2);
                rest(5);
                then(() -> say("play: sign screen " + (mc.currentScreen instanceof SignEditScreen)));
                type("home");
                rest(2);
                push(0); // done
                rest(10);
            }
            case "sleep" -> {
                camp(mc, p);
                then(() -> {
                    mc.world.setTime(mc.world.getTime() / 24000 * 24000 + 13500);
                    int x = (int) Math.floor(p.x), y = (int) Math.floor(p.boundingBox.minY + 0.01), z = (int) Math.floor(p.z);
                    InteractScenarios.bed(mc, x + 1, y, z, 0);
                    CauseScenarios.look(p, -90, 50);
                });
                rest(5);
                press(RIGHT, 2);
                rest(4);
                then(() -> say("play: asleep " + p.isSleeping()));
                rest(130);
                then(() -> say("play: time after the night " + mc.world.getTime() % 24000));
            }
            case "nether" -> {
                camp(mc, p);
                portal(mc, p);
            }
            case "reload" -> {
                then(() -> InputScenarios.escape = true);
                tap(Keyboard.KEY_ESCAPE);
                then(() -> InputScenarios.escape = false);
                rest(10);
                then(() -> leaving = true);
                push(1);
                rest(5);
                skip = 200;
            }
            case "lava" -> {
                camp(mc, p);
                then(() -> mc.world.setBlock((int) Math.floor(p.x), (int) Math.floor(p.boundingBox.minY + 0.01), (int) Math.floor(p.z), Block.LAVA.id));
                rest(140);
            }
            default -> throw new IllegalStateException(phase);
        }
    }

    /** Level ground around the player. */
    private static void camp(Minecraft mc, ClientPlayerEntity p) {
        int x = (int) Math.floor(p.x), y = (int) Math.floor(p.boundingBox.minY + 0.01), z = (int) Math.floor(p.z);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            mc.world.setBlock(x + dx, y - 1, z + dz, Block.STONE.id);
            for (int up = 0; up < 3; up++) mc.world.setBlock(x + dx, y + up, z + dz, 0);
        }
        rest(15);
    }

    private static void portal(Minecraft mc, ClientPlayerEntity p) {
        int before = p.dimensionId;
        then(() -> {
            int x = (int) Math.floor(p.x), y = (int) Math.floor(p.boundingBox.minY + 0.01), z = (int) Math.floor(p.z);
            for (int up = 0; up < 3; up++) mc.world.setBlockWithoutNotifyingNeighbors(x, y + up, z, Block.NETHER_PORTAL.id);
        });
        rest(140);
        then(() -> say("play: dimension " + before + " -> " + mc.player.dimensionId));
        skip = 300;
    }

    /** Forward over natural ground, at the nearest enemy if there is one. */
    private static void go(Minecraft mc, ClientPlayerEntity p) {
        key(Keyboard.KEY_W, true, (char) 0);
        boolean swim = p.isInFluid(net.minecraft.block.material.Material.WATER) || p.isInFluid(net.minecraft.block.material.Material.LAVA);
        key(Keyboard.KEY_SPACE, swim || p.horizontalCollision, (char) 0);
        stuck = p.horizontalCollision ? stuck + 1 : Math.max(0, stuck - 2);
        if (stuck > 50) {
            p.yaw += 90 + DICE.nextInt(120);
            stuck = 0;
        }
        LivingEntity foe = null;
        for (Object o : mc.world.entities) {
            if (o instanceof MonsterEntity m && m.isAlive() && m.getDistance(p) < 12 && m.canSee(p) && (foe == null || m.getDistance(p) < foe.getDistance(p))) foe = m;
        }
        if (foe != null) {
            face(p, foe);
            mouse(LEFT, t % 8 < 2 && foe.getDistance(p) < 4);
        } else {
            mouse(LEFT, false);
            p.pitch = 10;
            p.yaw += (DICE.nextFloat() - 0.5F) * 6;
        }
        if (p.health < 10 && t % 40 == 0) { // the one in the last slot
            p.inventory.main[8] = new ItemStack(Item.COOKED_PORKCHOP, 1);
            hand(8);
            press(RIGHT, 2);
            hand(0);
        }
    }

    private static void face(ClientPlayerEntity p, Entity e) {
        double dx = e.x - p.x, dz = e.z - p.z, dy = e.boundingBox.minY + e.height / 2 - p.y;
        CauseScenarios.look(p, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
    }

    // ---- what it was like

    static void frame() {
        if (!ON) return;
        long now = System.nanoTime(), took = now - lastFrame;
        lastFrame = now;
        if (skip > 0) { // a world is being loaded
            if (t > 40) skip--;
            return;
        }
        HISTOGRAM[(int) Math.min(took / 100_000, HISTOGRAM.length - 1)]++;
        int least = 0;
        for (int i = 1; i < LONGEST.length; i++) if (LONGEST[i] < LONGEST[least]) least = i;
        if (took > LONGEST[least]) {
            LONGEST[least] = took;
            WHEN[least] = String.format("%.0fms@%d:%s", took / 1e6, t, phase);
        }
    }

    private static double part(double share) {
        long all = 0, seen = 0;
        for (int n : HISTOGRAM) all += n;
        for (int i = 0; i < HISTOGRAM.length; i++) if ((seen += HISTOGRAM[i]) >= all * share) return i / 10.0;
        return -1;
    }

    private static void memory() {
        long live = 0;
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() == java.lang.management.MemoryType.HEAP && pool.getCollectionUsage() != null) live += pool.getCollectionUsage().getUsed();
        }
        Runtime r = Runtime.getRuntime();
        say("play memory t=" + t + " after gc " + (live >> 20) + " MB, used " + (r.totalMemory() - r.freeMemory() >> 20) + " MB");
    }

    private static void report() {
        System.gc();
        memory();
        int over50 = 0, all = 0;
        for (int i = 0; i < HISTOGRAM.length; i++) {
            all += HISTOGRAM[i];
            if (i >= 500) over50 += HISTOGRAM[i];
        }
        say(String.format(java.util.Locale.ROOT, "play frames=%d median=%.1f p99=%.1f p99.9=%.1f p99.99=%.1f over50ms=%d deaths=%d", all, part(0.5), part(0.99), part(0.999), part(0.9999), over50, deaths));
        say("play longest " + String.join(" ", Arrays.stream(WHEN).filter(java.util.Objects::nonNull).toList()));
    }
}
