package blackbox.mod;

import blackbox.core.Recorder;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.block.entity.JukeboxBlockEntity;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.block.entity.NoteBlockBlockEntity;
import net.minecraft.block.entity.PistonBlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.client.gui.screen.ingame.SignEditScreen;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * What is in chests, furnaces, signs and the like, in the chunks that are followed. All of it once, then whenever the
 * game says that it has changed; what counts by itself is looked at in every tick; and one after another they are looked
 * at again, for what changes and says nothing.
 */
public final class Tiles {
    /** Added to every block entity. */
    public interface Owner {
        Kept blackbox$kept();
    }

    /** What was last told about it. */
    public static final class Kept {
        /** Which following of its chunk it was told for, and that it is in a list. */
        private long since = -1;
        private boolean waits, listed, counts;
        private long key;
        private String nbt;
        private long[] values = NONE, seen = NONE;
        private byte[] steps = {};
        private long told, seenAt;
        private Boolean vanilla;
        private Chunk chunk;
        /** How many times in a row it has been slow to read, and until when it is left alone because of that. */
        private int slow;
        private long rests;
    }

    /** What takes longer to read than this is read once a second, however often it says that it has changed. */
    private static final long SLOW = 500_000;
    private static final int REST = 20;

    private static final long[] NONE = {};
    /** Making the words for a full chest takes tens of microseconds. */
    private static final int MOST = 40;

    private static final ArrayDeque<BlockEntity> CHANGED = new ArrayDeque<>();
    private static final List<BlockEntity> COUNTING = new ArrayList<>(), ALL = new ArrayList<>();
    private static int next;
    private static int[] furnace, spawner, piston;
    private static final int[] NO_CLOCKS = {};

    private Tiles() {
    }

    private static Kept kept(BlockEntity e) {
        return ((Owner) e).blackbox$kept();
    }

    /** It was placed, taken away, or says that it is different now. */
    public static void touched(BlockEntity e) {
        if (!Chunks.on() || Thread.currentThread() != Blackbox.gameThread()) return;
        Kept k = kept(e);
        if (k.waits) return;
        k.waits = true;
        CHANGED.add(e);
    }

    /** The recording follows this chunk from now on. */
    static void followed(Chunk chunk) {
        if (!chunk.blockEntities.isEmpty()) for (Object e : chunk.blockEntities.values()) touched((BlockEntity) e);
    }

    static void stop() {
        for (BlockEntity e : CHANGED) kept(e).waits = false;
        for (BlockEntity e : ALL) kept(e).listed = kept(e).counts = false;
        CHANGED.clear();
        COUNTING.clear();
        ALL.clear();
    }

    static void endTick(World world) {
        Recorder r = Blackbox.recorder();
        int words = 0;
        for (int i = COUNTING.size() - 1; i >= 0; i--) if (!look(r, world, COUNTING.get(i))) drop(COUNTING, i).counts = false;
        for (int n = CHANGED.size(); n > 0 && words < MOST; n--) {
            BlockEntity e = CHANGED.poll();
            Kept k = kept(e);
            k.waits = false;
            String before = k.nbt;
            if (look(r, world, e)) {
                if (k.nbt != before) words++;
                if (!k.listed) ALL.add(e);
                k.listed = true;
                if (!k.counts && clocks(e).length > 0) COUNTING.add(e);
                k.counts |= clocks(e).length > 0;
            }
        }
        if (ALL.isEmpty()) return;
        if (++next >= ALL.size()) next = 0;
        if (!look(r, world, ALL.get(next))) drop(ALL, next).listed = false;
    }

    private static Kept drop(List<BlockEntity> from, int i) {
        BlockEntity gone = from.get(i), last = from.remove(from.size() - 1);
        if (last != gone) from.set(i, last);
        return kept(gone);
    }

    /** Tells what is new about it. False when it is not there any more, or not followed. */
    private static boolean look(Recorder r, World world, BlockEntity e) {
        if (e.world != world) return false;
        Kept k = kept(e);
        if (k.chunk == null || k.chunk.x != e.x >> 4 || k.chunk.z != e.z >> 4 || Chunks.since(k.chunk) < 0) {
            k.chunk = null;
            if (!world.getChunkSource().isChunkLoaded(e.x >> 4, e.z >> 4)) return false;
            k.chunk = world.getChunk(e.x >> 4, e.z >> 4);
        }
        Chunk chunk = k.chunk;
        long since = Chunks.since(chunk);
        if (since < 0) return false;
        Object there = chunk.blockEntities.get(new BlockPos(e.x & 15, e.y, e.z & 15));
        if (there != e || e.isRemoved()) {
            if (there == null && k.since == since) r.tile(e.x, e.y, e.z, 0, null, null, null, null, null);
            k.since = -1;
            return false;
        }
        if (e instanceof SignBlockEntity && Blackbox.game().currentScreen instanceof SignEditScreen) return true; // still being written
        long tick = r.tick();
        if (tick < k.rests && k.since == since) {
            if (!k.waits) CHANGED.add(e);
            k.waits = true;
            return true;
        }
        long start = System.nanoTime();
        int[] clocks = clocks(e);
        long[] now = clocks.length == 0 ? NONE : values(e);
        long key = key(e);
        boolean same = k.since == since && key == k.key;
        String nbt = null;
        if (!same || key == 0) { // 0: nobody knows what it is made of but itself
            nbt = words(e, clocks);
            if (k.since == since && nbt.equals(k.nbt)) nbt = null;
        }
        boolean counted = true;
        for (int i = 0; i < now.length && counted; i++) counted = i < k.values.length && now[i] == k.values[i] + k.steps[i] * (tick - k.told);
        if (nbt != null || !counted) {
            byte[] steps = new byte[now.length];
            for (int i = 0; i < now.length; i++) {
                long step = k.seenAt == tick - 1 && i < k.seen.length ? now[i] - k.seen[i] : 0;
                steps[i] = (byte) (Math.abs(step) == 1 ? step : 0);
            }
            String holds = nbt != null && e instanceof Inventory ? holds(e) : "";
            r.tile(e.x, e.y, e.z, nbt == null ? 0 : r.name(type(e)), holds, nbt, clocks, now, steps);
            k.values = now;
            k.steps = steps;
            k.told = tick;
            k.since = since;
            if (nbt != null) k.nbt = nbt;
        }
        k.key = key;
        k.seen = now;
        k.seenAt = tick;
        k.slow = System.nanoTime() - start < SLOW ? 0 : k.slow + 1;
        if (k.slow > 1) k.rests = tick + REST; // once can be the fault of anybody: a pause, or code not compiled yet
        return true;
    }

    // ---- what they are made of

    private static int[] clocks(BlockEntity e) {
        Recorder r = Blackbox.recorder();
        if (e instanceof FurnaceBlockEntity) return furnace != null ? furnace : (furnace = new int[]{r.name("BurnTime"), r.name("CookTime"), r.name("fuelTime")});
        if (e instanceof MobSpawnerBlockEntity) return spawner != null ? spawner : (spawner = new int[]{r.name("Delay")});
        if (e instanceof PistonBlockEntity) return piston != null ? piston : (piston = new int[]{r.name("progress*2"), r.name("lastProgress*2")}); // half a block a tick
        return NO_CLOCKS;
    }

    private static long[] values(BlockEntity e) {
        if (e instanceof FurnaceBlockEntity) return new long[]{((FurnaceBlockEntity) e).burnTime, ((FurnaceBlockEntity) e).cookTime, ((FurnaceBlockEntity) e).fuelTime};
        if (e instanceof MobSpawnerBlockEntity) return new long[]{((MobSpawnerBlockEntity) e).spawnDelay};
        PistonBlockEntity p = (PistonBlockEntity) e;
        return new long[]{(long) (p.getProgress(0) * 2), (long) (p.getProgress(1) * 2)};
    }

    /** Different when what is in it is, and never 0; 0 when only the words can tell. Cheap: asked in every tick. */
    private static long key(BlockEntity e) {
        long key = 1;
        Kept k = kept(e);
        if (k.vanilla == null) k.vanilla = e.getClass().getName().startsWith("net.minecraft.");
        if (!k.vanilla) return 0; // a mod may keep more in it
        if (e instanceof Inventory) {
            Inventory of = (Inventory) e;
            for (int i = of.size() - 1; i >= 0; i--) {
                ItemStack stack = of.getStack(i);
                if (stack != null && !stack.getStationNbt().values().isEmpty()) return 0; // the item has data of its own
                key = Looks.mix(key, stack);
            }
        } else if (e instanceof SignBlockEntity) return 0; // MojangFix keeps the words in fields of its own
        else if (e instanceof NoteBlockBlockEntity) key = ((NoteBlockBlockEntity) e).note + 1;
        else if (e instanceof JukeboxBlockEntity) key = ((JukeboxBlockEntity) e).recordId + 1L;
        else if (e instanceof MobSpawnerBlockEntity) key = String.valueOf(((MobSpawnerBlockEntity) e).getSpawnedEntityId()).hashCode();
        else if (!(e instanceof PistonBlockEntity)) return 0; // what a piston moves never changes
        return key == 0 ? 1 : key;
    }

    private static String type(BlockEntity e) {
        String type = nbt(e).getString("id");
        return type == null || type.isEmpty() ? e.getClass().getSimpleName() : type;
    }

    private static NbtCompound nbt(BlockEntity e) {
        NbtCompound nbt = new NbtCompound();
        try {
            e.writeNbt(nbt); // what the game does itself with every one of them whenever it saves
            if (e instanceof PistonBlockEntity) nbt.putBoolean("source", ((PistonBlockEntity) e).isSource()); // the game forgets it, but draws by it
        } catch (Throwable broken) { // of another mod: the rest is recorded all the same
            nbt.putString("unreadable", broken.toString());
            broken(e, broken);
        }
        return nbt;
    }

    private static String holds(BlockEntity e) {
        try {
            return Looks.slots((Inventory) e);
        } catch (Throwable broken) {
            broken(e, broken);
            return "";
        }
    }

    private static final java.util.Set<Class<?>> BROKEN = new java.util.HashSet<>();

    /** Said once for each kind. */
    private static void broken(BlockEntity e, Throwable why) {
        if (BROKEN.add(e.getClass())) Blackbox.missing("content of " + e.getClass().getName(), why);
    }

    private static String words(BlockEntity e, int[] clocks) {
        return NbtWords.of(nbt(e), e instanceof FurnaceBlockEntity ? List.of("x", "y", "z", "id", "BurnTime", "CookTime") : e instanceof MobSpawnerBlockEntity
                ? List.of("x", "y", "z", "id", "Delay") : e instanceof PistonBlockEntity ? List.of("x", "y", "z", "id", "progress") : List.of("x", "y", "z", "id"));
    }
}
