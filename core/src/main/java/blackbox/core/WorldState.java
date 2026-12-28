package blackbox.core;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;

/** The world at one moment: a body for every chunk, and what changed in it since. Made by playing records in order. */
final class WorldState {
    static final class Held {
        Body body;
        /** Pairs of a place and what is there now, oldest first. */
        int[] changes = NONE;
        int count;
        /** The last tick at which it was compared with the real one, or copied from it. */
        long sure;

        Held(Body body, long sure) {
            this.body = body;
            this.sure = sure;
        }

        void set(int place, int cell) {
            if (count * 2 == changes.length) changes = Arrays.copyOf(changes, Math.max(16, changes.length * 2));
            changes[count * 2] = place;
            changes[count * 2 + 1] = cell;
            count++;
        }

        void open(Blocks into) {
            body.open(into);
            for (int i = 0; i < count; i++) into.set(changes[i * 2], changes[i * 2 + 1]);
        }

        /** Its changes are part of this body from now on. */
        void settle(Body body) {
            this.body = body;
            changes = NONE;
            count = 0;
        }
    }

    private static final int[] NONE = {};

    LongMap<Held> chunks = new LongMap<>();
    /** By {@link Tile#key}. */
    LongMap<Tile> tiles = new LongMap<>();
    /** By {@link Blocks#key}. */
    LongMap<Light> light = new LongMap<>();
    /** The last row; it says how it goes on. */
    SkyTick sky;
    Long seed;
    Integer dimension;
    long tick = -1;

    WorldState copy() {
        return copy(false);
    }

    /**
     * @param sameWay both will only ever play the records of one recording, in their order: then what one adds to the
     * changes of a chunk is what the other would add in the same place, and they can share them. A hundred times faster.
     */
    WorldState copy(boolean sameWay) {
        WorldState c = new WorldState();
        c.dimension = dimension;
        c.tick = tick;
        c.tiles = new LongMap<>(tiles);
        c.light = new LongMap<>(light);
        c.chunks = new LongMap<>(chunks);
        c.sky = sky;
        c.seed = seed;
        for (Map.Entry<Long, Held> e : c.chunks.entrySet()) {
            Held was = e.getValue(), now = new Held(was.body, was.sure);
            now.changes = sameWay ? was.changes : Arrays.copyOf(was.changes, was.count * 2);
            now.count = was.count;
            e.setValue(now);
        }
        return c;
    }

    /** A copy that nobody will play on, as {@link #copy} with true. What is as it was in the one before is shared with it. */
    WorldState still(WorldState before) {
        WorldState c = copy(true);
        if (before != null) for (Map.Entry<Long, Held> e : c.chunks.entrySet()) {
            Held was = before.chunks.get(e.getKey()), now = e.getValue();
            if (was != null && was.body.same(now.body) && was.count == now.count && was.changes == now.changes && was.sure == now.sure) e.setValue(was);
        }
        return c;
    }

    /** For one who reads the file again and again: a chunk that much has changed in at once is what it was and that record, which stays in the file. */
    void play(WorldLog.Step s, Function<Body.Print, Body> bodies) {
        if (s.lies == null) {
            play(s.type, s.read(), bodies);
            return;
        }
        Buf.In in = s.read();
        tick = in.i64();
        Held h = chunks.get(Blocks.key(in.i32(), in.i32()));
        if (h != null) h.settle(new Body.Changed(h.body, h.changes, h.count, s.lies));
    }

    void play(int type, Buf.In in, Function<Body.Print, Body> bodies) {
        tick = in.i64();
        if (type == Format.WORLD) {
            chunks.clear();
            tiles.clear();
            light.clear();
            sky = null;
            dimension = in.i32();
            seed = in.at < in.end ? (Long) in.i64() : null;
        } else if (type == Format.FORGET) {
            int x = in.i32(), z = in.i32();
            chunks.remove(Blocks.key(x, z));
            light.remove(Blocks.key(x, z));
            if (!tiles.isEmpty()) tiles.values().removeIf(t -> t.x >> 4 == x && t.z >> 4 == z);
        } else if (type == Format.TILE) {
            Tile.play(in, tick, tiles);
        } else if (type == Format.LIGHT) {
            long key = Blocks.key(in.i32(), in.i32());
            in.u8();
            light.put(key, light.getOrDefault(key, Light.EMPTY).play(in, bodies));
        } else if (type == Format.SKY) {
            sky = SkyTick.read(in, tick);
        } else if (type == Format.CHUNK) {
            long key = Blocks.key(in.i32(), in.i32());
            in.u8();
            Body body = bodies.apply(new Body.Print(in.i64(), in.i64()));
            if (body == null) chunks.remove(key); // better unknown than wrong
            else chunks.put(key, new Held(body, tick));
        } else if (type == Format.BLOCKS || type == Format.DIFFERENT) {
            BlockRows.read(type, in, (x, y, z, cell, how, cause) -> {
                Held h = chunks.get(Blocks.key(x >> 4, z >> 4));
                if (h != null) h.set(Blocks.place(x, y, z), cell);
            });
        }
    }

    static void world(Buf b, long tick, int dimension, Long seed) {
        b.begin(Format.WORLD);
        b.i64(tick);
        b.i32(dimension);
        if (seed != null) b.i64(seed);
        b.end();
    }

    static void chunk(Buf b, long tick, int x, int z, ChunkCopy.Why why, Body.Print print) {
        b.begin(Format.CHUNK);
        b.i64(tick);
        b.i32(x);
        b.i32(z);
        b.u8(why.ordinal());
        b.i64(print.a);
        b.i64(print.b);
        b.end();
    }
}
