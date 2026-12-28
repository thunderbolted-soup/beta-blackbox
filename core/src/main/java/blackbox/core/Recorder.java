package blackbox.core;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The game thread's side: copies numbers into a buffer and hands it over once per tick. Everything slower happens in
 * {@link Writer}. Any failure in here switches recording off and lets the game go on.
 *
 * <p>Here is decided what becomes of an event: the disk, the last minute in memory, or neither. ERROR, WARN and
 * {@link Event#vital} ones always go to the disk and pull the events that led to them after themselves, whatever the
 * levels say and however far behind the disk is.
 */
public final class Recorder {
    /**
     * Bytes that wait for the disk. Over the first limit DEBUG and TRACE are lost, over the second everything but what
     * must not be, over the third that too: the game would run out of memory. Tests lower them.
     */
    static int lightLimit = 4 << 20, heavyLimit = 8 << 20, lastLimit = 64 << 20;
    static final int MEMORY_TICKS = 60 * 20;
    private static final long LONGEST_WAIT = 60 * 20, GAP_EVERY = 200;
    /** Events that can still be needed as a cause. DEBUG ones apart, or a flood of them would push the others out. */
    private static final int RECENT = 1 << 13;

    private final Names names = new Names();
    private final Writer writer;
    private final Consumer<Throwable> onFailure;
    private volatile Settings settings;
    private volatile boolean failed;

    private Buf current = new Buf(16 << 10);
    private long tick, nextEvent = 1, saveAt = -1, askedAt;
    private int frame;
    private String saveReason;
    private boolean faultNext, holding;

    private final Event[] recent = new Event[RECENT], recentDetail = new Event[RECENT];
    /** DEBUG events of the world, one for every block that a machine or water changes: they would push the others out too. */
    private final Event[] recentWorld = new Event[RECENT];
    private final ArrayDeque<Event> toKeep = new ArrayDeque<>();
    /** Numbers given to events that are still going on; those of them that something vital already refers to. */
    private final Set<Long> open = new HashSet<>(), awaited = new HashSet<>();
    /** Changes of blocks that are not over yet, and that something on the disk refers to. */
    private final Set<Long> awaitedChanges = new HashSet<>();

    // what the slow disk has cost since the last "gap" event
    private long lostSince = -1, lostRows, lostFrames, lostEntities, lostBlocks, lostEvents, lostDetail, lostFirst, lostLast;

    private long demoSince = -1;
    private int gaps;
    private long lostInAll;

    // cost of recording on the game thread
    private long spentNanos, spentTicks;

    public Recorder(Path dir, Map<String, Object> passport, Settings settings, Consumer<Throwable> onFailure) {
        this.settings = settings;
        this.onFailure = onFailure;
        this.writer = new Writer(dir, passport, names, settings, this::fail);
        this.writer.start();
    }

    public void settings(Settings settings) {
        boolean tell = !settings.levels.equals(this.settings.levels);
        if (!settings.recording) stopDemo(); // a demo of nothing would still say that it goes on
        this.settings = settings;
        writer.settings = settings;
        if (tell) tellLevels();
    }

    public Settings settings() {
        return settings;
    }

    /** The levels are in the file, so that "it did not happen" can be told from "it was not asked for". */
    public void tellLevels() {
        Event e = new Event(Level.INFO, "system", "levels", "recorder");
        settings.levels.describe().forEach(e::with);
        e.vital = true;
        event(e);
    }

    public boolean active() {
        return !failed && settings.recording;
    }

    public boolean failed() {
        return failed;
    }

    public long tick() {
        return tick;
    }

    public int frame() {
        return frame;
    }

    /** Called with how long the hooks of one tick took, so that the price is always known. */
    public void spent(long nanos) {
        spentNanos += nanos;
        spentTicks++;
    }

    public double averageMicros() {
        return spentTicks == 0 ? 0 : spentNanos / 1000.0 / spentTicks;
    }

    /** The same for the thread that compresses and writes: it takes a core from nobody but the background threads. */
    public double writerMicros() {
        return java.lang.management.ManagementFactory.getThreadMXBean().getThreadCpuTime(writer.getId()) / 1000.0 / Math.max(1, tick);
    }

    // ---- how far behind the disk is

    /** Bytes that are not written yet. */
    public long behind() {
        return writer.waiting.get() + current.size;
    }

    private void lost(Event e) {
        if (lostSince < 0) lostSince = tick;
        if (e == null) return;
        if (lostFirst == 0) lostFirst = e.id;
        lostLast = e.id;
        if (e.level.compareTo(Level.DEBUG) >= 0) lostDetail++;
        else lostEvents++;
    }

    /** How often the disk was too slow since the game started. */
    public int gaps() {
        return gaps;
    }

    /** How much was lost by that: rows and events. */
    public long lostInAll() {
        return lostInAll;
    }

    /** Says what was lost: once the disk has caught up, or every ten seconds until then. */
    private void tellGap(boolean now) {
        if (lostSince < 0 || !now && behind() > lightLimit / 2 && tick - lostSince < GAP_EVERY) return;
        Event e = new Event(Level.WARN, "system", "gap", "recorder").with("from", lostSince).with("to", tick)
                .with("ticks", lostRows).with("frames", lostFrames).with("entities", lostEntities).with("blocks", lostBlocks).with("events", lostEvents).with("detail", lostDetail);
        if (hungry) e.with("why", "memory");
        hungry = false;
        if (lostFirst != 0) e.with("first", "e" + lostFirst).with("last", "e" + lostLast);
        gaps++;
        lostInAll += lostRows + lostFrames + lostEntities + lostBlocks + lostEvents + lostDetail;
        lostSince = -1;
        lostRows = lostFrames = lostEntities = lostBlocks = lostEvents = lostDetail = lostFirst = lostLast = 0;
        event(e);
    }

    // ---- demos

    /** From now on nothing is forgotten, until {@link #stopDemo}. False when it did not begin. */
    public boolean startDemo() {
        if (!active() || demoSince >= 0) return false;
        publish(0);
        if (current.size > 0 || !writer.accept(new Writer.Demo(true, tick), 0)) return false; // the disk is far behind
        demoSince = tick;
        tellDemo("start");
        return true;
    }

    /** Everything since the start becomes a recording that is never deleted. */
    public void stopDemo() {
        if (!active() || demoSince < 0) return;
        tellDemo("stop");
        publish(2000);
        demoSince = -1;
        writer.accept(new Writer.Demo(false, tick), 2000);
    }

    private void tellDemo(String what) {
        Event e = new Event(Level.INFO, "system", "demo", "recorder").with("what", what).with("ticks", tick - demoSince);
        e.vital = true;
        event(e);
    }

    /** How many ticks the demo is long, or -1 while there is none. */
    public long demoTicks() {
        return demoSince < 0 || !active() ? -1 : tick - demoSince;
    }

    // ---- rows

    public void frame(FrameTick f) {
        if (!active()) return;
        try {
            f.frame = ++frame;
            if (behind() > heavyLimit) {
                lost(null);
                lostFrames++;
                return;
            }
            current.begin(Format.FRAME);
            current.i32(f.frame);
            current.i64(f.nanos);
            current.u8(f.ticks);
            current.f32(f.partial);
            current.bool(f.active);
            current.i32(names.quick(f.screen));
            current.end();
        } catch (Throwable t) {
            fail(t);
        }
    }

    private DrawnFrame drawn;

    /** What the renderer did in the last {@link #frame}. Written when it is not what it did before, and once in a while all the same: the beginning is forgotten. */
    public void drawn(DrawnFrame d) {
        if (!active() || behind() > lightLimit) return;
        d.frame = frame;
        if (d.sameAs(drawn) && frame - drawn.frame < 1000) return;
        d.write(current);
        drawn = d.copy();
    }

    /** A small picture for the last minute, bytes as in {@link #screenshot}. */
    public void smallPicture(byte[] bgra, int width, int height, long tick) {
        if (active() && behind() <= lightLimit) writer.accept(new Writer.Small(new Writer.Shot(bgra, width, height, tick, "")), 0);
    }

    public void beginTick() {
        if (!active()) return;
        tick++;
        inTick = true;
        Event noticed = tick >= tellAgain ? writer.noticed.poll() : null;
        if (noticed != null) {
            event(noticed);
            tellAgain = tick + 20; // a broken place breaks again and again
        }
        open.clear(); // what was open in the last tick and never recorded will not be
        awaited.clear();
        awaitedChanges.clear();
    }

    public void player(PlayerTick p) {
        if (!active()) return;
        try {
            if (faultNext) throw new IllegalStateException("fault injected by a test");
            p.tick = tick;
            p.frame = frame;
            if (behind() > heavyLimit) {
                lost(null);
                lostRows++;
            } else p.write(current);
        } catch (Throwable t) {
            fail(t);
        }
    }

    /** Every entity is written whole this often, so that the rows after a cut or a loss are of use again soon. */
    static final int WHOLE_EVERY = 100, WHOLE_EVERY_IN_MEMORY = 20;
    private int entityEpoch, entityType;
    /** The rows of this tick; events come in between. */
    private final Buf people = new Buf(16 << 10);
    private boolean entityRows, everybody = true;
    /** Those that are there, and in the same order what was last written about them. */
    private final java.util.ArrayList<EntityTick.Track> there = new java.util.ArrayList<>();
    private final EntityTick.Lasts lasts = new EntityTick.Lasts();

    /** Nothing written before is of use: everybody anew. */
    private void entitiesAnew() {
        entityEpoch++;
        everybody = true;
        for (int i = 0; i < there.size(); i++) {
            there.get(i).listed = false;
            lasts.forget(i);
        }
        there.clear();
    }

    /** Starts the rows of all entities for this tick. False: nobody wants them now. */
    public boolean beginEntities() {
        if (!active()) return false;
        Levels levels = settings.levels;
        boolean disk = levels.disk(Category.ENTITY).compareTo(Level.INFO) >= 0;
        if (!disk && levels.memory(Category.ENTITY).compareTo(Level.DEBUG) < 0) {
            nobody();
            return false;
        }
        int type = disk ? 0 : Format.MEMORY;
        if (type != entityType) entitiesAnew(); // the rows before are in another file
        entityType = type;
        if (behind() > lightLimit) {
            lost(null);
            lostEntities++;
            entitiesAnew();
            return false;
        }
        entityRows = everybody;
        people.clear();
        people.begin(type | (everybody ? Format.EVERYBODY : Format.ENTITIES));
        people.i64(0);
        people.i64(tick);
        return true;
    }

    /** Nothing is known of the entities from here on: the reader must not think that they stand still. */
    public void nobody() {
        if (!active() || everybody) return;
        entitiesAnew();
        people.clear();
        people.begin(entityType | Format.EVERYBODY);
        people.i64(0);
        people.i64(tick);
        people.end();
        current.bytes(people.data, 0, people.size);
    }

    /** @param kind the name of the entity without its number, as {@link #name} gave it */
    public void entity(EntityTick.Track track, int kind, EntityTick now) {
        now.tick = tick;
        track.seen = tick;
        if (!track.listed) {
            track.listed = true;
            track.epoch = -1;
            track.slot = there.size();
            there.add(track);
            lasts.room(there.size());
        }
        boolean whole = track.epoch != entityEpoch || (tick + now.id) % (entityType == 0 ? WHOLE_EVERY : WHOLE_EVERY_IN_MEMORY) == 0;
        int mask = whole ? 0 : lasts.mask(now, track.slot);
        if (!whole && mask == 0) return;
        if (everybody) people.varint(0);
        if (whole) now.writeWhole(people, kind);
        else lasts.write(people, now, kind, track.slot, mask);
        lasts.put(now, track.slot);
        track.epoch = entityEpoch;
        entityRows = true;
    }

    public void endEntities() {
        if (entityRows) {
            people.end();
            current.bytes(people.data, 0, people.size);
        }
        everybody = false;
        boolean gone = false;
        for (int i = there.size() - 1; i >= 0; i--) {
            EntityTick.Track t = there.get(i);
            if (t.seen == tick) continue;
            if (!gone) {
                current.begin(entityType | Format.GONE);
                current.i64(0);
                current.i64(tick);
                gone = true;
            }
            current.varint(lasts.id[i]);
            t.listed = false;
            int end = there.size() - 1;
            EntityTick.Track last = there.remove(end);
            if (last != t) {
                there.set(i, last);
                last.slot = i;
                lasts.move(end, i);
            }
            lasts.forget(end);
        }
        if (gone) current.end();
    }

    /** The number of a name that comes back often. Only for names there are few of: they are never forgotten. */
    public int name(String name) {
        return names.id(name);
    }

    // ---- the world, docs/adr/0016

    private final Buf world = new Buf(4 << 10);
    private final BlockRows rows = new BlockRows(world);
    private final ArrayDeque<ChunkCopy> copies = new ArrayDeque<>();
    private boolean inTick;
    private long tellAgain;

    /** What happens between two ticks belongs to the next one: at the end of the last it had not happened. */
    private long worldTick() {
        return inTick ? tick : tick + 1;
    }

    /** The number of a state of blocks, for {@link #block} and {@link ChunkCopy#state}. Air without any is 0. */
    public int state(String name) {
        return names.id(name) + 1;
    }

    /** Another world, or the recording goes on after a pause: nothing is known of it from here on. */
    public void worldBegins(int dimension, Long seed) {
        if (!active()) return;
        rows.end();
        WorldState.world(world, worldTick(), dimension, seed);
        sky = null;
    }

    void worldBegins(int dimension) {
        worldBegins(dimension, null);
    }

    /** The last row, and the time of the tick before. */
    private SkyTick sky;
    private long skyTime, skyTick = -1;

    /** The hour and the weather at the end of this tick; written when they do not go on as they did. It is kept if it is. */
    public void sky(SkyTick now) {
        if (!active()) return;
        now.tick = tick;
        now.step = skyTick == tick - 1 && now.time == skyTime ? 0 : 1; // it stands still, or it goes on; after a night's sleep too
        skyTime = now.time;
        skyTick = tick;
        if (sky != null && sky.goesOnTo(now)) return;
        rows.end();
        now.write(world);
        sky = now.at(tick);
    }

    /**
     * A block is different now. False when the disk is too far behind to take it: then nothing more may be said of the
     * chunk until it is copied again, {@link #forgetChunk}.
     */
    public boolean block(int x, int y, int z, int state, int meta, int how, long cause) {
        if (!active()) return true;
        if (behind() + world.size > heavyLimit) {
            lost(null);
            lostBlocks++;
            return false;
        }
        rows.add(worldTick(), x, y, z, state, meta, how, cause);
        return true;
    }

    public void forgetChunk(int x, int z) {
        if (!active()) return;
        rows.end();
        world.begin(Format.FORGET);
        world.i64(worldTick());
        world.i32(x);
        world.i32(z);
        world.end();
    }

    /**
     * What is in a block from this tick on: everything ({@code nbt} is not null), only its numbers, or nothing any more
     * ({@code clocks} is null). Belongs to its chunk and is forgotten with it.
     *
     * @param clocks names from {@link #name}; steps is what each value changes by in a tick
     */
    public void tile(int x, int y, int z, int type, String holds, String nbt, int[] clocks, long[] values, byte[] steps) {
        if (!active()) return;
        rows.end();
        new Tile(worldTick(), x, y, z, type, holds, nbt, clocks, values, steps).write(world, clocks == null ? Tile.GONE : nbt == null ? Tile.CLOCKS : Tile.WHOLE);
    }

    /** Copies can wait: none are taken while the disk is behind. */
    public boolean roomForCopies() {
        return active() && behind() < lightLimit / 2 && writer.roomForMany();
    }

    /** Light is small, and it gets old: it waits only when much more is not written yet. */
    public boolean roomForLight() {
        return active() && behind() < lightLimit && writer.roomForMany();
    }

    /** An old copy to be filled and given to {@link #chunk}. */
    public ChunkCopy copy() {
        return writer.spareCopy();
    }

    /** How the chunk is at the end of this tick. */
    public void chunk(ChunkCopy copy) {
        copy.tick = tick;
        copies.add(copy);
    }

    private final ArrayDeque<LightCopy> lights = new ArrayDeque<>();

    /** An old one to be filled and given to {@link #light(LightCopy)}. */
    public LightCopy lightCopy() {
        return writer.spareLight();
    }

    /** The light of a chunk at the end of this tick, all of it or some. After {@link #chunk} when both are new. */
    public void light(LightCopy copy) {
        copy.tick = tick;
        lights.add(copy);
    }

    /** False: the last copies did not get to the writer, and their chunks have to be forgotten and copied again. */
    public boolean copiesTaken() {
        boolean all = copies.isEmpty() && lights.isEmpty() && !begunAgain;
        begunAgain = false;
        while (!copies.isEmpty()) writer.spare(copies.poll());
        while (!lights.isEmpty()) writer.spare(lights.poll());
        return all;
    }

    private void worldToDisk() {
        rows.end();
        if (world.size == 0) return;
        current.bytes(world.data, 0, world.size);
        world.clear();
    }

    // ---- events

    /** Takes a number for an event that is written later, so that what happens inside it can refer to it. */
    public long reserve() {
        if (!active()) return 0;
        open.add(nextEvent);
        return nextEvent++;
    }

    /** The number the next event will get: whether anything was recorded since then. */
    public long next() {
        return nextEvent;
    }

    /**
     * Returns the number of the event, or 0 when nothing is being recorded. There is a number even when the levels leave
     * the event out: it can be somebody's cause later. The event must not be changed after this.
     */
    public long event(Event e) {
        if (!active()) return 0;
        int start = current.size;
        try {
            if (e.id == 0) e.id = nextEvent++;
            else open.remove(e.id);
            e.tick = tick;
            e.frame = frame;
            boolean detail = e.level.compareTo(Level.DEBUG) >= 0;
            Category c = Category.of(e.category);
            if (e.level != Level.TRACE) (!detail ? recent : c == Category.WORLD ? recentWorld : recentDetail)[(int) e.id & RECENT - 1] = e;
            if (e.level.compareTo(Level.WARN) <= 0 || e.vital || !awaited.isEmpty() && awaited.remove(e.id)) {
                keep(e);
                return e.id;
            }
            Levels levels = settings.levels;
            boolean disk = e.level.compareTo(levels.disk(c)) <= 0;
            if (!disk && e.level.compareTo(levels.memory(c)) > 0) return e.id;
            long behind = behind();
            if (behind > (detail ? lightLimit : heavyLimit)) {
                lost(e);
                return e.id;
            }
            boolean states = e.hasStates(), room = behind <= lightLimit;
            boolean statesToDisk = !states || room && levels.disk(Category.CAUSE).compareTo(Level.DEBUG) >= 0;
            boolean statesToMemory = states && room && levels.collected(Category.CAUSE).compareTo(Level.DEBUG) >= 0;
            if (disk) {
                e.write(current, names, Format.EVENT, statesToDisk);
                if (!statesToDisk && statesToMemory) e.writeStates(current, names, Format.LINKS | Format.MEMORY);
                e.onDisk = statesToDisk ? Event.WHOLE : Event.WITHOUT_STATES;
                if (!detail) changesBefore(e);
            } else {
                e.write(current, names, Format.EVENT | Format.MEMORY, !states || statesToMemory);
                if (!awaitedChanges.isEmpty() && awaitedChanges.remove(e.id)) change(e);
            }
            return e.id;
        } catch (Throwable t) {
            current.rollback(start);
            fail(t);
            return 0;
        }
    }

    private Event recent(long id) {
        Event e = recent[(int) id & RECENT - 1];
        if (e != null && e.id == id) return e;
        e = recentDetail[(int) id & RECENT - 1];
        if (e != null && e.id == id) return e;
        e = recentWorld[(int) id & RECENT - 1];
        return e != null && e.id == id ? e : null;
    }

    private final ArrayDeque<Event> changes = new ArrayDeque<>();

    /**
     * An event on the disk came of a change of a block, that one of another, and so on: all of them go to the disk too, or
     * after a minute nobody could tell from which lever the piston moved. Each passes here once.
     */
    private void changesBefore(Event e) {
        for (int i = 0; i < e.links.size(); i++) {
            Link l = e.links.get(i);
            if (l.event <= 0 || l.kind == Link.Kind.STATE) continue;
            Event cause = recentWorld[(int) l.event & RECENT - 1];
            if (cause != null && cause.id == l.event) change(cause);
            else if (open.contains(l.event)) awaitedChanges.add(l.event);
        }
    }

    private void change(Event last) {
        changes.push(last);
        while (!changes.isEmpty()) {
            Event e = changes.pop();
            if (e.onDisk != Event.NOWHERE) continue;
            e.write(current, names, Format.LATE, true);
            e.onDisk = Event.WHOLE;
            for (Link l : e.links) {
                if (l.event <= 0) continue;
                Event cause = recentWorld[(int) l.event & RECENT - 1];
                if (cause != null && cause.id == l.event) changes.push(cause);
                else if (open.contains(l.event)) awaitedChanges.add(l.event);
            }
        }
    }

    /** Puts the event on the disk whole, and everything that led to it. Each event passes here once, so it stays cheap. */
    private void keep(Event root) {
        toKeep.clear();
        toKeep.push(root);
        while (!toKeep.isEmpty()) {
            Event e = toKeep.pop();
            if (e.kept) continue;
            if (behind() > lastLimit && !root.name.equals("gap")) {
                lost(e);
                continue;
            }
            e.kept = true;
            if (e.onDisk == Event.NOWHERE) e.write(current, names, e == root ? Format.EVENT : Format.LATE, true);
            else if (e.onDisk == Event.WITHOUT_STATES) e.writeStates(current, names, Format.LINKS);
            e.onDisk = Event.WHOLE;
            for (Link l : e.links) {
                if (l.event <= 0) continue;
                Event cause = recent(l.event);
                if (cause != null) toKeep.push(cause);
                else if (open.contains(l.event)) awaited.add(l.event);
            }
        }
    }

    // ---- handing over

    public void endTick() {
        if (!active()) return;
        try {
            if (writer.anew) beginAgain();
            tellGap(false);
            worldToDisk();
            publish(0);
            // only behind the changes of this tick, or they would be played over the copy
            while (!copies.isEmpty() && current.size == 0 && writer.accept(copies.peek(), 0)) copies.poll();
            while (!lights.isEmpty() && copies.isEmpty() && current.size == 0 && writer.accept(lights.peek(), 0)) lights.poll();
            inTick = false;
            if (saveAt >= 0 && tick >= saveAt && (!holding || tick >= saveAt + 20)) flushSave(0);
        } catch (Throwable t) {
            fail(t);
        }
    }

    private boolean begunAgain, hungry;

    /** There was no memory, and the writer has thrown everything away since. Now it can be tried again. */
    private void beginAgain() {
        long from = writer.starvedFrom;
        writer.anew = false;
        if (!writer.accept(Writer.RESUME, 0)) {
            writer.anew = true;
            return;
        }
        writer.starvedFrom = -1;
        current.clear();
        rows.end();
        world.clear();
        entitiesAnew();
        begunAgain = hungry = true;
        if (lostSince < 0 || from < lostSince) lostSince = from;
        lostRows += tick - from + 1;
        for (Event[] some : new Event[][]{recent, recentDetail, recentWorld}) {
            for (Event e : some) {
                if (e == null || e.tick < from) continue;
                e.onDisk = Event.NOWHERE; // it was, on its way
                e.kept = false;
            }
        }
    }

    /** Somebody who records had no memory for it. The writer lets go of what it has, and everything begins again behind a hole. */
    public void starved() {
        writer.starveAsked = true;
    }

    /** Between ticks, when there may be none for long: in a menu or on pause. */
    public void flush() {
        if (!active()) return;
        try {
            publish(0);
            if (due && saveAt >= 0 && current.size == 0) flushSave(0);
        } catch (Throwable t) {
            fail(t);
        }
    }

    /** The world of the save that is asked for is closed: it waits for no tick. */
    private boolean due;

    private void publish(long wait) {
        if (current.size == 0 || !writer.accept(current, wait)) return; // a full queue: keep collecting, try next tick
        current = writer.spare();
    }

    /**
     * Saves the black box once {@link Settings#afterSeconds} have passed. A request made meanwhile joins the first and
     * puts the save off, but not further than {@link #LONGEST_WAIT} ticks from the first.
     */
    public void requestSave(String reason) {
        if (!active()) return;
        long wait = settings.afterSeconds * 20L;
        if (saveAt < 0) {
            askedAt = tick;
            writer.accept(new Writer.Pin(tick - MEMORY_TICKS), 0);
        }
        saveAt = Math.min(tick + wait, askedAt + Math.max(wait, LONGEST_WAIT));
        if (saveReason == null) {
            saveReason = reason;
        } else if (!("+" + saveReason + "+").contains("+" + reason + "+")) {
            saveReason += "+" + reason;
        }
    }

    /** There may be no next tick: the game is crashing. */
    public void saveNow(String reason) {
        requestSave(reason);
        worldClosed();
    }

    public boolean savePending() {
        return saveAt >= 0;
    }

    /** A screenshot for the moment is on its way: the save waits for it, but not longer than a second. */
    public void hold(boolean holding) {
        this.holding = holding;
    }

    private void flushSave(long wait) {
        if (writer.accept(new Writer.Save(saveReason, tick), wait)) {
            due = false;
            saveAt = -1;
            saveReason = null;
        }
    }

    /** The world is closing: whatever waits for more ticks will not get them. */
    public void worldClosed() {
        if (!active()) return;
        try {
            tellGap(true);
            entitiesAnew(); // the list holds them, and they hold the world
            worldToDisk();
            publish(2000);
            if (saveAt >= 0) {
                saveAt = tick;
                due = true; // if there is no room now, there may be in the menu
                if (current.size == 0) flushSave(2000);
            }
        } catch (Throwable t) {
            fail(t);
        }
    }

    /**
     * A picture for the next moment, taken for this reason at this tick. Four bytes a pixel, blue first, bottom row
     * first, as OpenGL gives them fastest. The array belongs to the writer from now on. Pictures are big:
     * none are taken while the disk is behind.
     */
    public void screenshot(byte[] bgra, int width, int height, long tick, String reason) {
        if (active() && behind() <= lightLimit) writer.accept(new Writer.Shot(bgra, width, height, tick, reason), 0);
    }

    /** What is on the disk, counted now and then. Never null. */
    public Usage usage() {
        return writer.usage;
    }

    /** How much of the game the black box holds, in milliseconds played. */
    public long boxMillis() {
        long from = writer.usage.from;
        return from < 0 ? 0 : Math.min(writer.played - from, settings.keepMillis);
    }

    /** Marks a moment so that it is never deleted for want of space, or takes the mark away. */
    public void keep(String moment, boolean keep) {
        writer.accept(new Writer.Keep(moment, keep), 0);
    }

    /** Path of the last saved moment, or null. Cleared by the call. */
    public String takeSaved() {
        return writer.saved.getAndSet(null);
    }

    /** What went wrong on the disk without stopping the recording, or null. Cleared by the call. */
    public String takeTrouble() {
        return writer.troubles.poll();
    }

    public void close() {
        close(10_000);
    }

    /** @param wait how long to wait for the disk here; the writer goes on even so, see {@link Writer#close} */
    public void close(long wait) {
        stopDemo();
        worldClosed();
        List<Object> rest = new ArrayList<>(); // what a slow disk left no room for
        if (active()) {
            if (current.size > 0) rest.add(current);
            if (saveAt >= 0) rest.add(new Writer.Save(saveReason, tick));
            current = writer.spare();
            saveAt = -1;
        }
        writer.close(rest, wait);
    }

    /** Tests only: makes the next tick fail inside the recorder. */
    public void injectFault() {
        faultNext = true;
    }

    private void fail(Throwable t) {
        if (failed) return;
        if (t instanceof OutOfMemoryError) { // it is the game that needs it all; this passes
            starved();
            return;
        }
        failed = true;
        try {
            onFailure.accept(t);
        } catch (Throwable ignored) {
        }
    }
}
