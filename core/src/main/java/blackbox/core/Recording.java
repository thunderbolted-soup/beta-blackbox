package blackbox.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.CRC32;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Everything read back from a .bbx file or from a live session folder. Damage is reported, not thrown. */
public final class Recording {
    public Map<String, Object> manifest;
    public Map<String, Object> passport;
    /** How detailed it is, as the last segment has it; null in files older than the levels. */
    public Map<String, Object> levels;
    public final List<PlayerTick> players = new ArrayList<>();
    public final List<FrameTick> frames = new ArrayList<>();
    /** What was drawn, a row when it is different from the frame before. */
    public final List<DrawnFrame> drawn = new ArrayList<>();
    /** Everybody but the player, by tick. */
    public final List<EntityTick> entities = new ArrayList<>();
    public final List<PlayerLook> looks = new ArrayList<>();
    /** Every block that changed, from the first copy of its chunk on. */
    public final List<BlockChange> blocks = new ArrayList<>();
    /** When the recording began to follow a chunk, copied it again or let go of it. */
    public final List<ChunkRow> chunks = new ArrayList<>();
    /** What was in chests, furnaces, signs and the like. */
    public final List<BlockContent> contents = new ArrayList<>();
    /** When the hour or the weather went another way than before. */
    public final List<SkyTick> skies = new ArrayList<>();
    /** When the light of a chunk was found different. */
    public final List<LightRow> lights = new ArrayList<>();
    public final WorldLog world = new WorldLog(this);
    public final List<Event> events = new ArrayList<>();
    public final List<String> problems = new ArrayList<>();
    public final List<String> screens = new ArrayList<>();
    public int segments;

    /** The last minute in detail lies beside the segments under this name. */
    static final String MINUTE = "memory.bbs";
    /** The world as it was before the first segment. */
    static final String BASE = "base.bbs";
    /** A name that has been lost with a damaged block; its number follows. */
    static final String LOST = "?";
    static final String LOG = "events.log", MANIFEST = "manifest.json";
    private final List<Object[]> laterLinks = new ArrayList<>(); // event, links
    private long firstWritten = Long.MAX_VALUE;
    Want want = Want.ALL;
    /** How many there are, wanted or not. */
    public long framesInAll, entitiesInAll, blocksInAll;
    /** The last rows before those that are wanted: they still hold there. */
    private final Map<Integer, EntityTick> before = new java.util.HashMap<>();
    /** Of the segments, and of the minute from memory. */
    private final EntityState onDisk = new EntityState(), inMemory = new EntityState();
    private boolean exactEntities;

    /** Takes the world and the rows of entities, when all of them at once would be too much: then they are not kept here. */
    interface Taker {
        /** Another part begins. */
        void part(int version, int segment, boolean minute);

        /** @param block where the block begins in the part. @param r stands behind the length of the record */
        void world(int type, Buf.In r, List<String> names, int block);

        void entities(int type, Buf.In r, List<String> names);
    }

    private final Taker taker;

    private Recording() {
        this(null);
    }

    Recording(Taker taker) {
        this.taker = taker;
        if (taker != null) want = Want.events(false);
    }

    Taker taker() {
        return taker;
    }

    public static Recording open(Path path) throws IOException {
        return open(path, Want.ALL);
    }

    public static Recording open(Path path, Want want) throws IOException {
        Recording r = new Recording();
        r.want = want;
        try (Parts parts = Parts.of(path, r)) {
            for (Parts.Part p : parts.all) r.read(p);
        }
        r.passport();
        r.finish();
        return r;
    }

    void read(Parts.Part p) {
        read(unpack(p));
    }

    /** A part with its blocks unpacked, which somebody else can do in the meantime. */
    static final class Unpacked {
        private String name;
        private final List<String> problems = new ArrayList<>();
        private int version;
        private Map<String, Object> head;
        private final List<Integer> at = new ArrayList<>();
        private final List<byte[]> blocks = new ArrayList<>();
    }

    static Unpacked unpack(Parts.Part p) {
        Unpacked u = new Unpacked();
        u.name = p.name;
        byte[] data;
        try {
            data = p.all();
        } catch (IOException damaged) { // the others can be read all the same
            u.problems.add(p.trouble(damaged));
            return u;
        }
        unpack(u, data);
        return u;
    }

    private static void unpack(Unpacked u, byte[] data) {
        blocks(u.name, data, u.problems, (version, head) -> {
            u.version = version;
            u.head = head;
        }, false, (at, bytes) -> {
            u.at.add(at);
            u.blocks.add(bytes);
        });
    }

    /** What the manifest says of all of it. */
    void passport() {
        if (manifest != null && manifest.get("passport") instanceof Map) {
            @SuppressWarnings("unchecked") Map<String, Object> p = (Map<String, Object>) manifest.get("passport");
            passport = p;
        }
        if (manifest != null && manifest.get("memoryCutAtTick") != null) {
            problems.add("too much detail for the memory: DEBUG and TRACE up to tick " + manifest.get("memoryCutAtTick") + " were dropped, lower the levels");
        }
    }

    /** The folder with nearly all of the recording, when it is not beside the file as it should be. */
    public String lostFolder;

    /** What the moment has in common with others lies beside it, {@link Shared}: under the names that it would have inside. */
    TreeMap<String, Path> beside(Path moment) {
        TreeMap<String, Path> found = new TreeMap<>();
        List<String> lost = new ArrayList<>();
        java.util.Set<Path> files = Shared.files(moment, manifest);
        for (Path p : files) {
            if (Files.exists(p)) found.put("segments/" + p.getFileName(), p);
            else lost.add(p.getFileName().toString());
        }
        if (lost.isEmpty()) return found;
        String folder = files.iterator().next().getParent().getFileName().toString();
        if (lost.size() == files.size()) lostFolder = folder;
        problems.add(lost.size() == files.size() ? "the folder " + folder + " is not beside this file, and nearly all of the recording is in it: put them together again; what happened is still told by events.log inside the file"
                : lost.size() + " of " + files.size() + " pieces are missing from the folder " + folder + " beside this file" + (lost.stream().allMatch(n -> n.startsWith("minute")) ? ", details of the last minute: " : ", and the world after them can be wrong: ") + String.join(" ", lost.subList(0, Math.min(10, lost.size()))) + (lost.size() > 10 ? " ..." : ""));
        return found;
    }

    /** @param minute the segment kept in memory, or null */
    static Recording fromSegments(List<Path> files, byte[] minute, Want want) throws IOException {
        Recording r = new Recording();
        r.want = want;
        for (Path f : files) r.segment(f.getFileName().toString(), Files.readAllBytes(f));
        if (minute != null) r.segment(MINUTE, minute);
        r.finish();
        return r;
    }

    public long firstTick() {
        return players.isEmpty() ? events.isEmpty() ? 0 : events.get(0).tick : players.get(0).tick;
    }

    public long lastTick() {
        return players.isEmpty() ? events.isEmpty() ? 0 : events.get(events.size() - 1).tick : players.get(players.size() - 1).tick;
    }

    /** Events with smaller numbers are older than the recording; one that is here all the same was kept for what it led to. */
    public long firstEvent() {
        return firstWritten == Long.MAX_VALUE ? 0 : firstWritten;
    }

    /** Index of the player row for a tick, or of the first one after it. */
    public int rowAt(long tick) {
        int low = 0, high = players.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (players.get(mid).tick < tick) low = mid + 1;
            else high = mid;
        }
        return low;
    }

    private void segment(String name, byte[] data) {
        Unpacked u = new Unpacked();
        u.name = name;
        unpack(u, data);
        read(u);
    }

    void read(Unpacked u) {
        minute = u.name.endsWith(MINUTE) || u.name.contains("minute-");
        if (u.name.contains("seg-")) segments++;
        problems.addAll(u.problems);
        if (u.head == null) return;
        try {
            if (u.head.get("passport") instanceof Map) {
                @SuppressWarnings("unchecked") Map<String, Object> p = (Map<String, Object>) u.head.get("passport");
                passport = p;
            }
            if (u.head.get("levels") instanceof Map) {
                @SuppressWarnings("unchecked") Map<String, Object> l = (Map<String, Object>) u.head.get("levels");
                levels = l;
            }
        } catch (RuntimeException e) {
            problems.add(u.name + ": broken header");
            return;
        }
        version = u.version;
        world.segment = u.head.get("segment") instanceof Number ? ((Number) u.head.get("segment")).intValue() : Integer.MAX_VALUE;
        if (taker != null) taker.part(version, world.segment, minute);
        List<String> names = new ArrayList<>();
        for (int i = 0; i < u.blocks.size(); i++) try {
            records(u.blocks.set(i, null), names, u.at.get(i));
        } catch (RuntimeException e) {
            problems.add(u.name + ": unreadable block at byte " + u.at.get(i) + ": " + e);
            return;
        }
    }

    interface Head {
        void read(int version, Map<String, Object> head);
    }

    interface Block {
        void read(int at, byte[] bytes);
    }

    /** @param noChunks blocks that begin with a chunk have nothing else in them, and are not wanted */
    static void blocks(String name, byte[] data, List<String> problems, Head first, boolean noChunks, Block each) {
        Buf.In in = new Buf.In(data, 0, data.length);
        try {
            if (in.i32() != Format.MAGIC) {
                problems.add(name + ": not a segment");
                return;
            }
            int version = in.i32();
            if (version > Format.VERSION) {
                problems.add(name + ": written by a newer version (" + version + "), update bbx");
                return;
            }
            first.read(version, Json.object(in.str()));
        } catch (RuntimeException e) {
            problems.add(name + ": broken header");
            return;
        }
        while (in.at < in.end) {
            int start = in.at;
            try {
                int raw = in.i32(), packed = in.i32(), crc = in.i32();
                if (packed < 0 || raw < 0 || in.at + packed > in.end) {
                    problems.add(name + ": the last block is cut off at byte " + start + ", the game was probably killed");
                    return;
                }
                CRC32 real = new CRC32();
                real.update(data, in.at, packed);
                if ((int) real.getValue() != crc) {
                    problems.add(name + ": damaged block at byte " + start + ", skipped");
                    in.at += packed;
                    continue;
                }
                int at = in.at;
                in.at += packed;
                if (noChunks && raw > 0) {
                    byte type = inflate(data, at, packed, 1)[0];
                    if (type == Format.BODY || type == Format.PACKED) continue;
                }
                each.read(start, inflate(data, at, packed, raw));
            } catch (Exception e) {
                problems.add(name + ": unreadable block at byte " + start + ": " + e);
                return;
            }
        }
    }

    private static byte[] inflate(byte[] data, int at, int packed, int raw) throws java.util.zip.DataFormatException {
        byte[] bytes = new byte[raw];
        Inflater inflater = new Inflater();
        inflater.setInput(data, at, packed);
        int got = 0;
        while (got < raw && !inflater.finished()) got += inflater.inflate(bytes, got, raw - got);
        inflater.end();
        return bytes;
    }

    /** What {@link Writer#compress} made. */
    static byte[] unpack(byte[] block) throws java.util.zip.DataFormatException {
        Buf.In in = new Buf.In(block, 0, block.length);
        int raw = in.i32(), packed = in.i32();
        in.i32();
        return inflate(block, in.at, packed, raw);
    }

    /** The same names stand in every segment. */
    private final Map<String, String> words = new java.util.HashMap<>();

    /** Reads a table of names, from behind the length of the record. */
    static void names(Buf.In r, List<String> names, Map<String, String> words) {
        int first = r.i32();
        while (names.size() > first) names.remove(names.size() - 1);
        while (names.size() < first) names.add(LOST + names.size()); // in a block that was skipped; the others keep their numbers
        for (int n = r.i32(); n > 0; n--) {
            String name = r.str(), was = words.putIfAbsent(name, name);
            names.add(was == null ? name : was);
        }
    }

    private void records(byte[] bytes, List<String> names, int block) {
        Buf.In in = new Buf.In(bytes, 0, bytes.length);
        while (in.at < in.end) {
            int type = in.u8(), length = in.i32();
            Buf.In r = new Buf.In(bytes, in.at, in.at + length);
            if (type == Format.NAMES) {
                names(r, names, words);
            } else if (type == Format.PLAYER) {
                players.add(PlayerTick.read(r));
            } else if (type == Format.EVENT || type == Format.LATE) {
                Event e = Event.read(r, names);
                events.add(e);
                if (type == Format.EVENT) firstWritten = Math.min(firstWritten, e.id);
            } else if (type == Format.LINKS) {
                long event = r.i64();
                r.i64(); // its tick
                laterLinks.add(new Object[]{event, Event.readLinks(r, names)});
            } else if (type == Format.ENTITIES || type == Format.GONE || type == Format.EVERYBODY) {
                if (taker != null) taker.entities(type, r, names);
                else (minute ? inMemory : onDisk).play(type, r, names, this::row);
            } else if (type >= Format.BODY && type <= Format.BASE || type >= Format.TILE && type <= Format.PACKED) {
                if (taker != null) taker.world(type, r, names, block);
                else world.add(type, r, names);
            } else if (type == Format.DRAWN) {
                if (want.frames) drawn.add(DrawnFrame.read(r));
            } else if (type == Format.FRAME) {
                framesInAll++;
                long tick = players.isEmpty() ? Long.MIN_VALUE : players.get(players.size() - 1).tick; // it belongs to the one after it
                if (!want.frames || want != Want.ALL && !want.tick(tick) && !want.tick(tick + 1)) {
                    in.at += length;
                    continue;
                }
                FrameTick f = new FrameTick();
                f.frame = r.i32();
                f.nanos = r.i64();
                f.ticks = r.u8();
                f.partial = r.f32();
                f.active = r.bool();
                int screen = r.i32();
                f.screen = screen < names.size() ? names.get(screen) : "?" + screen;
                frames.add(f);
            }
            in.at += length;
        }
    }

    private boolean minute;
    /** Of the last segment. */
    private int version;

    /** Of the player: what others see. */
    static boolean own(EntityTick row) {
        return row.who.startsWith("player#");
    }

    void row(EntityTick row) {
        if (own(row)) {
            if (!row.gone) looks.add(new PlayerLook(row));
            return;
        }
        entitiesInAll++;
        if (!want.rows || row.tick > want.to) return;
        if (row.tick >= want.from) entities.add(row);
        else if (row.gone) before.remove(row.id);
        else before.put(row.id, row);
    }

    /** Everybody but the player as they were at the end of a tick, by number. */
    public Map<Integer, EntityTick> entitiesAt(long tick) {
        Map<Integer, EntityTick> there = new TreeMap<>();
        for (EntityTick e : entities) {
            if (e.tick > tick) break;
            if (e.gone) there.remove(e.id);
            else there.put(e.id, e);
        }
        if (!exactEntities) there.values().removeIf(e -> e.tick <= tick - 20); // everybody had a row once a second
        return there;
    }

    /** The hour and the weather at the end of a tick, or null when they are not known. */
    public SkyTick skyAt(long tick) {
        int low = 0, high = skies.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (skies.get(mid).tick <= tick) low = mid + 1;
            else high = mid;
        }
        SkyTick last = low == 0 ? null : skies.get(low - 1);
        return last == null || tick >= last.until ? null : last.at(tick);
    }

    /** False in old files: there nobody says that an entity is gone. */
    boolean exactEntities() {
        return exactEntities;
    }

    /** Null when it is not known. */
    public PlayerLook lookAt(long tick) {
        PlayerLook last = null;
        for (PlayerLook l : looks) {
            if (l.tick > tick) break;
            last = l;
        }
        return last;
    }

    private final List<long[]> holes = new ArrayList<>(); // not public: such lists are tables for bbx

    /** Ticks inside the recording that are not in it: the first and the last of each hole. */
    public List<long[]> holes() {
        return holes;
    }

    void finish() {
        together();
        entities.addAll(before.values());
        world.finish();
        exactEntities = onDisk.exact || inMemory.exact || version >= 6;
        looks.sort(Comparator.comparingLong(e -> e.tick));
        entities.sort(Comparator.comparingLong(e -> e.tick)); // the minute from memory is read first
        for (int i = 1; i < players.size(); i++) {
            long before = players.get(i - 1).tick, now = players.get(i).tick;
            if (now > before + 1) holes.add(new long[]{before + 1, now - 1});
            if (now != before + 1) problems.add("ticks " + (before + 1) + ".." + (now - 1) + " are missing");
        }
    }

    /** One event for each number: detail can be on the disk and in memory too, and links can come after their event. */
    private void together() {
        TreeMap<Long, Event> byId = new TreeMap<>(); // an event with things inside it is written after them
        for (Event e : events) byId.merge(e.id, e, (a, b) -> a.statesOff ? b : a);
        for (Object[] later : laterLinks) {
            Event e = byId.get((Long) later[0]);
            if (e == null || !e.statesOff) continue;
            @SuppressWarnings("unchecked") List<Link> links = (List<Link>) later[1];
            e.links.addAll(0, links);
            e.statesOff = false;
        }
        events.clear();
        events.addAll(byId.values());
        laterLinks.clear();
    }

    static byte[] all(InputStream in) throws IOException {
        try (InputStream s = in) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[64 << 10];
            for (int n; (n = s.read(chunk)) > 0; ) out.write(chunk, 0, n);
            return out.toByteArray();
        }
    }
}
