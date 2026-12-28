package blackbox.core;

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.AbstractList;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A recording for whoever watches it, of any length: what happened, the player and the sky are in memory, the world and
 * the rows of entities stay in the file and are read some seconds at a time, docs/adr/0031. All of it is gone through once
 * when it is opened. On the way copies of the state are taken, so to be anywhere one reads only what is around.
 */
public final class Reel implements Closeable {
    /** How far it is with opening, for the screen; and who does not want it any more. */
    public static final class Progress {
        public volatile float done;
        public volatile boolean stop;
    }

    /** For everything that is read again and again, in bytes. */
    static long ROOM = 64L << 20;
    static final long BLOCKS = 24L << 20;
    /** An entity has a row in every tick in which something about it is new. */
    private static final int ROW = 176, STEP = 120;
    private static final int MOST = 256;

    /** One part of the file that has something of the world or of the entities, and all ticks up to the next one. */
    private static final class Unit {
        final Parts.Part part;
        final int number;
        long start = Long.MAX_VALUE;
        int stepsFrom, steps, rowsFrom, rows;
        /** How many of each it has itself, for whoever reads it again. */
        int ownSteps, ownRows;
        /** Light that is to act earlier than it was found: which steps, and when. Those that go to the unit before have {@link #AWAY}. */
        int[] moved = {};
        long[] to = {};
        /** Light that was found in the next one. */
        final List<WorldLog.Step> late = new ArrayList<>(0);
        /** Rows that say something new although they stand in the list of everybody that a segment begins with. */
        List<EntityTick> news = Collections.emptyList();
        /** Or, when there is no such list: who was there before. */
        EntityState before;
        /** Out of the detailed minute. */
        List<EntityTick> minute = Collections.emptyList();
        Loaded loaded;

        Unit(Parts.Part part, int number) {
            this.part = part;
            this.number = number;
        }
    }

    private static final long AWAY = Long.MIN_VALUE;

    /** What was read of a unit. */
    private static final class Loaded {
        WorldLog.Step[] steps;
        EntityTick[] rows;
        long bytes;
        Map<Long, List<BlockChange>> changes;
    }

    public final Recording recording;
    private final Parts parts;
    private final List<Unit> units = new ArrayList<>();
    private final Map<Body.Print, Body> bodies = new HashMap<>();
    private final Frames frames;
    private Crowd crowd;
    private Replay replay;
    private boolean world;
    private int from, stepsInAll, rowsInAll;

    private Reel(Path path) throws IOException {
        recording = new Recording(new Taking());
        parts = Parts.of(path, recording);
        frames = new Frames(new Steps(), bodyOf);
    }

    /** Takes seconds for a long one. */
    public static Reel open(Path path, Progress progress) throws IOException {
        Reel r = new Reel(path);
        try {
            r.through(progress);
            return r;
        } catch (IOException | RuntimeException | Error e) {
            r.close();
            throw e;
        }
    }

    /** All that is there at any tick, for eyes. */
    public Seek seek() {
        return new Seek(recording, replay, crowd);
    }

    /** For tests: no copies of the world on the way. */
    void onlyFromTheBeginning() {
        frames.all().subList(1, frames.all().size()).clear();
    }

    /** There are blocks in it. */
    public boolean world() {
        return world;
    }

    // ---- once through all of it

    private final ArrayDeque<Unit> pending = new ArrayDeque<>();
    private final Map<Unit, List<WorldLog.Step>> steps = new HashMap<>();
    private final Map<Unit, List<EntityTick>> rows = new HashMap<>();
    private final List<EntityTick> minute = new ArrayList<>();
    private final Replay.Early early = new Replay.Early();
    private WorldState state = new WorldState();
    private int every = 1, finished;
    private volatile boolean exact;

    /** Three things go on side by side: a part is unpacked, the one before is taken to pieces, and the one before that is played. */
    private void through(Progress progress) throws IOException {
        ExecutorService unpacks = one("Blackbox unpacks"), plays = one("Blackbox plays");
        try {
            through(progress, unpacks, plays);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable why = e.getCause();
            if (why instanceof RuntimeException) throw (RuntimeException) why;
            if (why instanceof Error) throw (Error) why;
            throw new IOException(why);
        } catch (InterruptedException e) {
            throw new java.io.InterruptedIOException();
        } finally {
            unpacks.shutdownNow();
            plays.shutdownNow();
            try {
                plays.awaitTermination(1, java.util.concurrent.TimeUnit.MINUTES); // it may be in the middle of the file
                unpacks.awaitTermination(1, java.util.concurrent.TimeUnit.MINUTES);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static ExecutorService one(String name) {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        });
    }

    private void through(Progress progress, ExecutorService unpacks, ExecutorService plays) throws IOException, InterruptedException, java.util.concurrent.ExecutionException {
        long all = 0, done = 0;
        for (Parts.Part p : parts.all) all += p.size();
        Taking taking = (Taking) recording.taker();
        ArrayDeque<java.util.concurrent.Future<Recording.Unpacked>> unpacked = new ArrayDeque<>();
        ArrayDeque<java.util.concurrent.Future<?>> played = new ArrayDeque<>();
        int asked = 0;
        for (Parts.Part p : parts.all) {
            while (asked < parts.all.size() && unpacked.size() < 3) {
                Parts.Part next = parts.all.get(asked++);
                unpacked.add(unpacks.submit(() -> Recording.unpack(next)));
            }
            if (progress.stop) throw new java.io.InterruptedIOException("not wanted any more");
            taking.unit = new Unit(p, ++taking.number);
            taking.own = new ArrayList<>();
            taking.rows = new ArrayList<>();
            taking.first = true;
            recording.read(unpacked.poll().get());
            recording.world.names();
            Unit u = taking.unit;
            List<WorldLog.Step> own = taking.own;
            List<EntityTick> rows = taking.rows;
            long since = taking.since;
            if (firstTick == null && !recording.players.isEmpty()) firstTick = recording.players.get(0).tick;
            Long first = firstTick;
            played.add(plays.submit(() -> taken(u, own, rows, since, first)));
            if (played.size() > 3) played.poll().get();
            done += p.size();
            progress.done = all == 0 ? 1 : (float) done / all;
        }
        for (java.util.concurrent.Future<?> f : played) f.get();
        while (!pending.isEmpty()) finish(pending.poll(), pending.isEmpty() ? Long.MAX_VALUE : pending.peek().start, firstTick);
        recording.passport();
        recording.finish();
        if (crowd == null) crowd = new Crowd(new Rows(), exact, recording.firstTick());
        crowd.grow(recording.lastTick());
        int lost = 0;
        for (Body b : bodies.values()) {
            if (!b.known()) lost++;
            else if (spoken.contains(b.print)) world = true;
        }
        if (lost > 0) {
            recording.problems.add(lost + " chunks of the world are mentioned but not in the file");
            for (Frames.Frame f : frames.all()) f.state.chunks.values().removeIf(h -> !h.body.known()); // better unknown than wrong
        }
        spoken.clear();
        state = null;
        replay = new Replay(recording, frames);
        through = true;
    }

    private Long firstTick;
    private boolean through;
    /** Bodies that are chunks. */
    private final java.util.Set<Body.Print> spoken = new java.util.HashSet<>();

    private final class Taking implements Recording.Taker {
        private Unit unit;
        private List<WorldLog.Step> own;
        private List<EntityTick> rows;
        private EntityState people = new EntityState();
        private final EntityState inMinute = new EntityState();
        private int number = -1, segment;
        private boolean inMemory, first;
        private long since;

        @Override
        public void part(int version, int segment, boolean minute) {
            this.segment = segment;
            inMemory = minute;
            if (version >= 6) exact = true;
        }

        @Override
        public void world(int type, Buf.In r, List<String> names, int block) {
            recording.world.table(names);
            if (type == Format.BASE) {
                from = r.i32();
            } else if (type == Format.BODY || type == Format.PACKED) {
                Body.Print print = new Body.Print(r.i64(), r.i64());
                int size = r.i32(), way = type == Format.BODY ? Body.DEFLATED : r.u8();
                if (way > Body.PLANES) throw new IllegalStateException("packed in a way that is not known, " + way);
                Body b = mentioned(print);
                if (!b.known()) b.lies(size, way, new Body.Place(source, number, block, r.at, r.end - r.at));
            } else if (segment >= from) {
                WorldLog.Step s = step(type, r, number, block);
                own.add(s);
                unit.start = Math.min(unit.start, s.tick);
                if (type == Format.SKY) recording.skies.add(SkyTick.read(after(s), s.tick));
                if (type == Format.WORLD && !recording.skies.isEmpty()) {
                    SkyTick last = recording.skies.get(recording.skies.size() - 1);
                    last.until = Math.min(last.until, s.tick);
                }
                if (type == Format.CHUNK) {
                    Buf.In in = after(s);
                    in.at += 9;
                    spoken.add(mentioned(new Body.Print(in.i64(), in.i64())).print);
                }
            }
        }

        private Buf.In after(WorldLog.Step s) {
            Buf.In in = s.read();
            in.i64();
            return in;
        }

        @Override
        public void entities(int type, Buf.In r, List<String> names) {
            if (inMemory) {
                inMinute.play(type, r, names, e -> row(e, minute));
                return;
            }
            if (first && type != Format.EVERYBODY) unit.before = people.copy();
            long tick = new Buf.In(r.data, r.at + 8, r.end).i64();
            if (first && type == Format.EVERYBODY) since = tick; // from when nothing about anybody has changed: that can be long ago
            else unit.start = Math.min(unit.start, tick);
            if (first && type == Format.EVERYBODY) {
                List<EntityTick> news = new ArrayList<>(0);
                people.play(type, r, names, e -> row(e, news));
                if (!news.isEmpty()) unit.news = news;
            } else people.play(type, r, names, e -> row(e, rows));
            first = false;
        }

        private void row(EntityTick e, List<EntityTick> to) {
            if (Recording.own(e)) recording.row(e);
            else to.add(e);
        }
    }

    /** By itself: beside it lie others, and nobody could let go of them. */
    private WorldLog.Step step(int type, Buf.In r, int part, int block) {
        WorldLog.Step s = new WorldLog.Step(type, new Buf.In(java.util.Arrays.copyOfRange(r.data, r.at, r.end), 0, r.end - r.at));
        if (type == Format.DIFFERENT && r.end - r.at > LONG) s.lies = new Body.Place(source, part, block, r.at, r.end - r.at);
        return s;
    }

    /** A record of so many bytes is not kept in the copies of the state. */
    private static final int LONG = 200;
    private final Body.Source source = this::packed;

    private final java.util.function.Function<Body.Print, Body> bodyOf = this::body;

    private Body mentioned(Body.Print print) {
        synchronized (bodies) {
            return bodies.computeIfAbsent(print, Body::new);
        }
    }

    /** Of a chunk or of light. While all of it is gone through it can still come: the world before the first segment speaks of chunks in the later ones. */
    private Body body(Body.Print print) {
        if (!through) return mentioned(print);
        Body b = bodies.get(print);
        return b != null && b.known() ? b : null;
    }

    /** Nothing up to here has a later tick. */
    private long reached = Long.MIN_VALUE;

    private void taken(Unit u, List<WorldLog.Step> own, List<EntityTick> rows, long since, Long first) {
        u.ownSteps = own.size();
        u.ownRows = rows.size();
        if (u.start == Long.MAX_VALUE) {
            if (u.news.isEmpty()) return;
            u.start = since;
        }
        u.start = Math.max(u.start, reached);
        for (WorldLog.Step s : own) reached = Math.max(reached, s.tick);
        for (EntityTick e : rows) reached = Math.max(reached, e.tick);
        reached = Math.max(reached, u.start);
        List<WorldLog.Step> stay = new ArrayList<>(own.size());
        List<Integer> moved = new ArrayList<>();
        List<Long> to = new ArrayList<>();
        for (int i = 0; i < own.size(); i++) {
            WorldLog.Step s = own.get(i);
            long tick = early.tick(s);
            if (tick == s.tick) {
                stay.add(s);
                continue;
            }
            Unit there = null;
            if (tick < u.start) for (Unit v : pending) if (there == null || v.start <= tick) there = v;
            s = new WorldLog.Step(s, tick);
            moved.add(i);
            to.add(there == null ? tick : AWAY);
            (there == null ? stay : there.late).add(s);
        }
        u.moved = moved.stream().mapToInt(i -> i).toArray();
        u.to = to.stream().mapToLong(l -> l).toArray();
        steps.put(u, stay);
        this.rows.put(u, rows);
        pending.add(u);
        while (pending.size() > 2) { // light may still come back to one that has just ended
            Unit one = pending.poll();
            if (pending.peek().start + Replay.LOOKS >= u.start) {
                pending.addFirst(one);
                return;
            }
            finish(one, pending.peek().start, first);
        }
    }

    /** Nothing more can come to this one. */
    private void finish(Unit u, long next, Long first) {
        if (!minute.isEmpty()) {
            long low = units.isEmpty() ? Long.MIN_VALUE : u.start;
            u.minute = new ArrayList<>();
            for (EntityTick e : minute) if (e.tick >= low && e.tick < next) u.minute.add(e);
        }
        Loaded l = together(u, steps.remove(u), rows.remove(u));
        u.stepsFrom = stepsInAll;
        u.rowsFrom = rowsInAll;
        stepsInAll += u.steps = l.steps.length;
        rowsInAll += u.rows = l.rows.length;
        units.add(u);
        keep(u, l);
        if (finished++ % every == 0) {
            List<Frames.Frame> all = frames.all();
            all.add(new Frames.Frame(u.stepsFrom, state.still(all.isEmpty() ? null : all.get(all.size() - 1).state)));
            if (all.size() > MOST) {
                for (int i = all.size() / 2; i > 0; i--) all.remove(i * 2 - 1);
                every *= 2;
            }
        }
        for (WorldLog.Step s : l.steps) state.play(s, bodyOf);
        if (crowd == null && first != null && next > first) crowd = new Crowd(new Rows(), exact, first); // it begins with all who are there by then
        if (crowd != null && next != Long.MAX_VALUE) crowd.grow(next - 1);
    }

    private static Loaded together(Unit u, List<WorldLog.Step> steps, List<EntityTick> rows) {
        Loaded l = new Loaded();
        steps.addAll(u.late);
        if (u.moved.length > 0 || !u.late.isEmpty()) steps.sort(Comparator.comparingLong(s -> s.tick));
        l.steps = steps.toArray(new WorldLog.Step[0]);
        List<EntityTick> all = rows;
        if (!u.news.isEmpty() || !u.minute.isEmpty()) {
            all = new ArrayList<>(u.minute);
            all.addAll(u.news);
            all.addAll(rows);
            all.sort(Comparator.comparingLong(e -> e.tick));
        }
        l.rows = all.toArray(new EntityTick[0]);
        l.bytes = (long) l.rows.length * ROW;
        for (WorldLog.Step s : l.steps) l.bytes += STEP + s.in.end;
        return l;
    }

    // ---- a few of them at a time

    /** By when they were last wanted. */
    private final LinkedHashMap<Unit, Boolean> kept = new LinkedHashMap<>(16, 0.75F, true);
    private long room;

    private void keep(Unit u, Loaded l) {
        synchronized (kept) {
            if (u.loaded == null) room += l.bytes;
            u.loaded = l;
            kept.put(u, true);
            for (java.util.Iterator<Unit> old = kept.keySet().iterator(); room > ROOM && kept.size() > 2; ) {
                Unit o = old.next();
                if (o == u) break;
                room -= o.loaded.bytes;
                o.loaded = null;
                old.remove();
            }
        }
    }

    private Loaded loaded(Unit u) {
        synchronized (kept) {
            if (u.loaded != null) {
                kept.get(u);
                return u.loaded;
            }
        }
        synchronized (u) { // somebody may be reading it just now
            synchronized (kept) {
                if (u.loaded != null) return u.loaded;
            }
            Loaded l = read(u);
            keep(u, l);
            return l;
        }
    }

    private Loaded read(Unit u) {
        List<WorldLog.Step> steps = new ArrayList<>(u.ownSteps);
        List<EntityTick> rows = new ArrayList<>(u.ownRows);
        EntityState people = u.before == null ? new EntityState() : u.before.copy();
        boolean[] first = {true, true};
        List<String> names = new ArrayList<>();
        Map<String, String> words = new HashMap<>();
        byte[] data;
        try {
            data = u.part.all();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Recording.blocks(u.part.name, data, new ArrayList<>(), (version, head) -> first[1] = !(head.get("segment") instanceof Number) || ((Number) head.get("segment")).intValue() >= from, true, (at, bytes) -> {
            Buf.In in = new Buf.In(bytes, 0, bytes.length);
            while (in.at < in.end) {
                int type = in.u8(), length = in.i32();
                Buf.In r = new Buf.In(bytes, in.at, in.at + length);
                if (type == Format.NAMES) Recording.names(r, names, words);
                else if (type == Format.ENTITIES || type == Format.GONE || type == Format.EVERYBODY) {
                    people.play(type, r, names, first[0] && type == Format.EVERYBODY ? null : e -> {
                        if (!Recording.own(e)) rows.add(e);
                    });
                    first[0] = false;
                } else if (first[1] && (type > Format.BODY && type < Format.BASE || type >= Format.TILE && type <= Format.DIFFERENT)) steps.add(step(type, r, u.number, at));
                in.at += length;
            }
        });
        if (steps.size() < u.ownSteps || rows.size() < u.ownRows) throw new IllegalStateException(u.part.name + " is not what it was: " + steps.size() + " of " + u.ownSteps + ", " + rows.size() + " of " + u.ownRows);
        List<WorldLog.Step> stay = new ArrayList<>(u.ownSteps + u.late.size());
        for (int i = 0, m = 0; i < u.ownSteps; i++) {
            WorldLog.Step s = steps.get(i);
            if (m < u.moved.length && u.moved[m] == i) {
                long to = u.to[m++];
                if (to == AWAY) continue;
                s = new WorldLog.Step(s, to);
            }
            stay.add(s);
        }
        return together(u, stay, rows.subList(0, u.ownRows));
    }

    private ExecutorService ahead;

    /** Reads the neighbours of one that has just been entered, so that nobody has to wait for them. */
    private void around(int i) {
        if (!through) return;
        for (int n : new int[]{i + 1, i - 1}) {
            if (n < 0 || n >= units.size()) continue;
            Unit u = units.get(n);
            synchronized (kept) {
                if (u.loaded != null) continue;
            }
            if (ahead == null) ahead = one("Blackbox reads ahead");
            ahead.execute(() -> {
                if (!closed && Math.abs(n - lastUnit) <= 1) try {
                    loaded(u);
                } catch (RuntimeException e) { // whoever comes to it will be told
                }
            });
        }
    }

    private volatile boolean closed;
    private volatile int lastUnit = -1;

    private Loaded enter(int i) {
        Loaded l = loaded(units.get(i));
        if (i != lastUnit) {
            lastUnit = i;
            around(i);
        }
        return l;
    }

    /** The last one for which this holds. They are in order. */
    private int last(java.util.function.Predicate<Unit> is) {
        int low = 0, high = units.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (is.test(units.get(mid))) low = mid + 1;
            else high = mid;
        }
        return low - 1;
    }

    /** All steps of the recording one behind the other. */
    private final class Steps extends AbstractList<WorldLog.Step> implements Frames.Timed {
        private Unit now;
        private Loaded there;

        @Override
        public int size() {
            return stepsInAll;
        }

        @Override
        public WorldLog.Step get(int i) {
            if (now == null || i < now.stepsFrom || i >= now.stepsFrom + now.steps) {
                int n = last(u -> u.stepsFrom <= i); // the last one of them has steps, those before it can be empty
                now = units.get(n);
                there = enter(n);
            }
            return there.steps[i - now.stepsFrom];
        }

        @Override
        public int until(long tick) {
            int n = last(u -> u.start <= tick);
            if (n < 0) return 0;
            Unit u = units.get(n);
            if (n + 1 < units.size() && tick == units.get(n + 1).start - 1 || n + 1 == units.size() && tick >= recording.lastTick()) return u.stepsFrom + u.steps;
            WorldLog.Step[] steps = enter(n).steps;
            int low = 0, high = steps.length;
            while (low < high) {
                int mid = (low + high) >>> 1;
                if (steps[mid].tick <= tick) low = mid + 1;
                else high = mid;
            }
            return u.stepsFrom + low;
        }
    }

    /** All rows, as far as they are known. */
    private final class Rows extends AbstractList<EntityTick> implements Crowd.Late {
        private Unit now;
        private Loaded there;

        @Override
        public int size() {
            return rowsInAll;
        }

        @Override
        public EntityTick get(int i) {
            if (now == null || i < now.rowsFrom || i >= now.rowsFrom + now.rows) {
                int n = last(u -> u.rowsFrom <= i);
                now = units.get(n);
                there = enter(n);
            }
            return there.rows[i - now.rowsFrom];
        }

        /** After {@link #get} of the same one. */
        @Override
        public long since(int i) {
            return now.rowsFrom == 0 ? Long.MIN_VALUE : now.start; // those of the first are from before the recording
        }
    }

    // ---- chunks and light, one by one

    private final LinkedHashMap<Long, byte[]> blocks = new LinkedHashMap<>(16, 0.75F, true);
    private long blockBytes;

    private byte[] packed(Body.Place b) {
        byte[] bytes;
        synchronized (blocks) {
            long key = (long) b.part << 32 | b.block;
            bytes = blocks.get(key);
            if (bytes == null) {
                try {
                    bytes = Recording.unpack(parts.all.get(b.part).block(b.block));
                } catch (IOException | java.util.zip.DataFormatException e) {
                    throw new IllegalStateException("a chunk that was in the file cannot be read any more", e);
                }
                blocks.put(key, bytes);
                blockBytes += bytes.length;
                for (java.util.Iterator<byte[]> old = blocks.values().iterator(); blockBytes > BLOCKS && blocks.size() > 1; ) {
                    blockBytes -= old.next().length;
                    old.remove();
                }
            }
        }
        return java.util.Arrays.copyOfRange(bytes, b.at, b.at + b.length);
    }

    // ---- what became of single blocks

    /** Those that changed in this tick, but for what a new chunk was decorated with. */
    public List<BlockChange> changes(long tick) {
        List<BlockChange> all = Collections.emptyList();
        for (int n = last(u -> u.start < tick); n < units.size() && (n < 0 || units.get(n).start <= tick); n++) { // a tick can be in two of them
            if (n < 0) continue;
            Loaded l = enter(n);
            if (l.changes == null) l.changes = work(units.get(n), l);
            List<BlockChange> now = l.changes.get(tick);
            if (now == null) continue;
            if (all.isEmpty()) all = now;
            else (all = new ArrayList<>(all)).addAll(now);
        }
        return all;
    }

    private Map<Long, List<BlockChange>> work(Unit unit, Loaded l) {
        Map<Long, List<BlockChange>> all = new HashMap<>();
        Frames.Frame f = frames.before(unit.stepsFrom);
        WorldState state = f == null ? new WorldState() : f.state.copy(true);
        for (int i = f == null ? 0 : f.step; i < unit.stepsFrom; i++) frames.play(i, state);
        Map<Long, Blocks> open = new LongMap<>();
        for (WorldLog.Step s : l.steps) {
            if (s.type != Format.BLOCKS && s.type != Format.DIFFERENT) {
                state.play(s, bodyOf);
                if (s.type == Format.WORLD) open.clear();
                if (s.type != Format.CHUNK && s.type != Format.FORGET) continue;
                Buf.In in = s.read();
                in.i64();
                open.remove(Blocks.key(in.i32(), in.i32()));
                continue;
            }
            Buf.In in = s.read();
            in.i64();
            recording.world.changes(s, in, state, open, (x, y, z, how) -> !"decorated".equals(how), c -> all.computeIfAbsent(c.tick, t -> new ArrayList<>(2)).add(c));
        }
        return all;
    }

    /** How much of the file is in memory now, in bytes, but for what happened and the player. */
    long inMemory() {
        synchronized (kept) {
            return room + blockBytes;
        }
    }

    @Override
    public void close() throws IOException {
        closed = true;
        if (ahead != null) ahead.shutdownNow();
        parts.close();
    }
}
