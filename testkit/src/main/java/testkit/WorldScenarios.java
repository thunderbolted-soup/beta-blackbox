package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.chunk.Chunk;
import net.modificationstation.stationapi.api.block.BlockState;
import net.modificationstation.stationapi.api.registry.BlockRegistry;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import static testkit.CauseScenarios.*;
import static testkit.Scenario.*;

/**
 * The world and its recording: world (every way to change blocks, then new land), wild (nothing but flying over new land),
 * silent (blocks changed behind the back of the game). At some ticks the real world is written down into truth/, block by
 * block through the methods of the game, for bbx same. Any other scenario does it too with -Dtestkit.truth=EVERY.
 */
public final class WorldScenarios {
    private WorldScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        switch (name) {
            case "world" -> world(mc, p, t);
            case "wild" -> {
                int last = Integer.getInteger("testkit.ticks", 1200);
                if (t == 20) p.setPosition(X, 120, Z + Integer.getInteger("testkit.side", 0));
                if (t > 20) p.velocityX = Double.parseDouble(System.getProperty("testkit.pace", "1")); // flies: a jump every tick would be an event with a stack every tick
                p.velocityZ = 0;
                p.velocityY = 0;
                if (t == last) save("key");
                if (t == last + 30 && Boolean.getBoolean("testkit.write")) mc.world.saveWithLoadingDisplay(true, null); // leaving the world does not write all of it
                if (t == last + 60) mc.scheduleStop();
            }
            case "silent" -> {
                Chunk home = mc.world.getChunk(X >> 4, Z >> 4), next = mc.world.getChunk((X >> 4) + 1, Z >> 4);
                if (t == 100) {
                    BlockState gold = Block.GOLD_BLOCK.getDefaultState();
                    ((FlattenedChunk) home).sections[Y >> 4].setBlockState(3, Y & 15, 4, gold);
                    ((FlattenedChunk) next).sections[Y >> 4].setMeta(1, Y & 15, 4, 7);
                    say("silent t=" + ((long) recorder("tick")) + " gold at (3," + Y + ",4), metadata 7 at (17," + Y + ",4)");
                }
                speed = 4;
                if (t == 1500) truth(mc, 8);
                if (t == 1510) save("key");
                if (t == 1580) mc.scheduleStop();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void world(Minecraft mc, ClientPlayerEntity p, int t) {
        if (t < 700 && t > 10) p.heal(20);
        int last = Integer.getInteger("testkit.ticks", 1150);
        if (t == 20 && Integer.getInteger("testkit.keep", 0) > 0) keepOnlySeconds(Integer.getInteger("testkit.keep"));
        switch (t) {
            case 8 -> { // so that water and explosions find something under the platform
                for (int x = X - 10; x <= X + 10; x++) for (int z = Z - 10; z <= Z + 10; z++) for (int y = Y - 4; y < Y; y++) mc.world.setBlock(x, y, z, Block.DIRT.id);
            }
            case 200 -> { // a new world has thousands of block ticks waiting
                mc.world.setBlock(X, Y + 1, Z + 2, Block.TNT.id);
                hold(p, new ItemStack(Item.FLINT_AND_STEEL));
                look(p, 0, 37);
            }
            case 205 -> click(mc, 0);
            case 210 -> p.setPosition(X + 0.5, Y + 1 + 1.63, Z - 6.5);
            case 300, 420 -> {
                platform(mc, 10);
                place(p, Y + 1);
            }
            case 305 -> {
                hold(p, new ItemStack(Item.WATER_BUCKET));
                look(p, 0, 50);
            }
            case 310 -> click(mc, 1);
            case 400 -> click(mc, 1);
            case 425 -> { // the sand is placed against a block in the air
                mc.world.setBlock(X, Y + 2, Z + 2, Block.STONE.id);
                hold(p, new ItemStack(Block.SAND, 8));
                look(p, 0, 5);
            }
            case 430 -> click(mc, 1);
            case 460 -> { // lever, wire, repeater, piston that pushes two blocks, torch that goes out
                platform(mc, 10);
                mc.world.setBlock(X, Y + 1, Z + 2, Block.LEVER.id, 5);
                for (int x = 1; x <= 4; x++) mc.world.setBlock(X + x, Y + 1, Z + 2, Block.REDSTONE_WIRE.id);
                mc.world.setBlock(X + 5, Y + 1, Z + 2, Block.REPEATER.id, 5);
                mc.world.setBlock(X + 6, Y + 1, Z + 2, Block.PISTON.id, 5);
                mc.world.setBlock(X + 7, Y + 1, Z + 2, Block.GLASS.id);
                mc.world.setBlock(X + 8, Y + 1, Z + 2, Block.WOOL.id, 14);
                mc.world.setBlock(X + 2, Y + 1, Z + 3, Block.STONE.id);
                mc.world.setBlock(X + 2, Y + 1, Z + 4, Block.LIT_REDSTONE_TORCH.id, 3);
                hold(p, null);
                look(p, 0, 37);
            }
            case 470, 500, 503, 506 -> click(mc, 1);
            case 602 -> {
                platform(mc, 10);
                hold(p, new ItemStack(Item.WATER_BUCKET));
                look(p, 0, 50);
            }
            case 604, 640 -> click(mc, 1); // out, and in again
            case 540 -> { // by hand: broken and placed
                hold(p, new ItemStack(Block.WOOL, 5, 11));
                look(p, 90, 60);
            }
            case 545 -> click(mc, 1);
            case 560 -> mc.world.setBlock(X - 5, Y + 1, Z - 5, Block.FLOWING_LAVA.id);
            default -> {
            }
        }
        if (t >= 700) {
            p.setPosition(X + (t - 700) * 0.8, 120, Z);
            p.velocityY = 0;
        }
        if (List.of(30, 100, 199, 204, 283, 284, 285, 286, 290, 311, 316, 325, 370, 410, 432, 434, 436, 440, 445, 465, 471, 472, 473, 474, 476, 480, 501, 502, 505, 510, 546, 600, 606, 610, 615, 622, 642, 650, 660, 690).contains(t)) truth(mc, 3);
        if (t == 299 || t == 699 || t == last - 10 || t > 700 && t % 60 == 0) truth(mc, t == 699 || t == last - 10 ? 18 : 9);
        if (t == last) save("key");
        if (t == last + 50) mc.scheduleStop();
    }

    private static int wanted;

    /** At the end of this tick, not now: frames between two ticks load chunks and decorate them. */
    static void truth(Minecraft mc, int chunks) {
        wanted = chunks;
    }

    private static boolean people;

    /** The same for entities alone: it is much less. */
    static void people() {
        people = true;
    }

    public static void ticked(Minecraft mc) {
        LightTruth.ticked(mc);
        if ((people || wanted > 0) && mc.world != null && mc.player != null) {
            try {
                Files.createDirectories(Path.of("truth"));
                EntityTruth.write(mc, (long) recorder("tick"));
                InsideTruth.write(mc, (long) recorder("tick"));
                LightTruth.sky(mc, (long) recorder("tick"));
            } catch (IOException e) {
                say("FAILED truth: " + e);
            }
        }
        people = false;
        if (wanted > 0 && mc.world != null && mc.player != null) write(mc, wanted);
        wanted = 0;
    }

    private static void write(Minecraft mc, int chunks) {
        long tick = (long) recorder("tick"), start = System.nanoTime();
        int centerX = (int) Math.floor(mc.player.x) >> 4, centerZ = (int) Math.floor(mc.player.z) >> 4, height = mc.world.getHeight(), count = 0;
        Map<BlockState, Integer> states = new IdentityHashMap<>();
        ByteArrayOutputStream names = new ByteArrayOutputStream(), all = new ByteArrayOutputStream(1 << 20);
        DataOutputStream table = new DataOutputStream(names);
        try {
            Path dir = Path.of("truth");
            Files.createDirectories(dir);
            byte[] cells = new byte[height * 256 * 3];
            DataOutputStream body = new DataOutputStream(all);
            for (int cx = centerX - chunks; cx <= centerX + chunks; cx++) for (int cz = centerZ - chunks; cz <= centerZ + chunks; cz++) {
                if (!mc.world.getChunkSource().isChunkLoaded(cx, cz)) continue;
                Chunk chunk = mc.world.getChunk(cx, cz);
                count++;
                for (int i = 0; i < height * 256; i++) {
                    BlockState state = ((FlattenedChunk) chunk).getBlockState(i & 15, i >> 8, i >> 4 & 15);
                    Integer known = states.get(state);
                    if (known == null) {
                        states.put(state, known = states.size());
                        table.writeUTF(name(state));
                    }
                    cells[i * 3] = (byte) (known >> 8);
                    cells[i * 3 + 1] = (byte) (int) known;
                    cells[i * 3 + 2] = (byte) chunk.getBlockMeta(i & 15, i >> 8, i >> 4 & 15);
                }
                body.writeInt(cx);
                body.writeInt(cz);
                body.write(cells);
            }
            Path file = dir.resolve(String.format("t%07d.truth", tick)).toAbsolutePath();
            int found = count;
            new Thread(() -> {
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file)) {{
                    def.setLevel(1);
                }}, 1 << 16))) {
                    out.writeLong(tick);
                    out.writeInt(states.size());
                    out.write(names.toByteArray());
                    out.writeInt(found);
                    out.writeInt(height);
                    all.writeTo(out);
                } catch (IOException e) {
                    say("FAILED truth: " + e);
                }
            }).start();
        } catch (IOException e) {
            say("FAILED truth: " + e);
        }
        say("truth t=" + tick + " dimension=" + mc.world.dimension.id + " chunks=" + count + " in " + (System.nanoTime() - start) / 1_000_000 + " ms");
    }

    private static String name(BlockState state) {
        Block block = state.getBlock();
        if (block.id == 0) return "";
        String text = state.toString();
        return BlockRegistry.INSTANCE.getId(block) + (state.getEntries().isEmpty() ? "" : text.substring(text.lastIndexOf('[')).replace(' ', '_')) + " " + block.id;
    }
}
