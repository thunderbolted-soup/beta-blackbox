package blackbox.mod.viewer;

import blackbox.core.BlockContent;
import blackbox.mod.viewer.mixin.PistonViewAccess;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.block.entity.PistonBlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.Chunk;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Signs, chests, moving pistons and the like as the recording has them, on the chunks of a {@link ReplayWorld}. They never tick. */
final class Contents {
    private final ReplayWorld world;
    /** Kinds that are not in this game. */
    private final Set<String> missing;
    /** By chunk, then by place. */
    private final Long2ObjectOpenHashMap<Map<Long, BlockContent>> all = new Long2ObjectOpenHashMap<>();

    Contents(ReplayWorld world, Set<String> missing) {
        this.world = world;
        this.missing = missing;
    }

    /** @param later the blocks of the chunk are still to change, and it will be told so by {@link #changed} */
    void told(int x, int y, int z, BlockContent now, boolean later) {
        long key = Scene.key(x >> 4, z >> 4), place = Light.at(x, y, z);
        Map<Long, BlockContent> there = all.get(key);
        if (now != null) {
            if (there == null) all.put(key, there = new HashMap<>());
            there.put(place, now);
        } else if (there != null) {
            there.remove(place);
            if (there.isEmpty()) all.remove(key);
        }
        Chunk chunk = world.chunks().at(x >> 4, z >> 4);
        if (chunk == null) return; // it gets them when it is built
        if (now != null) {
            if (!later) put(chunk, now, true);
        } else if (chunk.blockEntities.remove(new BlockPos(x & 15, y, z & 15)) instanceof BlockEntity gone) gone.markRemoved();
    }

    void built(Chunk chunk) {
        put(chunk, false);
    }

    void changed(Chunk chunk) {
        put(chunk, true);
    }

    private void put(Chunk chunk, boolean shown) {
        Map<Long, BlockContent> there = all.get(Scene.key(chunk.x, chunk.z));
        if (there != null) for (BlockContent c : there.values()) put(chunk, c, shown);
    }

    /** @param shown the chunk may have been drawn already, with the one that was there before */
    @SuppressWarnings("unchecked")
    private void put(Chunk chunk, BlockContent c, boolean shown) {
        try {
            if (!Block.BLOCKS_WITH_ENTITY[chunk.getBlockId(c.x & 15, c.y, c.z & 15)]) return; // the block of a mod that is not here
            NbtCompound nbt = NbtReader.read(c.nbt);
            nbt.putString("id", c.type);
            nbt.putInt("x", c.x);
            nbt.putInt("y", c.y);
            nbt.putInt("z", c.z);
            BlockPos pos = new BlockPos(c.x & 15, c.y, c.z & 15);
            BlockEntity made = BlockEntity.createFromNbt(nbt), was = (BlockEntity) chunk.blockEntities.get(pos);
            if (made == null) {
                missing.add(c.type);
                return;
            }
            if (was != null && was.getClass() == made.getClass()) { // it is in the lists of the renderer, and stays there
                was.readNbt(nbt);
                made = was;
            } else {
                made.world = world;
                chunk.blockEntities.put(pos, made);
                if (shown) world.setBlocksDirty(c.x, c.y, c.z, c.x, c.y, c.z);
            }
            if (made instanceof PistonBlockEntity) {
                PistonViewAccess p = (PistonViewAccess) made;
                p.blackbox$before(clock(c, "progress*2") / 2F);
                p.blackbox$now(clock(c, "lastProgress*2") / 2F);
                p.blackbox$source(nbt.getBoolean("source"));
            }
        } catch (RuntimeException | LinkageError e) { // of a mod, or of a newer one than ours
            if (missing.add(c.type)) Viewer.LOG.warn("What is in {} at {},{},{} cannot be shown", c.type, c.x, c.y, c.z, e);
        }
    }

    /** What counts by itself has no row for every tick. */
    void clocks(blackbox.core.Replay replay, long tick) {
        for (Map<Long, BlockContent> there : all.values()) for (BlockContent c : there.values()) {
            boolean spawner = c.type.equals("MobSpawner");
            if (!spawner && !c.type.equals("Furnace")) continue;
            Chunk chunk = world.chunks().at(c.x >> 4, c.z >> 4);
            Object e = chunk == null ? null : chunk.blockEntities.get(new BlockPos(c.x & 15, c.y, c.z & 15));
            if (e instanceof MobSpawnerBlockEntity) { // how it was turned is not recorded, only that it turns while somebody is near
                MobSpawnerBlockEntity s = (MobSpawnerBlockEntity) e;
                s.rotation = tick * 4 % 360;
                s.lastRotation = s.isPlayerInRange() ? s.rotation - 4 : s.rotation;
            } else if (e instanceof FurnaceBlockEntity) {
                BlockContent now = replay.content(c.x, c.y, c.z);
                if (now == null) continue;
                FurnaceBlockEntity f = (FurnaceBlockEntity) e;
                f.burnTime = clock(now, "BurnTime");
                f.cookTime = clock(now, "CookTime");
                f.fuelTime = clock(now, "fuelTime");
            }
        }
    }

    /** From "BurnTime=1599-1 CookTime=3+1". */
    static int clock(BlockContent c, String name) {
        for (String word : c.clocks.split(" ")) {
            if (!word.startsWith(name + "=")) continue;
            int from = name.length() + 1, to = from + 1;
            while (to < word.length() && Character.isDigit(word.charAt(to))) to++;
            return Stacks.number(word.substring(from, to), 0);
        }
        return 0;
    }
}
