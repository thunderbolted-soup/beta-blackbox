package testkit;

import net.minecraft.block.Block;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.World;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static testkit.Scenario.*;

/**
 * The thread guard: foreign (everything a thread must not do, one spot per ten ticks), own (the same from the game
 * thread), sections (blocks placed into the empty space that the light thread is lighting),
 * sectionprice (what getOrCreateSection costs, for a section that is there and for one it has to make), sectionshot
 * (the same race as sections stopped at the first stone that is gone, with a picture of the place).
 */
final class ThreadScenarios {
    private ThreadScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        switch (name) {
            case "foreign", "own" -> {
                List<Map.Entry<String, Runnable>> all = List.copyOf(deeds(mc).entrySet());
                int n = (t - 60) / 10;
                if (t >= 60 && (t - 60) % 10 == 0 && n < all.size()) {
                    say("deed t=" + recorder("tick") + " " + all.get(n).getKey());
                    if (name.equals("own")) all.get(n).getValue().run();
                    else elsewhere("Testkit Foreign " + n, all.get(n).getValue());
                }
                if (t == 420) mc.scheduleStop();
            }
            case "sections" -> sections(mc, t);
            case "sectionshot" -> sectionShot(mc, t);
            case "sectionprice" -> {
                if (t == 200) sectionPrice(mc);
                if (t == 201) mc.scheduleStop();
            }
            case "price" -> {
                if (t == 200) for (int round = 0; round < 5; round++) price(mc, round == 4);
                if (t == 201) mc.scheduleStop();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static final int ROOF = 111, REACH = 5, SIDE = 2 * REACH + 1;
    private static long placed, lost, rounds;
    private static boolean raced;

    /**
     * A lamp at the top of one section lights the empty section above, which the light thread then makes; meanwhile
     * the game thread puts a stone there. Every round starts with that section missing, as in a new chunk.
     */
    private static void sections(Minecraft mc, int t) {
        World world = mc.world;
        if (t == 30) for (int i = 0; i < SIDE * SIDE; i++) world.setBlock(x(i), ROOF, z(i), Block.GLOWSTONE.id);
        if (t > 60 && lightLeft(world) == 0) {
            for (int i = 0; raced && i < SIDE * SIDE; i++) if (world.getBlockId(x(i) + 3, ROOF + 4, z(i)) != Block.STONE.id) lost++;
            for (int i = 0; i < SIDE * SIDE; i++) emptySection(world.getChunk(x(i) >> 4, z(i) >> 4));
            for (int i = 0; i < SIDE * SIDE; i++) world.queueLightUpdate(LightType.BLOCK, x(i), ROOF + 1, z(i), x(i), ROOF + 1, z(i));
            world.doLightingUpdates(); // hands them to the light thread
            pause(rounds++ % 20 * 50_000);
            for (int i = 0; i < SIDE * SIDE; i++) {
                world.setBlock(x(i) + 3, ROOF + 4, z(i), Block.STONE.id);
                placed++;
            }
            raced = true;
        }
        if (t == Integer.getInteger("testkit.ticks", 600)) {
            say("rounds " + rounds + ", stones placed " + placed + ", gone " + lost);
            mc.scheduleStop();
        }
    }

    private static int x(int i) {
        return (i % SIDE - REACH) * 16 + 8;
    }

    private static int z(int i) {
        return (i / SIDE - REACH) * 16 + 8;
    }

    private static double sink;

    /** Nanoseconds of the busiest guarded calls on the game thread; compare with a jar without the *Guard mixins. */
    private static void price(Minecraft mc, boolean tell) {
        World world = mc.world;
        Block block = Block.STONE;
        Map<String, java.util.function.IntConsumer> calls = new LinkedHashMap<>();
        calls.put("box_pool", i -> sink += Box.createCached(i, 0, 0, 1, 1, 1).minX);
        calls.put("vec_pool", i -> sink += Vec3d.createCached(i, 0, 0).x);
        calls.put("chunk_map", i -> sink += world.getBlockId(X + (i & 63), Y, Z));
        calls.put("bounds", i -> block.setBoundingBox(0, 0, 0, 1, 1, 1));
        calls.put("random", i -> sink += world.random.nextInt());
        calls.forEach((name, call) -> {
            long spent = 0;
            for (int lot = 0; lot < 5000; lot++) {
                Box.resetCacheCount();
                Vec3d.resetCacheCount();
                long start = System.nanoTime();
                for (int i = 0; i < 1000; i++) call.accept(i);
                spent += System.nanoTime() - start;
            }
            if (tell) say("price " + name + " " + String.format(java.util.Locale.ROOT, "%.2f", spent / 5e6) + " ns");
        });
    }

    private static int shotSpot = -1, shotAt;
    private static long holes;

    /**
     * The race of sections, stopped at the first stone that is gone. Eight stones are then put around its place, into
     * the section that stayed, so that the hole can be seen, and a picture is taken. -Dtestkit.spot=I
     * -Dtestkit.rounds=N takes it of section I after N rounds instead: the same place with the fix.
     */
    private static void sectionShot(Minecraft mc, int t) {
        World world = mc.world;
        if (t == 30) for (int i = 0; i < SIDE * SIDE; i++) world.setBlock(x(i), ROOF, z(i), Block.GLOWSTONE.id);
        if (t > 60 && shotSpot < 0 && lightLeft(world) == 0) {
            Integer asked = Integer.getInteger("testkit.spot");
            for (int i = 0; raced && i < SIDE * SIDE; i++) if (world.getBlockId(x(i) + 3, ROOF + 4, z(i)) != Block.STONE.id) {
                holes++;
                if (asked == null && shotSpot < 0) shotSpot = i;
            }
            if (asked != null && rounds >= Integer.getInteger("testkit.rounds", 1)) shotSpot = asked;
            if (shotSpot >= 0) {
                shotAt = t;
                for (int k = 0; k < 9; k++) if (k != 4) world.setBlock(x(shotSpot) + 2 + k % 3, ROOF + 4, z(shotSpot) - 1 + k / 3, Block.STONE.id);
                say("sectionshot spot " + shotSpot + " after " + rounds + " rounds, stones gone so far " + holes);
                return;
            }
            for (int i = 0; i < SIDE * SIDE; i++) emptySection(world.getChunk(x(i) >> 4, z(i) >> 4));
            for (int i = 0; i < SIDE * SIDE; i++) world.queueLightUpdate(LightType.BLOCK, x(i), ROOF + 1, z(i), x(i), ROOF + 1, z(i));
            world.doLightingUpdates();
            pause(rounds++ % 20 * 50_000);
            for (int i = 0; i < SIDE * SIDE; i++) world.setBlock(x(i) + 3, ROOF + 4, z(i), Block.STONE.id);
            raced = true;
        }
        if (shotSpot >= 0) {
            var p = mc.player;
            mc.options.hideHud = true;
            p.velocityX = p.velocityY = p.velocityZ = 0;
            p.setPositionAndAnglesKeepPrevAngles(x(shotSpot) + 3.5, ROOF + 9, z(shotSpot) - 1.5, 0, 68);
            if (t == shotAt + 60) say(net.minecraft.client.Screenshot.take(Minecraft.getRunDirectory(), mc.displayWidth, mc.displayHeight));
            if (t == shotAt + 70) mc.scheduleStop();
        } else if (t == Integer.getInteger("testkit.ticks", 4000)) {
            say("sectionshot nothing gone in " + rounds + " rounds");
            mc.scheduleStop();
        }
    }

    /** Twenty measured rounds after five that only warm up; the middle one and both ends are told. */
    private static void sectionPrice(Minecraft mc) {
        var chunk = (net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk) mc.world.getChunk(0, 0);
        int index = (ROOF + 1) >> 4;
        double[] there = new double[20], made = new double[20];
        for (int round = -5; round < 20; round++) {
            chunk.getOrCreateSection(ROOF + 1, true);
            long start = System.nanoTime();
            for (int i = 0; i < 20_000_000; i++) sink += chunk.getOrCreateSection(ROOF + 1 + (i & 7), true).getYOffset();
            double one = (System.nanoTime() - start) / 2e7;
            start = System.nanoTime();
            for (int i = 0; i < 20_000; i++) {
                chunk.sections[index] = null;
                sink += chunk.getOrCreateSection(ROOF + 1, true).getYOffset();
            }
            if (round < 0) continue;
            there[round] = one;
            made[round] = (System.nanoTime() - start) / 2e4;
        }
        for (var told : Map.of("there", there, "made", made).entrySet()) {
            double[] v = told.getValue();
            java.util.Arrays.sort(v);
            say("sectionprice " + told.getKey() + String.format(java.util.Locale.ROOT, " %.2f [%.2f..%.2f] ns", (v[9] + v[10]) / 2, v[0], v[19]));
        }
    }

    private static void pause(long nanos) {
        for (long until = System.nanoTime() + nanos; System.nanoTime() < until; ) Thread.onSpinWait();
    }

    /** What waits for the light thread of Shineko, or 0 without it. */
    private static int lightLeft(World world) {
        try {
            world.doLightingUpdates();
            return ((java.util.Collection<?>) world.getClass().getMethod("shineko$getLiqhtUpdateQueue").invoke(world)).size();
        } catch (ReflectiveOperationException e) {
            return 0;
        }
    }

    private static void emptySection(net.minecraft.world.chunk.Chunk chunk) {
        try {
            Object[] sections = (Object[]) chunk.getClass().getField("sections").get(chunk);
            sections[(ROOF + 1) >> 4] = null;
        } catch (ReflectiveOperationException e) {
            say("FAILED sections: " + e);
        }
    }

    /** The game thread waits, so nothing really races. */
    static void elsewhere(String name, Runnable deed) {
        Thread thread = new Thread(deed, name);
        thread.setUncaughtExceptionHandler((x, e) -> say("FAILED on " + name + ": " + e));
        thread.start();
        try {
            thread.join();
        } catch (InterruptedException e) {
            say("FAILED " + e);
        }
    }

    private static Map<String, Runnable> deeds(Minecraft mc) {
        World world = mc.world;
        Map<String, Runnable> all = new LinkedHashMap<>();
        all.put("block", () -> world.setBlock(X + 3, Y + 1, Z + 3, Block.STONE.id));
        all.put("block with meta", () -> world.setBlock(X + 3, Y + 2, Z + 3, Block.WOOL.id, 5));
        all.put("meta", () -> world.setBlockMeta(X + 3, Y + 2, Z + 3, 6));
        all.put("section", () -> world.setBlock(X + 3, Y + 20, Z + 3, Block.STONE.id));
        all.put("block_entity", () -> world.setBlock(X + 4, Y + 1, Z + 4, Block.CHEST.id));
        all.put("light", () -> world.setLight(LightType.BLOCK, X + 3, Y + 4, Z, 0));
        all.put("light_queue", () -> world.queueLightUpdate(LightType.BLOCK, X, Y, Z, X, Y, Z));
        all.put("tick_queue", () -> world.scheduleBlockUpdate(X, Y, Z, Block.STONE.id, 5));
        all.put("entity", () -> {
            PigEntity pig = new PigEntity(world);
            pig.setPositionAndAnglesKeepPrevAngles(X + 5.5, Y + 1.01, Z + 5.5, 0, 0);
            world.spawnEntity(pig);
        });
        all.put("chunk_map", () -> world.getBlockId(X, Y, Z));
        all.put("chunk_load", () -> world.getChunkSource().loadChunk(X >> 4, Z >> 4));
        all.put("renderers", () -> BlockEntityRenderDispatcher.INSTANCE.hasRenderer(new ChestBlockEntity()));
        all.put("box_pool", () -> Box.createCached(0, 0, 0, 1, 1, 1));
        all.put("box_pool a million times", () -> {
            Box one = Box.create(0, 0, 0, 1, 1, 1);
            for (int i = 0; i < 1_000_000; i++) {
                Box.resetCacheCount();
                one.offset(1, 0, 0);
            }
        });
        all.put("vec_pool", () -> Vec3d.createCached(0, 0, 0));
        all.put("collisions", () -> world.getEntityCollisions(mc.player, Box.create(X, Y, Z, X + 1, Y + 1, Z + 1)));
        all.put("bounds", () -> Block.STONE.setBoundingBox(0, 0, 0, 1, 1, 1));
        all.put("random", () -> world.random.nextInt(10));
        all.put("nothing: own box, own vector, a read of the clock", () -> {
            Box.create(0, 0, 0, 1, 1, 1);
            Vec3d.create(0, 0, 0);
            world.getTime();
        });
        return all;
    }
}
