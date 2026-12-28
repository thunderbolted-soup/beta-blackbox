package blackbox.core;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The world of a recording for somebody who shows it: goes to any tick, forward and back, and tells what is different
 * there from what it told before. One thread at a time.
 */
public final class Replay {
    /** Told in no particular order. Chunks are not unpacked before somebody asks for them with {@link #open}. */
    public interface Sink {
        /** This chunk is new, or too much of it is. */
        void chunk(int x, int z);

        void gone(int x, int z);

        /**
         * This chunk was copied anew, and to find out what is different both have to be unpacked: half a second for all of
         * them. Or it is one of very many. True: whoever hears it will ask with {@link #compare} when there is time, and until then hears nothing of
         * the blocks and the light in it.
         */
        default boolean later(int x, int z) {
            return false;
        }

        /** @param cell number of the state in {@link #names} plus one, shifted by four, and the metadata; state 0 is air */
        void block(int x, int y, int z, int cell);

        /** What is in a chest, a furnace, a sign and the like is another thing now; null when there is none any more. Told after all blocks. */
        default void content(int x, int y, int z, BlockContent now) {
        }

        /** The light of blocks or of the sky is another one in this section: ask {@link #light}. Not told of chunks that {@link #chunk} has named. */
        default void light(int chunkX, int y, int chunkZ, boolean sky) {
        }
    }

    /** In ticks: copies around the place where somebody steps back and forth, closer together than those of {@link Frames}. */
    private static final int CLOSE = 10, KEPT = 40;
    private static final int MANY = 1000;
    /** Nanoseconds to say what is different: after a jump it is everywhere, and the rest can wait for {@link Sink#later}. */
    private static final long ENOUGH = 4_000_000;
    /** The light of every chunk was looked at so often while recording: docs/adr/0017. */
    static final int LOOKS = 21;

    /** What the sink knows of a chunk. */
    private static final class Told {
        Body body;
        /** Of the chunk, which goes on without it: but what is in it once stays. */
        int[] changes;
        long sure;
        int count;
        Light light;

        Told(WorldState.Held held, Light light) {
            is(held);
            this.light = light;
        }

        void is(WorldState.Held held) {
            body = held.body;
            changes = held.changes;
            sure = held.sure;
            count = held.count;
        }
    }

    private final WorldLog log;
    private final Frames frames;
    private final TreeMap<Integer, WorldState> close = new TreeMap<>();
    private final Map<Long, Told> told = new LongMap<>();
    private final Map<Long, Tile> toldTiles = new LongMap<>();
    private final Blocks a = new Blocks(), b = new Blocks();
    private WorldState state = new WorldState();
    private long tick;
    /** Steps before this one are in the state. */
    private int next;

    /** As it was recorded. */
    public Replay(Recording recording) {
        this(recording.world, recording.world.frames);
    }

    private Replay(WorldLog log, Frames frames) {
        this.log = log;
        this.frames = frames;
    }

    /** Of somebody who has the steps already in the order of {@link Early}. */
    Replay(Recording recording, Frames frames) {
        this(recording.world, frames);
    }

    /** The same, but light changes together with the block that changed it. */
    public static Replay toWatch(Recording recording) {
        List<WorldLog.Step> all = recording.world.steps;
        if (all.stream().noneMatch(s -> s.type == Format.LIGHT)) return new Replay(recording);
        Early early = new Early();
        List<WorldLog.Step> steps = new ArrayList<>(all.size());
        for (WorldLog.Step s : all) {
            long tick = early.tick(s);
            steps.add(tick == s.tick ? s : new WorldLog.Step(s, tick));
        }
        steps.sort(java.util.Comparator.comparingLong(s -> s.tick)); // what is at the same tick stays in its order
        return new Replay(recording.world, new Frames(steps, recording.world.bodies).walk());
    }

    /**
     * New light was found up to a second after it was there, and until then a block that was dug away would leave a black
     * hole. So the light goes back to the first change of a block, in the chunk or beside it, since the look before.
     */
    static final class Early {
        /** The last tick at which blocks of a chunk changed, and a bit for every one of the ticks before it. */
        private final LongMap<long[]> changes = new LongMap<>();
        /** Not before the chunk itself, or the light before. */
        private final LongMap<Long> bounds = new LongMap<>();

        private void changed(long chunk, long tick) {
            long[] c = changes.get(chunk);
            if (c == null) changes.put(chunk, c = new long[]{tick, 1});
            long later = tick - c[0];
            if (later <= 0) return;
            c[1] = later >= 63 ? 1 : c[1] << later | 1;
            c[0] = tick;
        }

        /** The first change from a tick on, or this one when there is none. */
        private long first(long chunk, long from, long none) {
            long[] c = changes.get(chunk);
            if (c == null || c[0] < from) return none;
            int back = (int) Math.min(62, c[0] - from); // so far the bits are wanted
            long bits = c[1] & (2L << back) - 1;
            return Math.min(none, c[0] - (63 - Long.numberOfLeadingZeros(bits)));
        }

        /** When this step is to act. All of them have to be asked about, in their order. */
        long tick(WorldLog.Step s) {
            Buf.In in = s.read();
            in.i64();
            if (s.type == Format.WORLD) {
                changes.clear();
                bounds.clear();
            } else if (s.type == Format.CHUNK || s.type == Format.FORGET) {
                bounds.put(Blocks.key(in.i32(), in.i32()), s.tick);
            } else if (s.type == Format.DIFFERENT) {
                changed(Blocks.key(in.i32(), in.i32()), s.tick);
            } else if (s.type == Format.BLOCKS) {
                long[] last = {Long.MIN_VALUE};
                BlockRows.read(s.type, in, (x, y, z, cell, how, cause) -> {
                    long key = Blocks.key(x >> 4, z >> 4);
                    if (key != last[0]) changed(last[0] = key, s.tick);
                });
            } else if (s.type == Format.LIGHT) {
                int x = in.i32(), z = in.i32();
                long key = Blocks.key(x, z), tick = s.tick;
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) tick = first(Blocks.key(x + dx, z + dz), s.tick - LOOKS, tick);
                Long bound = bounds.get(key);
                if (bound != null && tick < bound) tick = Math.min(s.tick, bound);
                bounds.put(key, tick);
                return tick;
            }
            return s.tick;
        }
    }

    /** State number n of a cell is the name number n - 1: "minecraft:wool 35", with its properties and the old number. */
    public List<String> names() {
        return log.names;
    }

    /** -1, 0 or 1; null when it is not known. */
    public Integer dimension() {
        return state.dimension;
    }

    /** Of the world, or null when it is not known. */
    public Long seed() {
        return state.seed;
    }

    /** Goes to the end of a tick. */
    public void to(long tick) {
        this.tick = tick;
        int target = frames.until(tick);
        Frames.Frame from = frames.before(target);
        Map.Entry<Integer, WorldState> near = close.floorEntry(target);
        if (near != null && (from == null || near.getKey() > from.step)) from = new Frames.Frame(near.getKey(), near.getValue());
        boolean back = next > target;
        if (back || from != null && from.step > next) {
            state = from == null ? new WorldState() : from.state.copy(true);
            next = from == null ? 0 : from.step;
        }
        long due = back && next < target ? frames.steps.get(next).tick + CLOSE : Long.MAX_VALUE; // who goes back will go back again
        for (; next < target; next++) {
            long now = frames.steps.get(next).tick;
            if (now >= due) {
                close.put(next, state.copy(true));
                due = now + CLOSE;
                if (close.size() > KEPT) close.remove(target - close.firstKey() > close.lastKey() - target ? close.firstKey() : close.lastKey());
            }
            frames.play(next, state);
        }
    }

    /** The sink knows nothing any more: it has begun a new world. */
    public void forget() {
        told.clear();
        toldTiles.clear();
    }

    /** What is different from the last time. */
    public void tell(Sink sink) {
        for (Iterator<Map.Entry<Long, Told>> all = told.entrySet().iterator(); all.hasNext(); ) {
            long key = all.next().getKey();
            if (state.chunks.containsKey(key)) continue;
            all.remove();
            sink.gone((int) (key >> 32), (int) key);
        }
        long until = System.nanoTime() + ENOUGH;
        for (Map.Entry<Long, WorldState.Held> e : state.chunks.entrySet()) {
            long key = e.getKey();
            WorldState.Held now = e.getValue();
            Told was = told.get(key);
            Light light = state.light.get(key);
            if (was == null || (was.light == null) != (light == null)) {
                told.put(key, new Told(now, light));
                sink.chunk((int) (key >> 32), (int) key);
                continue;
            }
            boolean copied = !was.body.same(now.body) || was.sure != now.sure;
            if (!copied && was.count == now.count && was.light == light) continue;
            if ((copied || System.nanoTime() > until) && sink.later((int) (key >> 32), (int) key)) continue;
            different(key, was, now, light, sink);
        }
        contents(sink);
    }

    private void different(long key, Told was, WorldState.Held now, Light light, Sink sink) {
        if (!was.body.same(now.body) || was.sure != now.sure) another((int) (key >> 32), (int) key, was, now, sink);
        else if (was.count != now.count) same((int) (key >> 32), (int) key, was, now, sink);
        was.is(now);
        if (was.light == light) return;
        if (light != null) for (int slot = Math.min(was.light.low(), light.low()), to = Math.max(was.light.high(), light.high()); slot < to; slot++) {
            if (!Light.Part.same(was.light.part(slot), light.part(slot))) sink.light((int) (key >> 32), slot >> 1, (int) key, (slot & 1) != 0);
        }
        was.light = light;
    }

    /** What is different by now in a chunk that was left for {@link Sink#later}. */
    public void compare(int chunkX, int chunkZ, Sink sink) {
        long key = Blocks.key(chunkX, chunkZ);
        Told was = told.get(key);
        WorldState.Held now = state.chunks.get(key);
        if (was != null && now != null) different(key, was, now, state.light.get(key), sink);
    }

    private void contents(Sink sink) {
        for (Iterator<Tile> all = toldTiles.values().iterator(); all.hasNext(); ) {
            Tile was = all.next();
            if (state.tiles.containsKey(was.key())) continue;
            all.remove();
            sink.content(was.x, was.y, was.z, null);
        }
        for (Tile now : state.tiles.values()) {
            Tile was = toldTiles.put(now.key(), now);
            if (was != now && (was == null || was.tick != now.tick || was.type != now.type || !was.nbt.equals(now.nbt))) sink.content(now.x, now.y, now.z, content(now));
        }
    }

    private BlockContent content(Tile t) {
        return new BlockContent(t.at(tick), t.tick, false, log.names);
    }

    /** Its numbers as they are at this tick. Null when there is nothing of the kind, or it is not known. */
    public BlockContent content(int x, int y, int z) {
        Tile t = state.tiles.get(Tile.key(x, y, z));
        return t == null ? null : content(t);
    }

    /** The same copy with more or fewer changes on top. */
    private void same(int chunkX, int chunkZ, Told was, WorldState.Held now, Sink sink) {
        boolean forward = now.count > was.count;
        int[] changes = forward ? now.changes : was.changes;
        int from = Math.min(now.count, was.count), to = Math.max(now.count, was.count);
        if (!forward) now.open(b);
        for (int i = from; i < to; i++) {
            int place = changes[i * 2];
            tell(chunkX, chunkZ, place, forward ? changes[i * 2 + 1] : b.get(place), sink);
        }
    }

    private void another(int chunkX, int chunkZ, Told was, WorldState.Held now, Sink sink) {
        was.body.open(a);
        for (int i = 0; i < was.count; i++) a.set(was.changes[i * 2], was.changes[i * 2 + 1]);
        now.open(b);
        if (a.compare(b, null) > MANY) sink.chunk(chunkX, chunkZ);
        else a.compare(b, (place, before, after) -> tell(chunkX, chunkZ, place, after, sink));
    }

    private static void tell(int chunkX, int chunkZ, int place, int cell, Sink sink) {
        sink.block(chunkX << 4 | place & 15, place >> 8, chunkZ << 4 | place >> 4 & 15, cell);
    }

    /** The light of this chunk is in the recording. It is not in old ones, and in the first moments of a chunk. */
    public boolean lit(int chunkX, int chunkZ) {
        return state.light.containsKey(Blocks.key(chunkX, chunkZ));
    }

    /** As {@link WorldLog.At#lightOf}: what the game holds for a section, 2048 bytes. Null when it is not known, or the game has no such section. */
    public byte[] light(int chunkX, int y, int chunkZ, boolean sky) {
        Light l = state.light.get(Blocks.key(chunkX, chunkZ));
        Light.Part p = l == null ? null : l.part(Light.slot(y, sky ? 1 : 0));
        return p == null ? null : p.bytes();
    }

    /** Behind the last section that has any light written down. */
    public int lightTop(int chunkX, int chunkZ) {
        Light l = state.light.get(Blocks.key(chunkX, chunkZ));
        return l == null ? 0 : l.high() + 1 >> 1;
    }

    /** How many chunks are known. */
    public int size() {
        return state.chunks.size();
    }

    public boolean knows(int chunkX, int chunkZ) {
        return state.chunks.containsKey(Blocks.key(chunkX, chunkZ));
    }

    /**
     * The sections of a chunk from the one at height zero up, null for air: 4096 cells each, x fastest, then z, then y.
     * They are good until the next call. Null when the chunk is not known.
     */
    public int[][] open(int chunkX, int chunkZ) {
        WorldState.Held held = state.chunks.get(Blocks.key(chunkX, chunkZ));
        if (held == null) return null;
        held.open(b);
        int[][] sections = new int[16][];
        for (int y = 0; y < sections.length; y++) sections[y] = b.has(y) ? b.section(y) : null;
        return sections;
    }
}
