package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.ChunkCopy;
import blackbox.core.Level;
import blackbox.core.LightCopy;
import blackbox.core.Recorder;
import blackbox.mod.mixin.PalettedContainerAccess;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.modificationstation.stationapi.api.block.BlockState;
import net.modificationstation.stationapi.api.registry.BlockRegistry;
import net.modificationstation.stationapi.impl.world.chunk.ChunkSection;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;
import net.modificationstation.stationapi.impl.world.chunk.PalettedContainer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The world for the recording, docs/adr/0016. A chunk near the player is copied once, then every block that changes is
 * told by itself; one chunk a tick is copied again, for the writer to see whether anything has changed that nobody told.
 */
public final class Chunks {
    /** In chunks from the player. The game draws sixteen, and in single player never lets go of a chunk itself. */
    private static final int NEAR = 17, FAR = 20;
    private static final int COPIES = 8;
    /** One change of a block out of so many is timed. */
    private static final int SAMPLE = 16;

    private static final Set<Chunk> LOADED = new LinkedHashSet<>();
    /** Near enough, but not copied yet. */
    private static final List<FlattenedChunk> WAITING = new ArrayList<>();
    private static final List<FlattenedChunk> FOLLOWED = new ArrayList<>();
    /** Followed, but decorated since. */
    private static final Set<FlattenedChunk> DECORATED = new LinkedHashSet<>();
    private static final Reference2IntOpenHashMap<BlockState> STATES = new Reference2IntOpenHashMap<>();

    public static int decorating;
    private static boolean on, moved;
    private static int centerX, centerZ, next;
    private static long follows;

    // what it costs, for the log at the end
    private static long copies, copyNanos, worstCopy, changes, decorated;

    static {
        STATES.defaultReturnValue(-1);
    }

    private Chunks() {
    }

    // ---- what the game does with chunks

    private static boolean mine() {
        Thread game = Blackbox.gameThread(); // null until the first tick: the world is being opened by the game itself
        return game == null || Thread.currentThread() == game;
    }

    public static void loaded(Chunk chunk) {
        if (!mine() || chunk.world.isRemote || !(chunk instanceof FlattenedChunk flat)) return;
        LOADED.add(chunk);
        if (on && near(chunk, NEAR)) WAITING.add(flat);
    }

    public static void unloaded(Chunk chunk) {
        if (!mine() || !(chunk instanceof FlattenedChunk flat)) return;
        LOADED.remove(chunk);
        WAITING.remove(chunk);
        if (followed(flat)) forget(flat);
        Mechanics.unloaded(chunk);
    }

    public static void changed(FlattenedChunk chunk, int x, int y, int z) {
        if (!followed(chunk) || !Blackbox.live()) return;
        try {
            tell(chunk, x, y, z);
        } catch (Throwable t) { // nobody above us catches it but the game
            lost = true;
            Faults.failed(t, Category.WORLD, null);
        }
    }

    /** A change could not be told: what is known of the world is not true any more. */
    private static boolean lost;

    private static void tell(FlattenedChunk chunk, int x, int y, int z) {
        Renders.touched(chunk.x << 4 | x, y, chunk.z << 4 | z);
        if (decorating > 0) {
            DECORATED.add(chunk);
            return;
        }
        boolean timed = (++changes & SAMPLE - 1) == 0; // looking at the clock takes longer than the rest
        long start = timed ? System.nanoTime() : 0;
        Recorder r = Blackbox.recorder();
        if (!r.block(chunk.x << 4 | x, y, chunk.z << 4 | z, state(chunk.getBlockState(x, y, z)), chunk.getBlockMeta(x, y, z), how(r, BlockChanges.how()), BlockChanges.rootAt(chunk.x << 4 | x, y, chunk.z << 4 | z))) {
            forget(chunk); // the disk is behind: better not known for a while than wrong
            WAITING.add(chunk);
        }
        if (timed) Blackbox.spent((System.nanoTime() - start) * SAMPLE, "world");
    }

    private static String lastHow;
    private static int lastHowId;

    /** The words are constants, and one word comes hundreds of times in a row. */
    private static int how(Recorder r, String how) {
        if (how != lastHow) {
            lastHowId = r.name(how);
            lastHow = how;
        }
        return lastHowId;
    }

    // ---- ticks

    static void beginTick(World world, Entity me) {
        boolean wanted = Blackbox.live() && Blackbox.recorder().settings().levels.disk(Category.WORLD).compareTo(Level.INFO) >= 0;
        if (wanted && !on) {
            stop();
            on = true;
            Blackbox.recorder().worldBegins(world.dimension.id, world.getSeed());
            moved = true;
        } else if (!wanted) leave(world);
        if (!on) return;
        int x = (int) Math.floor(me.x) >> 4, z = (int) Math.floor(me.z) >> 4;
        moved |= x != centerX || z != centerZ;
        centerX = x;
        centerZ = z;
    }

    /** The chunks of other worlds must not be held. Those of this one may have been loaded long before anybody saw it. */
    static void only(World world) {
        LOADED.removeIf(c -> c.world != world);
    }

    /** The world is gone, or nobody wants it any more. */
    static void stop() {
        for (FlattenedChunk c : FOLLOWED) ((Followed) c).blackbox$place(-1);
        FOLLOWED.clear();
        WAITING.clear();
        DECORATED.clear();
        Tiles.stop();
        Lights.stop();
        on = false;
    }

    /** Nobody wants the world any more, or it cannot be told: the reader has to know that it is not known from here on. */
    static void leave(World world) {
        if (!on) return;
        stop();
        Blackbox.recorder().worldBegins(world.dimension.id, world.getSeed());
    }

    static void endTick() {
        if (!on) return;
        if (lost) {
            lost = false;
            again(Blackbox.game().world);
        }
        if (moved) {
            moved = false;
            for (int i = FOLLOWED.size() - 1; i >= 0; i--) if (!near(FOLLOWED.get(i), FAR)) forget(FOLLOWED.get(i));
            WAITING.clear();
            for (Chunk c : LOADED) if (near(c, NEAR) && !followed((FlattenedChunk) c)) WAITING.add((FlattenedChunk) c);
        }
        Recorder r = Blackbox.recorder();
        boolean room = r.roomForCopies();
        int left = room ? COPIES : 0;
        for (FlattenedChunk c : DECORATED) {
            if (!followed(c)) continue;
            if (left-- > 0) copy(r, c, ChunkCopy.Why.DECORATED);
            else {
                forget(c);
                if (near(c, NEAR)) WAITING.add(c);
            }
        }
        decorated += DECORATED.size();
        DECORATED.clear();
        for (; left > 0 && !WAITING.isEmpty(); left--) {
            int best = 0;
            for (int i = 1; i < WAITING.size(); i++) if (distance(WAITING.get(i)) < distance(WAITING.get(best))) best = i;
            FlattenedChunk c = WAITING.get(best);
            WAITING.set(best, WAITING.get(WAITING.size() - 1));
            WAITING.remove(WAITING.size() - 1);
            if (followed(c)) continue;
            copy(r, c, ChunkCopy.Why.NEW);
            Lights.whole(r, c, LightCopy.LOADED);
            ((Followed) c).blackbox$place(FOLLOWED.size());
            FOLLOWED.add(c);
            ((Followed) c).blackbox$since(++follows);
            Tiles.followed(c);
        }
        Tiles.endTick(Blackbox.game().world);
        if (left == COPIES && !FOLLOWED.isEmpty()) {
            FlattenedChunk c = FOLLOWED.get(next = (next + 1) % FOLLOWED.size());
            copy(r, c, ChunkCopy.Why.CHECK);
            Lights.whole(r, c, 0);
        }
        Lights.endTick(r, FOLLOWED);
    }

    /** The writer has not got the last copies: begin again with everything. */
    static void again(World world) {
        if (!on) return;
        stop();
        on = moved = true;
        Blackbox.recorder().worldBegins(world.dimension.id, world.getSeed());
    }

    private static boolean near(Chunk c, int chunks) {
        return distance(c) <= chunks;
    }

    private static int distance(Chunk c) {
        return Math.max(Math.abs(c.x - centerX), Math.abs(c.z - centerZ));
    }

    static boolean on() {
        return on;
    }

    /** Which time this is that the chunk is followed, or -1. */
    static long since(Chunk c) {
        return followed(c) ? ((Followed) c).blackbox$since() : -1;
    }

    private static boolean followed(Chunk c) {
        return ((Followed) c).blackbox$place() >= 0;
    }

    private static void forget(FlattenedChunk c) {
        int place = ((Followed) c).blackbox$place();
        FlattenedChunk last = FOLLOWED.remove(FOLLOWED.size() - 1);
        if (last != c) {
            FOLLOWED.set(place, last);
            Lights.moved(last);
            ((Followed) last).blackbox$place(place);
        }
        ((Followed) c).blackbox$place(-1);
        Blackbox.recorder().forgetChunk(c.x, c.z);
    }

    // ---- copying

    private static void copy(Recorder r, FlattenedChunk chunk, ChunkCopy.Why why) {
        long start = System.nanoTime();
        ChunkCopy copy = r.copy();
        copy.begin(chunk.x, chunk.z, why);
        for (int i = 0; i < chunk.sections.length; i++) {
            ChunkSection section = chunk.sections[i];
            if (section == null) continue;
            int y = chunk.world.sectionIndexToCoord(i);
            PalettedContainer.Data<?> data = ((PalettedContainerAccess) section.getBlockStateContainer()).blackbox$data();
            int size = data.palette().getSize(), bits = data.storage().getElementBits();
            if (bits > 8) { // no palette of its own: more kinds of blocks in it than anybody builds
                copy.section(y, 16, all(section), section.getMetadataArray().data);
                continue;
            }
            copy.section(y, bits, data.storage().getData(), section.getMetadataArray().data);
            for (int n = 0; n < size; n++) copy.state(state((BlockState) data.palette().get(n)));
        }
        r.chunk(copy);
        long took = System.nanoTime() - start;
        copies++;
        copyNanos += took;
        worstCopy = Math.max(worstCopy, took);
    }

    private static long[] all(ChunkSection section) {
        long[] blocks = new long[1024];
        for (int i = 0; i < 4096; i++) blocks[i >> 2] |= (long) state(section.getBlockState(i & 15, i >> 8, i >> 4 & 15)) << (i & 3) * 16;
        return blocks;
    }

    /** The number by which the recording knows a state. */
    private static int state(BlockState state) {
        int known = STATES.getInt(state);
        if (known >= 0) return known;
        String name = name(state);
        known = name.isEmpty() ? 0 : Blackbox.recorder().state(name);
        STATES.put(state, known);
        return known;
    }

    /** "minecraft:wool 35", with the properties in between if it has any. Air is empty. */
    public static String name(BlockState state) {
        Block block = state.getBlock();
        if (state.isAir() && state.getEntries().isEmpty() && block.id == 0) return "";
        String text = state.toString();
        int properties = state.getEntries().isEmpty() ? -1 : text.lastIndexOf('[');
        return BlockRegistry.INSTANCE.getId(block) + (properties < 0 ? "" : text.substring(properties).replace(' ', '_')) + " " + block.id;
    }

    static String price() {
        return String.format(Locale.ROOT, "World: %d copies of chunks, %.1f us each, the longest %.0f us; %d changes of blocks; %d chunks decorated; %d loaded, %d followed",
                copies, copyNanos / 1e3 / Math.max(1, copies), worstCopy / 1e3, changes, decorated, LOADED.size(), FOLLOWED.size());
    }
}
