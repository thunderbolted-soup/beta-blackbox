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
 * thread), sections (blocks placed into the empty space that the light thread is lighting).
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
