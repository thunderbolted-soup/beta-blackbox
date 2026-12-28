package blackbox.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The world as a recording has it, at any of its ticks. */
public final class WorldLog {
    static final class Step {
        final int type;
        final Buf.In in;
        final long tick;
        /** Where a long one lies, for {@link WorldState#play(Step, java.util.function.Function)}; or null. */
        Body.Place lies;

        Step(int type, Buf.In in) {
            this.type = type;
            this.in = new Buf.In(in.data, in.at, in.end);
            this.tick = in.i64();
        }

        /** The same one, but it is to act at another tick. */
        Step(Step of, long tick) {
            type = of.type;
            in = of.in;
            lies = of.lies;
            this.tick = tick;
        }

        Buf.In read() {
            return new Buf.In(in.data, in.at, in.end);
        }
    }

    private final Recording recording;
    final Map<Body.Print, Body> bodies = new HashMap<>();
    /** Those of them that are light. */
    private final Set<Body.Print> lit = new HashSet<>();
    final List<Step> steps = new ArrayList<>();
    List<String> names = new ArrayList<>();
    /** Of the world as it was recorded. */
    Frames frames = new Frames(steps, bodies);
    private final List<List<String>> tables = new ArrayList<>();
    private List<String> last;
    private final Map<Integer, String> cells = new HashMap<>();
    /** Of the segment being read, and the first one that the base does not have in it already. */
    int segment;
    private int from;

    WorldLog(Recording recording) {
        this.recording = recording;
    }

    void table(List<String> names) {
        if (names != last) tables.add(last = names);
    }

    void add(int type, Buf.In in, List<String> names) {
        table(names);
        if (type == Format.BASE) {
            from = in.i32();
        } else if (type == Format.BODY || type == Format.PACKED) {
            Body b = Body.read(type, in);
            if (recording.want.world) bodies.putIfAbsent(b.print, b);
            else there.add(b.print);
        } else if (segment >= from) {
            if (recording.want.world) {
                // by itself: beside it lie rows of entities, and nobody could let go of them
                Step s = new Step(type, new Buf.In(java.util.Arrays.copyOfRange(in.data, in.at, in.end), 0, in.end - in.at));
                if (s.tick <= recording.want.to) steps.add(s);
            } else if (type == Format.SKY) recording.skies.add(SkyTick.read(in, in.i64()));
            else if (type == Format.CHUNK) {
                in.at += 17;
                mentioned.add(new Body.Print(in.i64(), in.i64()));
            } else if (type == Format.LIGHT) {
                in.at += 17;
                Light.read(in, (slot, p) -> {
                    if (p != null) mentioned.add(p);
                });
            }
        }
    }

    /** There is one table for the whole session; some segments have less of it, and damaged ones have holes. */
    void names() {
        for (List<String> t : tables) for (int i = 0; i < t.size(); i++) {
            if (i == names.size()) names.add(t.get(i));
            else if (names.get(i).startsWith(Recording.LOST)) names.set(i, t.get(i));
        }
        tables.clear();
        last = null;
    }

    /** When nobody wants the world: only whether all of it is there. */
    private final Set<Body.Print> there = new HashSet<>(), mentioned = new HashSet<>();

    /** Works out what every block was before it changed. */
    void finish() {
        mentioned.removeAll(there);
        if (!mentioned.isEmpty()) missing(mentioned.size());
        mentioned.clear();
        there.clear();
        names();
        WorldState state = new WorldState();
        Map<Long, Blocks> open = new LongMap<>();
        Set<Body.Print> lost = new LinkedHashSet<>();
        for (int i = 0; i < steps.size(); i++) {
            Step s = steps.get(i);
            frames.pass(i, state);
            Buf.In in = s.read();
            in.i64();
            if (s.type == Format.BLOCKS || s.type == Format.DIFFERENT) {
                changes(s, in, state, open, (x, y, z, how) -> {
                    recording.blocksInAll++;
                    return recording.want.change(s.tick, x, y, z);
                }, recording.blocks::add);
                continue;
            }
            if (s.type == Format.TILE) {
                int x = (int) in.zigzag(), y = (int) in.zigzag(), z = (int) in.zigzag();
                Tile was = state.tiles.get(Tile.key(x, y, z));
                boolean gone = in.u8() == Tile.GONE;
                in = s.read();
                in.i64();
                Tile t = Tile.play(in, s.tick, state.tiles);
                if (t != null) recording.contents.add(new BlockContent(gone ? was : t, s.tick, gone, names));
                continue;
            }
            if (s.type == Format.LIGHT) {
                LightRow row = new LightRow();
                row.tick = s.tick;
                row.x = in.i32();
                row.z = in.i32();
                row.writers = Light.by(in.u8());
                Light.read(in, (slot, p) -> {
                    row.parts++;
                    if (p != null && bodies.containsKey(p)) lit.add(p);
                });
                recording.lights.add(row);
            } else if (s.type == Format.SKY) recording.skies.add(SkyTick.read(in, s.tick));
            state.play(s.type, s.read(), p -> {
                Body b = bodies.get(p);
                if (b == null) lost.add(p);
                return b;
            });
            if (s.type == Format.WORLD) {
                open.clear();
                SkyTick last = recording.skies.isEmpty() ? null : recording.skies.get(recording.skies.size() - 1);
                if (last != null) last.until = Math.min(last.until, s.tick);
            }
            if (s.type != Format.CHUNK && s.type != Format.FORGET) continue;
            ChunkRow row = new ChunkRow();
            row.tick = s.tick;
            row.x = in.i32();
            row.z = in.i32();
            row.what = s.type == Format.FORGET ? "forgotten" : ChunkCopy.Why.values()[in.u8()].name().toLowerCase(Locale.ROOT);
            recording.chunks.add(row);
            open.remove(Blocks.key(row.x, row.z));
        }
        if (!lost.isEmpty()) missing(lost.size());
    }

    /** Asked before anything is made: there are a hundred million of them in an hour. */
    interface Wanted {
        boolean is(int x, int y, int z, String how);
    }

    /**
     * What becomes of every block in one record, and what it was before. Plays it too.
     *
     * @param in behind the tick
     * @param open chunks that are unpacked already
     */
    void changes(Step s, Buf.In in, WorldState state, Map<Long, Blocks> open, Wanted wanted, java.util.function.Consumer<BlockChange> each) {
        BlockRows.read(s.type, in, (x, y, z, cell, how, cause) -> {
            long key = Blocks.key(x >> 4, z >> 4);
            WorldState.Held h = state.chunks.get(key);
            Blocks b = open.get(key);
            if (b == null && h != null) {
                h.open(b = new Blocks());
                open.put(key, b);
            }
            int place = Blocks.place(x, y, z), was = b == null ? -1 : b.get(place);
            if (h != null) h.set(place, cell);
            if (b != null) b.set(place, cell);
            if (was == cell) return; // set again by what was going on around it
            String why = how < names.size() ? names.get(how) : "?" + how;
            if (!wanted.is(x, y, z, why)) return;
            BlockChange c = new BlockChange();
            c.tick = s.tick;
            c.x = x;
            c.y = y;
            c.z = z;
            c.was = was < 0 ? null : name(was);
            c.now = name(cell);
            c.how = why;
            c.event = cause == 0 ? null : (Long) cause;
            each.accept(c);
        });
    }

    private void missing(int bodies) {
        recording.problems.add(bodies + " chunks of the world are mentioned but not in the file");
    }

    /** There are no blocks in it; the hour and the seed there can be. */
    public boolean empty() {
        return recording.chunks.isEmpty();
    }

    /** What the file spends on chunks, in bytes. */
    public long bodyBytes() {
        long sum = 0;
        for (Body b : bodies.values()) if (!lit.contains(b.print)) sum += b.packed.length;
        return sum;
    }

    public int bodies() {
        return bodies.size() - lit.size();
    }

    /** The same for light. */
    public long lightBytes() {
        long sum = 0;
        for (Body.Print p : lit) sum += bodies.get(p).packed.length;
        return sum;
    }

    /** How many pieces it is in: halves of sections in old files, all that was new of a chunk since format 8. */
    public int lightBodies() {
        return lit.size();
    }

    private String name(int cell) {
        return cells.computeIfAbsent(cell, c -> name(c, names));
    }

    /** "stone", "wool:14", "lamp[lit=true]", "somemod:thing": the namespace of the game itself is left out. */
    static String name(int cell, List<String> names) {
        int state = cell >> 4, meta = cell & 15;
        String name = state == 0 ? "air" : state <= names.size() ? names.get(state - 1) : "?" + state;
        int space = name.indexOf(' '); // the old number of the block follows
        if (space > 0) name = name.substring(0, space);
        if (name.startsWith("minecraft:")) name = name.substring(10);
        return meta == 0 ? name : name + ":" + meta;
    }

    /** The world at the end of a tick. Chunks are unpacked when they are asked for. */
    public At at(long tick) {
        return new At(frames.at(tick), tick);
    }

    public final class At {
        private final WorldState state;
        private final Map<Long, Blocks> open = new LongMap<>();

        private final long tick;

        private At(WorldState state, long tick) {
            this.state = state;
            this.tick = tick;
        }

        /** Of the chunks that are known: x and z. */
        public List<int[]> chunks() {
            List<int[]> all = new ArrayList<>();
            for (long key : state.chunks.keySet()) all.add(new int[]{(int) (key >> 32), (int) key});
            return all;
        }

        /** What is in every chest, furnace, sign and the like that is known, its numbers as they are at this tick. */
        public List<BlockContent> contents() {
            List<BlockContent> all = new ArrayList<>();
            for (Tile t : state.tiles.values()) all.add(new BlockContent(t.at(tick), t.tick, false, names));
            return all;
        }

        /** Null when there is nothing of the kind, or it is not known. */
        public BlockContent content(int x, int y, int z) {
            Tile t = state.tiles.get(Tile.key(x, y, z));
            return t == null ? null : new BlockContent(t.at(tick), t.tick, false, names);
        }

        /** -1, 0 or 1; null when it is not known. */
        public Integer dimension() {
            return state.dimension;
        }

        /** Of the world, or null when it is not known. */
        public Long seed() {
            return state.seed;
        }

        /** The hour and the weather at the end of this tick, or null when they are not known. */
        public SkyTick sky() {
            return state.sky == null ? null : state.sky.at(tick);
        }

        /**
         * The light of a section as the game held it: 2048 bytes, half a byte each, low half first, z fastest, then y, then
         * x. It never changes, so whoever draws can compare {@link #lightMark}. Null when it is not known.
         *
         * @param y which section, counted from height zero
         */
        public byte[] lightOf(int chunkX, int chunkZ, int y, boolean sky) {
            Light l = state.light.get(Blocks.key(chunkX, chunkZ));
            if (l == null) return null;
            int slot = Light.slot(y, sky ? 1 : 0);
            Light.Part p = l.part(slot);
            byte[] bytes = (p != null ? p : Light.Part.even(Light.without(slot, state.dimension))).bytes();
            return bytes == null ? null : bytes.clone();
        }

        /** Another object whenever the light of the chunk is another one; null when it is not known. */
        public Object lightMark(int chunkX, int chunkZ) {
            return state.light.get(Blocks.key(chunkX, chunkZ));
        }

        /** 0 to 15, or -1 when it is not known. For the light one sees, take {@link SkyTick#darkness} off that of the sky. */
        public int light(int x, int y, int z, boolean sky) {
            byte[] half = lightOf(x >> 4, z >> 4, y >> 4, sky);
            if (half == null) return -1;
            int at = (x & 15) << 8 | (y & 15) << 4 | z & 15;
            return half[at >> 1] >> (at & 1) * 4 & 15;
        }

        /** What stands there, or null when the chunk is not known at this tick. */
        public String block(int x, int y, int z) {
            int cell = cell(x, y, z);
            return cell < 0 ? null : name(cell);
        }

        /** The full name of the state with its old number, "" for air; null when it is not known. */
        public String state(int x, int y, int z) {
            int cell = cell(x, y, z);
            return cell < 0 ? null : cell >> 4 == 0 ? "" : names.get((cell >> 4) - 1);
        }

        public int meta(int x, int y, int z) {
            int cell = cell(x, y, z);
            return cell < 0 ? -1 : cell & 15;
        }

        private int cell(int x, int y, int z) {
            long key = Blocks.key(x >> 4, z >> 4);
            Blocks b = open.get(key);
            if (b == null) {
                WorldState.Held h = state.chunks.get(key);
                if (h == null) return -1;
                h.open(b = new Blocks());
                open.put(key, b);
            }
            return b.get(Blocks.place(x, y, z));
        }

        /** Lets go of an unpacked chunk, for whoever walks through all of them. */
        public void close(int chunkX, int chunkZ) {
            open.remove(Blocks.key(chunkX, chunkZ));
        }
    }
}
