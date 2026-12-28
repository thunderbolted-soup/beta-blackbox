package blackbox.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The writer's side of the world, docs/adr/0016. It knows the world twice: as it is now, to compare it with what the game
 * says, and as it was before the oldest segment, because that is what the rest of the segments start from.
 */
final class WorldStore {
    /** Up to so many differences are written block by block: shorter than the chunk, and they can be asked for. */
    private static final int FEW = 1000;
    /** So many changes in one chunk are made part of its body, or a machine that blinks for hours would fill the memory. */
    private static final int MANY = 4096;

    private final Names names;
    private final Map<Body.Print, Body> bodies = new HashMap<>();
    private WorldState now = new WorldState();
    private WorldState before = new WorldState();
    /** What the open segment says of the world, without the bodies. */
    private final Buf log = new Buf(1 << 12);

    private final Blocks real = new Blocks(), expected = new Blocks();
    private final BlockRows.Different different = new BlockRows.Different();
    private final Buf raw = new Buf(64 << 10), record = new Buf(1 << 10);
    private List<String> table;
    /** What the open segment has in it. */
    private List<Body.Print> fresh = new ArrayList<>();
    /** While a demo goes on: whatever is older is written once more when somebody speaks of it, for the demo has nothing older in it. */
    int oldest;

    /** The world at some moment: records, and the bodies they speak of. */
    static final class Before {
        final Buf records;
        final Map<Body.Print, Body> bodies = new java.util.LinkedHashMap<>();

        Before(Buf records) {
            this.records = records;
        }

        private void add(Body b) {
            bodies.putIfAbsent(b.print, b);
        }
    }

    WorldStore(Names names) {
        this.names = names;
    }

    /** A record of the game thread that is on its way to the disk. */
    void played(byte[] data, int start, int type, Buf.In in) {
        log.bytes(data, start, in.end - start);
        now.play(type, in, bodies::get);
        if (type == Format.DIFFERENT) {
            Buf.In of = new Buf.In(data, start + 5 + 8, in.end);
            WorldState.Held h = now.chunks.get(Blocks.key(of.i32(), of.i32()));
            if (h != null && h.count > MANY) h.settle(body(h));
        }
        if (type != Format.BLOCKS) return;
        for (Map.Entry<Long, WorldState.Held> e : now.chunks.entrySet()) {
            WorldState.Held h = e.getValue();
            if (h.count > MANY) h.settle(body(h));
        }
    }

    private List<String> names(int needed) {
        if (table == null || table.size() < needed) table = names.since(0);
        return table;
    }

    private Body.Print print(Blocks blocks) {
        raw.clear();
        blocks.write(raw);
        return Body.print(raw, names(names.size()));
    }

    /** The chunk with its changes as one body, a known one if there is. */
    private Body body(WorldState.Held h) {
        if (h.count == 0) return h.body;
        h.open(expected);
        Body.Print print = print(expected);
        Body known = bodies.get(print);
        return known != null ? known : Body.of(expected, print);
    }

    /**
     * Compares a copy with what the recording says and writes what the recording did not know.
     *
     * @param out     for the records
     * @param outBody for bodies, which are on the disk before the records
     * @return what changed without anybody telling, or null
     */
    Event copied(ChunkCopy c, int segment, Buf out, Buf outBody) {
        long key = Blocks.key(c.x, c.z);
        WorldState.Held h = now.chunks.get(key);
        if (c.why == ChunkCopy.Why.CHECK && h == null) return null;
        c.read(real);
        Event told = null;
        ChunkCopy.Why why = c.why;
        if (h != null) {
            h.open(expected);
            long sure = h.sure;
            h.sure = c.tick;
            int differ = expected.compare(real, null);
            if (differ == 0) return null;
            if (why == ChunkCopy.Why.CHECK) {
                why = ChunkCopy.Why.SILENT;
                told = silent(c, differ, sure);
            }
            if (differ <= FEW) {
                record.clear();
                int how = names.id(why.name().toLowerCase(java.util.Locale.ROOT));
                expected.compare(real, (place, was, is) -> different.add(place, is));
                different.write(record, c.tick, c.x, c.z, how);
                write(out);
                return told;
            }
        }
        Body.Print print = print(real);
        Body body = bodies.get(print);
        if (body == null) bodies.put(print, body = Body.of(real, print));
        write(body, segment, outBody);
        record.clear();
        WorldState.chunk(record, c.tick, c.x, c.z, why, print);
        write(out);
        return told;
    }

    /** The light of a chunk, compared with what the recording says of it: only what is different is written. */
    void lit(LightCopy c, int segment, Buf out, Buf outBody) {
        long key = Blocks.key(c.x, c.z);
        if (!now.chunks.containsKey(key)) return;
        Light was = now.light.getOrDefault(key, Light.EMPTY);
        record.clear();
        Light.begin(record, c.tick, c.x, c.z, c.by == 0 ? Light.UNSEEN : c.by);
        int empty = record.size, fresh = 0;
        int[] slots = new int[c.count];
        raw.clear();
        for (int i = 0; i < c.count; i++) {
            int at = i * Light.BYTES, slot = c.slots[i], even = Light.Part.even(c.data, at);
            Light.Part before = was.part(slot);
            if (even >= 0) {
                if (before != null ? before.all == even : was != Light.EMPTY && even == Light.without(slot, now.dimension)) continue; // or a section has just been made
                Light.even(record, slot, even);
                continue;
            }
            byte[] known = before == null ? null : before.bytes();
            if (known != null) {
                if (same(known, c.data, at)) continue;
                if (Light.different(record, slot, known, c.data, at)) continue;
            }
            slots[fresh++] = slot;
            raw.bytes(c.data, at, Light.BYTES);
        }
        if (fresh > 0) {
            Body.Print print = Body.printOfLight(raw);
            Body body = bodies.get(print);
            if (body == null) bodies.put(print, body = Body.light(raw, print));
            write(body, segment, outBody);
            Light.whole(record, slots, fresh, print);
        }
        if (record.size == empty) return;
        record.end();
        write(out);
    }

    private static boolean same(byte[] half, byte[] data, int at) {
        for (int i = 0; i < Light.BYTES; i++) if (half[i] != data[at + i]) return false;
        return true;
    }

    /** The segment speaks of this body. */
    private void write(Body body, int segment, Buf outBody) {
        if (body.writtenIn == 0 || body.writtenIn < oldest) {
            body.writtenIn = segment;
            fresh.add(body.print);
            body.write(outBody);
        }
        body.lastUse = segment;
    }

    private void write(Buf out) {
        out.bytes(record.data, 0, record.size);
        Buf.In in = new Buf.In(record.data, 0, record.size);
        int type = in.u8();
        in.i32();
        played(record.data, 0, type, in);
    }

    private Event silent(ChunkCopy c, int differ, long sure) {
        StringBuilder places = new StringBuilder();
        int[] told = {0};
        expected.compare(real, (place, was, is) -> {
            if (told[0]++ >= 5) return;
            places.append(places.length() == 0 ? "" : " ").append(name(was)).append("->").append(name(is)).append("@(")
                    .append(c.x << 4 | place & 15).append(',').append(place >> 8).append(',').append(c.z << 4 | place >> 4 & 15).append(')');
        });
        return new Event(Level.WARN, "world", "silent", "chunk@(" + c.x + "," + c.z + ")").with("blocks", differ).with("what", places)
                .with("after", sure).with("before", c.tick);
    }

    private String name(int cell) {
        return WorldLog.name(cell, names(cell >> 4));
    }

    private int markLog, markFresh;

    void mark() {
        markLog = log.size;
        markFresh = fresh.size();
    }

    /** What was said since the mark is not on its way to the disk after all, and of the world now nothing is certain. */
    void rollback() {
        log.size = Math.min(log.size, markLog);
        while (fresh.size() > markFresh) bodies.remove(fresh.remove(fresh.size() - 1));
        WorldState lost = now;
        now = new WorldState();
        now.dimension = lost.dimension;
        now.seed = lost.seed;
        now.tick = lost.tick;
    }

    /** From here on the world is not known, and whoever reads it has to know that. */
    void lose(Buf out) {
        if (now.dimension == null) return;
        record.clear();
        WorldState.world(record, now.tick + 1, now.dimension, now.seed);
        write(out);
    }

    // ---- segments

    /** What is in the segment that is being closed. */
    List<Body.Print> closeBodies() {
        List<Body.Print> all = fresh;
        fresh = new ArrayList<>();
        return all;
    }

    /** What the segment that is being closed says of the world. */
    byte[] closeLog() {
        if (log.size == 0) return null;
        byte[] packed = Writer.compress(log, java.util.zip.Deflater.BEST_SPEED);
        log.clear();
        return packed;
    }

    private void play(WorldState on, byte[] log) throws java.util.zip.DataFormatException {
        if (log == null) return;
        byte[] data = Recording.unpack(log);
        for (Buf.In in = new Buf.In(data, 0, data.length); in.at < data.length; ) {
            int type = in.u8(), length = in.i32();
            on.play(type, new Buf.In(data, in.at, in.at + length), bodies::get);
            in.at += length;
        }
    }

    boolean empty() {
        return bodies.isEmpty() && now.tick < 0;
    }

    /** These segments, the oldest there are, will be deleted: the world before the next one. Null when it is not known. */
    Before forget(List<byte[]> logs, int next) throws java.util.zip.DataFormatException {
        WorldState before = this.before.copy(); // when there is no memory for all of this, nothing has changed
        for (byte[] log : logs) play(before, log);
        Before base = base(before, next);
        Set<Body> needed = new HashSet<>();
        for (WorldState state : new WorldState[]{before, now}) {
            for (WorldState.Held h : state.chunks.values()) needed.add(h.body);
        }
        bodies.values().removeIf(b -> b.lastUse < next && !needed.contains(b));
        for (Body b : needed) bodies.putIfAbsent(b.print, b);
        // light holds on to its bodies itself, and they come back much more seldom
        this.before = before;
        return base;
    }

    /** The world after these oldest segments, which stay where they are. For a recording that begins later than they do. */
    Before after(List<byte[]> logs, int next) throws java.util.zip.DataFormatException {
        WorldState state = logs.isEmpty() ? before : before.copy();
        for (byte[] log : logs) play(state, log);
        return base(state, next);
    }

    /** The world as it is, for a demo that begins with the next segment. */
    Before current(int next) {
        oldest = next;
        return base(now, next);
    }

    /** Records that make this state, and the bodies that the segments from there on speak of without having them. */
    private Before base(WorldState state, int next) {
        if (state.tick < 0) return null;
        Buf b = new Buf(1 << 20);
        b.begin(Format.BASE);
        b.i32(next);
        b.end();
        if (state.dimension != null) {
            WorldState.world(b, state.tick, state.dimension, state.seed);
        }
        if (state.sky != null) state.sky.at(state.tick).write(b);
        Before all = new Before(b);
        for (WorldState.Held h : state.chunks.values()) {
            if (h.count > 0) h.settle(body(h));
            all.add(h.body);
        }
        for (Light l : state.light.values()) if (l.whole() != null) all.add(l.whole());
        for (Body body : bodies.values()) {
            if (body.lastUse >= next && body.writtenIn < next) all.add(body);
        }
        for (Tile t : state.tiles.values()) t.at(state.tick).write(b, Tile.WHOLE);
        for (Map.Entry<Long, WorldState.Held> e : state.chunks.entrySet()) {
            WorldState.chunk(b, state.tick, (int) (e.getKey() >> 32), (int) (long) e.getKey(), ChunkCopy.Why.BASE, e.getValue().body.print);
        }
        for (Map.Entry<Long, Light> e : state.light.entrySet()) e.getValue().write(b, state.tick, (int) (e.getKey() >> 32), (int) (long) e.getKey());
        return all;
    }
}
