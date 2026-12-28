package blackbox.core;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The only thread that compresses and touches the disk.
 *
 * <pre>
 * dir/live/SESSION/seg-000001.bbs   the black box: ten second pieces, old ones are deleted, by the time played
 * dir/live/SESSION/base.bbs         the world as it was before the oldest of them
 * dir/live/SESSION/demo.bbs         while a demo goes on, the world as it was before that
 * dir/events.log                    readable while the game runs
 * dir/moments/DATE_REASON.bbx       what was saved
 * dir/moments/SESSION.chunks/       the pieces that moments have in common, {@link Shared}
 * </pre>
 *
 * A demo is made of the same pieces: while it goes on, those since its start are not deleted, and nothing more is held in
 * memory than without it. A demo is whole in one file, and so is what is left of a game that was killed.
 *
 * <p>What is too detailed for the disk is kept here in memory for a minute and goes only into moments.
 */
final class Writer extends Thread {
    static long segmentMillis = 10_000; // tests shorten it
    private static final long BLOCK_MILLIS = 1_000;
    private static final int BLOCK_BYTES = 256 << 10, SEGMENT_BYTES = 16 << 20, LOG_BYTES = 10 << 20;
    /** Compressed. A minute of DEBUG takes about a hundredth of it. */
    private static final long MEMORY_BYTES = 64 << 20;
    /** Tests only: how long every write takes, as if the disk was slow. */
    static volatile long slowMillis;

    /** From now until the save nothing after this tick may be dropped from memory. */
    static final class Pin {
        final long tick;

        Pin(long tick) {
            this.tick = tick;
        }
    }

    static final class Save {
        final String reason;
        final long tick;

        Save(String reason, long tick) {
            this.reason = reason;
            this.tick = tick;
        }
    }

    static final class Demo {
        final boolean start;
        final long tick;

        Demo(boolean start, long tick) {
            this.start = start;
            this.tick = tick;
        }
    }

    static final class Keep {
        final String moment;
        final boolean keep;

        Keep(String moment, boolean keep) {
            this.moment = moment;
            this.keep = keep;
        }
    }

    static final class Shot {
        final byte[] bgra;
        final int width, height;
        final long tick;
        final String reason;

        Shot(byte[] bgra, int width, int height, long tick, String reason) {
            this.bgra = bgra;
            this.reason = reason;
            this.width = width;
            this.height = height;
            this.tick = tick;
        }
    }

    /** A picture of the last minute, small. */
    static final class Small {
        final Shot shot;

        Small(Shot shot) {
            this.shot = shot;
        }
    }

    private static final class Segment {
        final Path file;
        final int number;
        final long opened;
        /** By the clock on the wall. */
        long closed = Long.MAX_VALUE;
        /** By {@link #played}. */
        final long from;
        long until = Long.MAX_VALUE;
        long bytes;
        /** The game stood still all the time: a menu, pause. */
        boolean idle;
        /** What it says of the world, without the chunks themselves. */
        byte[] world;
        /** Those that are in it. */
        List<Body.Print> bodies;

        Segment(Path file, int number, long opened, long from) {
            this.from = from;
            this.file = file;
            this.number = number;
            this.opened = opened;
        }
    }

    /** A compressed piece of the last minute, by the last tick in it. They are numbered one after the other. */
    private static final class Piece {
        final byte[] packed;
        final long tick, number;

        Piece(byte[] packed, long tick, long number) {
            this.number = number;
            this.packed = packed;
            this.tick = tick;
        }
    }

    private static final Object CLOSE = new Object();

    private static final int QUEUE = 1024;
    private final ArrayBlockingQueue<Object> queue = new ArrayBlockingQueue<>(QUEUE);
    private final ArrayBlockingQueue<Buf> spares = new ArrayBlockingQueue<>(64);
    private final Path dir, session;
    private final Map<String, Object> passport;
    private final Names names;
    private final Consumer<Throwable> onFailure;
    private final Moments moments;
    private final Shared shared;
    final AtomicReference<String> saved = new AtomicReference<>();
    /** What went wrong without stopping the recording. The first ones, somebody has to take them away. */
    final ArrayBlockingQueue<String> troubles = new ArrayBlockingQueue<>(16);
    /** Bytes handed over and not written yet. */
    final AtomicLong waiting = new AtomicLong();
    volatile Settings settings;
    volatile Usage usage = new Usage();
    /** The limit that the moments on the disk were last held against. */
    private long limited = -1;
    /** While a demo goes on: its first segment. That one and all after it stay. */
    private int demoFrom = Integer.MAX_VALUE;

    private final ArrayDeque<Segment> segments = new ArrayDeque<>();
    private final Map<String, byte[]> shots = new LinkedHashMap<>(); // file name, png
    /** The last minute in small pictures, by tick; every moment takes those of its own minute. */
    private final java.util.TreeMap<Long, byte[]> small = new java.util.TreeMap<>();
    private final Buf block = new Buf(BLOCK_BYTES * 2);
    /** Chunks for the open segment, compressed already. They get to the disk before {@link #block}, which speaks of them. */
    private final Buf bodies = new Buf(BLOCK_BYTES);
    private WorldStore world;
    private EntityState entities = new EntityState();
    private boolean entitiesNext;
    private final ArrayBlockingQueue<ChunkCopy> copies = new ArrayBlockingQueue<>(64);
    private final ArrayBlockingQueue<LightCopy> lights = new ArrayBlockingQueue<>(128);
    /** What the writer has noticed itself; the game thread makes events of it. */
    final java.util.concurrent.ConcurrentLinkedQueue<Event> noticed = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private OutputStream out;
    private OutputStream log;
    private long logBytes, logClosedUntil, blockStarted, segmentBytes;
    private int segmentNumber, namesWritten;

    private final ArrayDeque<Piece> memory = new ArrayDeque<>();
    private final Buf detail = new Buf(BLOCK_BYTES);
    private long pieces, detailStarted, detailTick, memoryBytes, pinned = Long.MAX_VALUE, cutTick = -1;

    Writer(Path dir, Map<String, Object> passport, Names names, Settings settings, Consumer<Throwable> onFailure) {
        super("Blackbox writer");
        setDaemon(true);
        setPriority(NORM_PRIORITY - 1);
        this.dir = dir;
        this.passport = passport;
        this.names = names;
        this.world = new WorldStore(names);
        this.settings = settings;
        this.onFailure = onFailure;
        this.session = dir.resolve("live").resolve(stamp(System.currentTimeMillis()));
        String name = session.getFileName().toString();
        this.moments = new Moments(dir, name, this::trouble);
        this.shared = new Shared(moments.folder, name);
    }

    /** False when the queue is full and stays so for this many milliseconds. */
    boolean accept(Object message, long wait) {
        long size = size(message); // it is cleared once it is written
        waiting.addAndGet(size);
        boolean taken = false;
        try {
            taken = wait == 0 ? queue.offer(message) : queue.offer(message, wait, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!taken) waiting.addAndGet(-size);
        return taken;
    }

    /**
     * Whether a whole tick of copies fits: hundreds of small ones come at once, and they fill the queue long before they
     * are many bytes. One that is refused would cost a copy of the whole world.
     */
    boolean roomForMany() {
        return queue.remainingCapacity() > QUEUE / 2;
    }

    private static long size(Object message) {
        return message instanceof Buf ? ((Buf) message).size : message instanceof ChunkCopy ? ((ChunkCopy) message).size() : message instanceof LightCopy ? ((LightCopy) message).size() : 0;
    }

    ChunkCopy spareCopy() {
        ChunkCopy c = copies.poll();
        return c == null ? new ChunkCopy() : c;
    }

    void spare(ChunkCopy c) {
        copies.offer(c);
    }

    LightCopy spareLight() {
        LightCopy c = lights.poll();
        return c == null ? new LightCopy() : c;
    }

    void spare(LightCopy c) {
        lights.offer(c);
    }

    Buf spare() {
        Buf b = spares.poll();
        return b == null ? new Buf(16 << 10) : b;
    }

    /** How long the game may stay open for the writer once its window is closed. What is not written by then, the next start finds. */
    private static final long AFTER_EXIT = 60_000;
    /** What the queue had no room for at the end, CLOSE last. The writer takes it up once the queue is empty. */
    private volatile List<Object> last;

    /**
     * The end of the recording: the writer is waited for this long, and if it is not done then, the Java machine stays
     * until it is. It exits after the window of the game is closed, so the player waits for nothing.
     */
    void close(List<Object> rest, long wait) {
        for (Object message : rest) waiting.addAndGet(size(message));
        rest.add(CLOSE);
        last = rest;
        await(wait);
        if (isAlive()) Runtime.getRuntime().addShutdownHook(new Thread(() -> await(AFTER_EXIT), "Blackbox writes on"));
    }

    private void await(long millis) {
        try {
            join(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void run() {
        try {
            Files.createDirectories(session);
            try (FileChannel lockFile = FileChannel.open(session.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 FileLock lock = lockFile.lock()) {
                try {
                    recover();
                } catch (OutOfMemoryError e) { // the next start of the game will do it
                    trouble("old sessions", e);
                }
                loop();
                Files.write(session.resolve("closed"), new byte[0]);
            }
        } catch (Throwable t) {
            onFailure.accept(t);
        } finally {
            closeQuietly(out);
            closeQuietly(log);
        }
    }

    private void loop() throws Exception {
        while (true) {
            if (starveAsked) {
                starveAsked = false;
                mark();
                starved(null);
            }
            List<Object> rest = last; // read before the queue: all that is in there is older
            Object message = queue.poll(rest == null ? 250 : 0, TimeUnit.MILLISECONDS);
            if (message == null && rest != null) message = rest.remove(0);
            try {
                mark();
                if (handle(message)) return;
                mark();
                keepHouse();
            } catch (OutOfMemoryError e) {
                starved(message);
            }
        }
    }

    /** True when it was the last one. */
    private boolean handle(Object message) throws Exception {
        if (message instanceof Buf) {
            Buf b = (Buf) message;
            long size = b.size;
            try {
                if (!hungry) append(b);
            } finally {
                waiting.addAndGet(-size);
            }
            b.clear();
            if (!hungry) spares.offer(b);
        } else if (message instanceof ChunkCopy) {
            ChunkCopy c = (ChunkCopy) message;
            long size = c.size();
            try {
                if (!hungry) copied(c);
            } finally {
                waiting.addAndGet(-size);
            }
            if (!hungry) spare(c);
        } else if (message instanceof LightCopy) {
            LightCopy c = (LightCopy) message;
            long size = c.size();
            try {
                if (!hungry) {
                    ready();
                    world.lit(c, segmentNumber, block, bodies);
                    if (bodies.size >= BLOCK_BYTES) flushBodies();
                }
            } finally {
                waiting.addAndGet(-size);
            }
            if (!hungry) spare(c);
        } else if (message instanceof Shot) {
            Shot s = (Shot) message;
            if (!hungry) shots.put("t" + s.tick + "_" + plain(s.reason) + ".png", picture(s, "png"));
        } else if (message instanceof Small) {
            Shot s = ((Small) message).shot;
            if (!hungry) small.put(s.tick, picture(s, "jpg"));
            while (!small.isEmpty() && small.firstKey() < Math.min(s.tick - Recorder.MEMORY_TICKS, pinned)) small.pollFirstEntry();
        } else if (message instanceof Pin) {
            pinned = ((Pin) message).tick;
        } else if (message instanceof Save) {
            save(((Save) message).reason, ((Save) message).tick);
        } else if (message instanceof Demo) {
            Demo d = (Demo) message;
            if (d.start) startDemo();
            else endDemo(d.tick);
        } else if (message instanceof Keep) {
            keep((Keep) message);
        } else if (message == RESUME) {
            hungry = false;
        } else if (message == CLOSE) {
            endDemo(-1); // only when the recorder has failed and could not end it
            closeSegment();
            return true;
        }
        return false;
    }

    private void keepHouse() throws Exception {
        long now = System.currentTimeMillis();
        if (block.size > 0 && (block.size >= BLOCK_BYTES || now - blockStarted >= BLOCK_MILLIS)) flushBlock();
        if (detail.size > 0 && (detail.size >= BLOCK_BYTES || detailTick - detailStarted >= 20)) flushDetail();
        forgetDetail();
        if (out != null && (now - segments.getLast().opened >= segmentMillis || segmentBytes >= SEGMENT_BYTES)) closeSegment();
        forgetOld(now);
        if (settings.diskBytes != limited) limitDisk();
        if (hungry && !anew && now >= hungryUntil) anew = true;
    }

    // ---- when the game is out of memory: whoever asks for some next gets the error, and often that is this thread

    /** Behind it is what was recorded after {@link #anew}. */
    static final Object RESUME = new Object();
    static long patience = 2_000; // tests shorten it
    /** Tests only: after so many calls of {@link #needs} there is no memory, once. */
    static final java.util.concurrent.atomic.AtomicInteger starveIn = new java.util.concurrent.atomic.AtomicInteger();

    /** Stands where much is asked for. */
    private static void needs() {
        if (starveIn.get() > 0 && starveIn.decrementAndGet() == 0) throw new OutOfMemoryError("made by a test");
    }
    /** The game thread could not get memory for the recording. */
    volatile boolean starveAsked;
    /** The recording has to begin again from nothing: the recorder says when by {@link #RESUME}. */
    volatile boolean anew;
    /** The first tick that is not recorded. */
    volatile long starvedFrom = -1;
    /** Until then everything that comes is thrown away. */
    private boolean hungry;
    private long hungryUntil, starvedAt, patient, lastTick;
    private int markBlock, markBodies, markDetail;

    private void mark() {
        markBlock = block.size;
        markBodies = bodies.size;
        markDetail = detail.size;
        world.mark();
    }

    /**
     * Lets go of whatever the recording can live without, ends the segment where it was still good, and waits a little: there
     * is a hole, it is told of, and everything goes on behind it. What is on the disk already stays.
     */
    private void starved(Object message) throws Exception {
        if (!memory.isEmpty()) cutTick = detailTick;
        memory.clear();
        memoryBytes = 0;
        detail.clear();
        spares.clear();
        copies.clear();
        lights.clear();
        shots.clear();
        small.clear();
        entities = new EntityState();
        long now = System.currentTimeMillis();
        boolean first = !hungry;
        patient = now - starvedAt < 60_000 ? Math.min(60_000, patient * 2) : patience;
        starvedAt = now;
        hungry = true;
        anew = false;
        hungryUntil = now + patient;
        if (starvedFrom < 0) starvedFrom = lastTick + 1;
        try {
            block.size = Math.min(block.size, markBlock);
            bodies.size = Math.min(bodies.size, markBodies);
            world.rollback();
            if (first && out != null) world.lose(block);
            closeSegment();
            if (message instanceof Save || message instanceof Demo || message == CLOSE) { // there may be room for it now
                if (!asked) {
                    asked = true;
                    try {
                        if (handle(message)) queue.offer(CLOSE);
                    } finally {
                        asked = false;
                    }
                }
            }
        } catch (OutOfMemoryError again) {
            if (asked || message instanceof Save || message instanceof Demo) trouble("not saved", again);
            beginAgain();
        }
        trouble("out of memory, a part is not recorded", new OutOfMemoryError());
    }

    private boolean asked;

    /** The black box is empty, as at the start of the game. What a demo has got so far stays. */
    private void beginAgain() {
        closeQuietly(out);
        out = null;
        closing = false;
        block.clear();
        bodies.clear();
        for (Segment s : segments) forgotten.add(s.file);
        segments.clear();
        int oldest = world.oldest;
        world = new WorldStore(names);
        world.oldest = oldest;
        delete(session.resolve(Recording.BASE));
        for (Path file : forgotten) if (number(file) < demoFrom) delete(file);
        forgotten.clear();
    }

    private static void writeNames(Buf b, int first, List<String> names) {
        b.begin(Format.NAMES);
        b.i32(first);
        b.i32(names.size());
        for (String name : names) b.str(name);
        b.end();
    }

    /** From here on records may be added to the block. */
    private void ready() throws IOException {
        needs();
        if (out == null) openSegment();
        if (block.size == 0) blockStarted = System.currentTimeMillis();
        List<String> fresh = names.since(namesWritten);
        if (!fresh.isEmpty()) {
            writeNames(block, namesWritten, fresh);
            namesWritten += fresh.size();
        }
        if (entitiesNext) {
            entitiesNext = false;
            entities.write(block);
        }
    }

    private void copied(ChunkCopy c) throws IOException {
        for (String how : HOWS) names.id(how); // the store may need them, and they have to be in the file before that
        ready();
        Event found = world.copied(c, segmentNumber, block, bodies);
        needs();
        if (found != null && noticed.size() < 100) noticed.add(found);
        if (bodies.size >= BLOCK_BYTES) flushBodies();
    }

    private static final String[] HOWS = new String[ChunkCopy.Why.values().length];

    static {
        for (ChunkCopy.Why w : ChunkCopy.Why.values()) HOWS[w.ordinal()] = w.name().toLowerCase(java.util.Locale.ROOT);
    }

    private void append(Buf b) throws IOException {
        ready();
        StringBuilder lines = new StringBuilder();
        List<String> table = null;
        for (int at = 0; at < b.size; ) {
            Buf.In in = new Buf.In(b.data, at, b.size);
            int type = in.u8(), length = in.i32(), next = in.at + length;
            if ((type & Format.MEMORY) != 0) {
                boolean first = detail.size == 0;
                detail.u8(type & ~Format.MEMORY);
                detail.bytes(b.data, at + 1, next - at - 1);
                in.i64(); // every record for the memory starts with its event and the tick
                detailTick = in.i64();
                if (first) detailStarted = detailTick;
            } else {
                block.bytes(b.data, at, next - at);
                needs();
                if (type == Format.PLAYER) {
                    lastTick = new Buf.In(b.data, in.at, next).i64();
                    ticked();
                }
                if (type == Format.ENTITIES || type == Format.GONE || type == Format.EVERYBODY) entities.play(type, new Buf.In(b.data, in.at, next), null, null);
                else if (type >= Format.BODY && type != Format.DRAWN) world.played(b.data, at, type, new Buf.In(b.data, in.at, next));
                if (type == Format.EVENT || type == Format.LATE) {
                    if (table == null) table = names.since(0);
                    lines.append(Event.read(new Buf.In(b.data, in.at, next), table).text()).append('\n');
                }
            }
            at = next;
        }
        log(lines);
    }

    /** How long the game has been played, in milliseconds: it stands still while the game does. */
    volatile long played;
    private long tickedAt;
    /** In the open segment. */
    private boolean ticked;

    private void ticked() {
        long now = System.currentTimeMillis();
        long since = now - tickedAt;
        played += since > 1_000 ? 50 : Math.max(0, since); // a longer one is a pause, or a stall nobody plays through
        tickedAt = now;
        ticked = true;
    }

    private void log(StringBuilder lines) throws IOException {
        if (lines.length() == 0) return;
        Path file = dir.resolve("events.log");
        if (log == null || logBytes > LOG_BYTES) {
            long now = System.currentTimeMillis();
            if (now < logClosedUntil) return;
            closeQuietly(log);
            log = null;
            try {
                if (Files.exists(file)) Files.move(file, dir.resolve("events.previous.log"), StandardCopyOption.REPLACE_EXISTING);
                log = Files.newOutputStream(file);
            } catch (IOException e) { // somebody reads it with a program that locks it; all of it is in the segments anyway
                trouble("events.log", e);
                logClosedUntil = now + 10_000;
                return;
            }
            logBytes = 0;
        }
        byte[] text = lines.toString().getBytes(StandardCharsets.UTF_8);
        slow();
        log.write(text);
        logBytes += text.length;
    }

    private void openSegment() throws IOException {
        long now = System.currentTimeMillis();
        Segment s = new Segment(session.resolve(String.format("seg-%06d.bbs", ++segmentNumber)), segmentNumber, now, played);
        Map<String, Object> head = new LinkedHashMap<>();
        head.put("segment", segmentNumber);
        head.put("openedMillis", now);
        head.put("levels", settings.levels.describe());
        if (segmentNumber == 1 || segmentNumber % 6 == 0) head.put("passport", passport);
        byte[] header = header(head);
        OutputStream file = Files.newOutputStream(s.file);
        file.write(header);
        segments.add(s);
        out = file;
        namesWritten = 0;
        entitiesNext = true;
        segmentBytes = 0;
        measure();
    }

    private static byte[] header(Map<String, Object> head) throws IOException {
        byte[] json = Json.write(head).getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(bytes);
        d.writeInt(Format.MAGIC);
        d.writeInt(Format.VERSION);
        d.writeInt(json.length);
        d.write(json);
        return bytes.toByteArray();
    }

    /** [size][packed size][crc][deflated records] */
    static byte[] compress(Buf records, int level) {
        needs();
        Deflater deflater = new Deflater(level);
        deflater.setInput(records.data, 0, records.size);
        deflater.finish();
        byte[] packed = new byte[records.size + 1024];
        int length = 0;
        while (!deflater.finished()) {
            length += deflater.deflate(packed, length, packed.length - length);
            if (length == packed.length) packed = Arrays.copyOf(packed, packed.length * 2);
        }
        deflater.end();
        CRC32 crc = new CRC32();
        crc.update(packed, 0, length);
        Buf b = new Buf(length + 12);
        b.i32(records.size);
        b.i32(length);
        b.i32((int) crc.getValue());
        b.bytes(packed, 0, length);
        return Arrays.copyOf(b.data, b.size);
    }

    private static void slow() throws IOException {
        if (slowMillis == 0) return;
        try {
            Thread.sleep(slowMillis);
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
    }

    private void flushBlock() throws IOException {
        if (block.size == 0) return;
        flushBodies();
        byte[] packed = compress(block, 4); // a tenth smaller than the fastest, and there is time
        slow();
        out.write(packed); // one write: a killed game leaves whole blocks behind
        segmentBytes += packed.length;
        block.clear();
    }

    private void flushBodies() throws IOException {
        if (bodies.size == 0) return;
        byte[] packed = compress(bodies, Deflater.NO_COMPRESSION);
        out.write(packed);
        segmentBytes += packed.length;
        bodies.clear();
    }

    private void flushDetail() {
        if (detail.size == 0) return;
        Piece p = new Piece(compress(detail, Deflater.BEST_SPEED), detailTick, ++pieces);
        memory.add(p);
        memoryBytes += p.packed.length;
        detail.clear();
    }

    private void forgetDetail() {
        while (!memory.isEmpty()) {
            Piece oldest = memory.getFirst();
            boolean full = memoryBytes > MEMORY_BYTES;
            if (!full && oldest.tick >= Math.min(detailTick - Recorder.MEMORY_TICKS, pinned)) return;
            if (full) cutTick = oldest.tick;
            memoryBytes -= memory.removeFirst().packed.length;
        }
    }

    /** The last minute as a segment, or null when there was nothing too detailed for the disk. */
    private byte[] detailSegment() throws IOException {
        flushDetail();
        if (memory.isEmpty()) return null;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        details(memory.getFirst().number, memory.getLast().number).write(bytes);
        return bytes.toByteArray();
    }

    /** Some pieces of it, by their numbers, as a segment. */
    private Shared.Content details(long first, long last) {
        return out -> {
            Buf table = new Buf(1 << 10);
            writeNames(table, 0, names.since(0));
            out.write(header(Collections.<String, Object>singletonMap("memory", true)));
            out.write(compress(table, Deflater.BEST_SPEED));
            for (Piece p : memory) if (p.number >= first && p.number <= last) out.write(p.packed);
        };
    }

    private boolean closing;

    /** In steps that can be taken again when there was no memory for one. */
    private void closeSegment() throws IOException {
        if (out != null) {
            flushBlock();
            flushBodies();
            out.close();
            out = null;
            closing = true;
        }
        if (!closing) return;
        Segment s = segments.getLast();
        s.world = world.closeLog();
        s.bodies = world.closeBodies();
        s.bytes = Files.size(s.file);
        s.closed = System.currentTimeMillis();
        s.until = played;
        s.idle = !ticked && s.world == null && s.bodies.isEmpty();
        ticked = false;
        closing = false;
        measure();
    }

    // ---- demos

    private void startDemo() throws IOException {
        closeSegment();
        demoFrom = segmentNumber + 1;
        WorldStore.Before base = world.empty() ? null : world.current(demoFrom);
        if (base != null) Shared.write(session.resolve(DEMO_BASE), baseFile(base.records, base.bodies.values()));
        Files.write(session.resolve(DEMO), String.valueOf(demoFrom).getBytes(StandardCharsets.UTF_8)); // if the game is killed the next one knows
    }

    private static final String DEMO = "demo", DEMO_BASE = "demo.bbs";

    private void endDemo(long tick) throws IOException {
        if (demoFrom == Integer.MAX_VALUE) return;
        closeSegment();
        List<Path> files = new ArrayList<>();
        for (Path p : list(session, "seg-*.bbs")) if (number(p) >= demoFrom) files.add(p);
        Map<String, Object> manifest = new LinkedHashMap<>();
        if (tick >= 0) manifest.put("savedAtTick", tick);
        manifest.put("levels", settings.levels.describe());
        byte[] minute = detailSegment();
        List<Entry> entries = whole(files, session.resolve(DEMO_BASE), minute);
        Path made = pack(new Digest(files, minute), entries, "demo", manifest, Collections.<String, byte[]>emptyMap(), System.currentTimeMillis(), true);
        demoFrom = Integer.MAX_VALUE;
        world.oldest = 0;
        Files.deleteIfExists(session.resolve(DEMO));
        delete(session.resolve(DEMO_BASE));
        java.util.Set<Path> box = new java.util.HashSet<>(forgotten);
        for (Segment s : segments) box.add(s.file);
        for (Path p : files) if (!box.contains(p)) delete(p); // the black box has let go of them long ago
        saved.set(made.getFileName().toString());
        moments();
    }

    private static int number(Path segment) {
        String name = segment.getFileName().toString();
        return Integer.parseInt(name.substring(4, name.length() - 4));
    }

    private void keep(Keep k) throws IOException {
        Path moment = moments.folder.resolve(k.moment);
        if (k.keep && Files.exists(moment)) mark(moment);
        else if (!k.keep) Files.deleteIfExists(Moments.markOf(moment));
        limitDisk();
    }

    private static void mark(Path moment) throws IOException {
        Files.write(Moments.markOf(moment), new byte[0]);
    }

    /** How many old segments go at once: with them the world before the rest has to be written anew. */
    private static final int AT_ONCE = 6;
    /** Not needed any more once the new base is on the disk. */
    private final List<Path> forgotten = new ArrayList<>();

    /** Whether it is too old. What was played is kept by the time played: after an hour on pause the minutes before it are still there. */
    private boolean over(Segment s, long now) {
        return s.until < played - settings.keepMillis || s.idle && s.closed < now - settings.keepMillis;
    }

    private void forgetOld(long now) throws IOException, java.util.zip.DataFormatException {
        for (java.util.Iterator<Segment> i = segments.iterator(); i.hasNext(); ) { // a pause has no end, but nothing of the world is in there
            Segment s = i.next();
            if (!s.idle || !over(s, now)) continue;
            i.remove();
            if (s.number < demoFrom) delete(s.file);
        }
        List<Segment> old = new ArrayList<>();
        for (Segment s : segments) {
            if (!over(s, now)) break;
            old.add(s);
        }
        if (old.isEmpty() || !world.empty() && old.size() < AT_ONCE) return;
        WorldStore.Before base = null;
        if (!world.empty()) {
            List<byte[]> logs = new ArrayList<>();
            for (Segment s : old) logs.add(s.world);
            base = world.forget(logs, old.get(old.size() - 1).number + 1);
        }
        for (Segment s : old) forgotten.add(s.file);
        segments.removeAll(old);
        if (base != null && !replaceBase(baseFile(base.records, base.bodies.values()))) return;
        for (Path file : forgotten) if (number(file) < demoFrom) delete(file); // if it is held the next start of the game takes it away
        forgotten.clear();
    }

    /** False when somebody holds the old one: then the old one and all the segments after it stay, and still fit together. */
    private boolean replaceBase(Shared.Content base) {
        Path temp = session.resolve("base.part");
        try {
            Shared.write(temp, base);
            Files.move(temp, session.resolve(Recording.BASE), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException | OutOfMemoryError e) {
            trouble(Recording.BASE, e);
            return false;
        }
    }

    /** The world before this segment, or null when it is not known or there is none. */
    private WorldStore.Before before(Segment first) throws java.util.zip.DataFormatException {
        if (world.empty()) return null;
        List<byte[]> logs = new ArrayList<>();
        for (Segment s : segments) {
            if (s == first) break;
            logs.add(s.world);
        }
        return world.after(logs, first.number);
    }

    /** @param records null when there are only bodies */
    private Shared.Content baseFile(Buf records, java.util.Collection<Body> bodies) {
        return out -> {
            Map<String, Object> head = new LinkedHashMap<>();
            head.put("base", true);
            out.write(header(head));
            if (records != null) {
                Buf table = new Buf(1 << 12);
                writeNames(table, 0, names.since(0));
                out.write(compress(table, Deflater.BEST_SPEED));
                out.write(compress(records, 4));
            }
            Buf some = new Buf(BLOCK_BYTES);
            for (Body b : bodies) {
                b.write(some);
                if (some.size < BLOCK_BYTES) continue;
                out.write(compress(some, Deflater.NO_COMPRESSION));
                some.clear();
            }
            if (some.size > 0) out.write(compress(some, Deflater.NO_COMPRESSION));
        };
    }

    /** One of the segments inside a file: its name there and what is in it. */
    private static final class Entry {
        final String name;
        final Shared.Content content;

        Entry(String name, Shared.Content content) {
            this.name = name;
            this.content = content;
        }
    }

    private void save(String reason, long tick) throws IOException, java.util.zip.DataFormatException {
        closeSegment();
        long now = System.currentTimeMillis();
        List<Segment> window = new ArrayList<>();
        List<Path> files = new ArrayList<>();
        for (Segment s : segments) {
            if (over(s, now)) continue;
            window.add(s);
            files.add(s.file);
        }
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("savedAtTick", tick);
        manifest.put("levels", settings.levels.describe());
        byte[] minute = detailSegment();
        if (cutTick >= 0 && cutTick >= Math.min(tick - Recorder.MEMORY_TICKS, pinned)) manifest.put("memoryCutAtTick", cutTick);
        List<Entry> entries = new ArrayList<>();
        List<String> names = new ArrayList<>();
        share(window, entries, names, minute);
        if (!names.isEmpty()) manifest.put("shared", Shared.manifest(shared.folder(), names));
        Map<String, byte[]> pictures = new LinkedHashMap<>(shots);
        for (Map.Entry<Long, byte[]> s : small.tailMap(Math.min(tick - Recorder.MEMORY_TICKS, pinned)).entrySet()) pictures.put(String.format("small/t%06d.jpg", s.getKey()), s.getValue());
        Path made = pack(new Digest(files, minute), entries, reason, manifest, pictures, System.currentTimeMillis(), false);
        shots.clear();
        pinned = Long.MAX_VALUE;
        saved.set(made.getFileName().toString());
        limitDisk();
    }

    /**
     * Whatever moments have in common goes beside them; what cannot is inside, so a moment is never worse off for it. The
     * world before it is always inside, but not the chunks it speaks of.
     */
    private void share(List<Segment> window, List<Entry> inside, List<String> beside, byte[] minute) throws java.util.zip.DataFormatException {
        java.util.Set<Body.Print> there = new java.util.HashSet<>();
        boolean goes = true;
        for (Segment s : window) {
            if (s.bodies != null) there.addAll(s.bodies);
            try {
                if (goes) beside.add(shared.segment(s.file));
            } catch (IOException e) {
                goes = false; // a full disk will not take the others either
                trouble(shared.folder() + "/" + s.file.getFileName(), e);
            }
            if (!goes) inside.add(new Entry(s.file.getFileName().toString(), out -> Files.copy(s.file, out)));
        }
        WorldStore.Before base = window.isEmpty() ? null : before(window.get(0));
        if (base != null) {
            Map<Body.Print, Body> needed = new LinkedHashMap<>(base.bodies);
            needed.keySet().removeAll(there);
            try {
                if (goes) beside.addAll(shared.bodies(needed, some -> baseFile(null, some)));
                if (goes) needed.clear();
            } catch (IOException e) {
                goes = false;
                trouble(shared.folder(), e);
            }
            inside.add(new Entry(Recording.BASE, baseFile(base.records, needed.values())));
        }
        if (minute == null) return;
        try {
            if (goes) beside.addAll(shared.minute(memory.getFirst().number, memory.getLast().number, this::details));
        } catch (IOException e) {
            goes = false;
            trouble(shared.folder(), e);
        }
        if (!goes) inside.add(new Entry(Recording.MINUTE, out -> out.write(minute)));
    }

    /** @param base a file that need not be there */
    private static List<Entry> whole(List<Path> files, Path base, byte[] minute) {
        List<Entry> entries = new ArrayList<>();
        if (Files.exists(base)) entries.add(new Entry(Recording.BASE, out -> Files.copy(base, out)));
        for (Path f : files) entries.add(new Entry(f.getFileName().toString(), out -> Files.copy(f, out)));
        if (minute != null) entries.add(new Entry(Recording.MINUTE, out -> out.write(minute)));
        return entries;
    }

    private Path pack(Digest digest, List<Entry> segments, String reason, Map<String, Object> extra, Map<String, byte[]> pictures, long when, boolean keep) throws IOException {
        Files.createDirectories(moments.folder);
        String name = stamp(when) + "_" + plain(reason);
        Path target = moments.folder.resolve(name + ".bbx");
        for (int n = 2; Files.exists(target); n++) target = moments.folder.resolve(name + "-" + n + ".bbx");
        Path temp = target.resolveSibling(target.getFileName() + ".part");
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("format", Format.VERSION);
        manifest.put("reason", reason);
        manifest.put("savedMillis", when);
        boolean done = false;
        try {
            Shared.write(temp, out -> {
                ZipOutputStream zip = new ZipOutputStream(out);
                zip.putNextEntry(new ZipEntry(Recording.LOG));
                digest.log(zip);
                zip.closeEntry();
                digest.tell(manifest, passport);
                manifest.putAll(extra);
                put(zip, Recording.MANIFEST, Json.write(manifest).getBytes(StandardCharsets.UTF_8));
                zip.setLevel(Deflater.NO_COMPRESSION); // they are compressed
                for (Entry e : segments) {
                    zip.putNextEntry(new ZipEntry("segments/" + e.name));
                    e.content.write(zip);
                    zip.closeEntry();
                }
                for (Map.Entry<String, byte[]> shot : pictures.entrySet()) put(zip, "screens/" + shot.getKey(), shot.getValue());
                zip.finish();
            });
            slow();
            if (keep) mark(target);
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
            done = true;
        } finally {
            if (!done) { // a full disk is not helped by half a moment
                delete(temp);
                delete(Moments.markOf(target));
            }
        }
        return target;
    }

    private boolean delete(Path file) {
        try {
            Files.deleteIfExists(file);
            return true;
        } catch (IOException e) {
            trouble(file.getFileName().toString(), e);
            return false;
        }
    }

    private void trouble(String what, Throwable t) {
        troubles.offer(what + ": " + t);
    }

    private static String plain(String reason) {
        return reason.replaceAll("[^A-Za-z0-9+]", "-");
    }

    private static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    private void limitDisk() throws IOException {
        limited = settings.diskBytes;
        moments.limit(limited);
        shared.forgetDeleted();
        moments();
    }

    private Usage counted = new Usage();
    private long countedAt;

    /** Looks at the moments anew. */
    private void moments() throws IOException {
        Usage u = new Usage();
        moments.count(u);
        counted = u;
        countedAt = System.currentTimeMillis();
        measure();
    }

    private void measure() throws IOException {
        if (System.currentTimeMillis() - countedAt > 60_000) { // the player deletes files too
            moments();
            return;
        }
        Usage u = counted.copy();
        for (Segment s : segments) u.boxBytes += s.bytes;
        u.from = segments.isEmpty() ? -1 : segments.getFirst().from;
        usage = u;
    }

    /** A session that never got its "closed" mark was killed: its black box becomes a moment. */
    private void recover() throws IOException {
        List<Path> old = list(dir.resolve("live"), "*");
        old.remove(session);
        boolean alone = true;
        for (int i = 0; i < old.size(); i++) {
            Path s = old.get(i);
            if (!Files.isDirectory(s)) continue;
            if (inUse(s)) {
                alone = false;
                continue;
            }
            try {
                recover(s, i == old.size() - 1);
            } catch (Exception e) { // tried again at the next start; an old session must not cost us the new one
                trouble("old session " + s.getFileName(), e);
            }
        }
        if (!alone) return;
        for (Path half : list(dir.resolve("moments"), "*.bbx.part")) { // the game was killed while it saved
            String name = half.getFileName().toString();
            Path moment = half.resolveSibling(name.substring(0, name.length() - ".part".length()));
            if (delete(half) && !Files.exists(moment)) delete(Moments.markOf(moment));
        }
    }

    private void recover(Path s, boolean last) throws IOException {
        boolean closed = Files.exists(s.resolve("closed"));
        if (closed && last) return; // the last session stays readable until the next one ends
        List<Path> files = list(s, "seg-*.bbs");
        boolean demo = Files.exists(s.resolve(DEMO));
        if (!closed && !files.isEmpty() && (demo || settings.saveOnCrash)) {
            pack(new Digest(files, null), whole(files, base(s, files), null), demo ? "demo+crash" : "crash", Collections.<String, Object>singletonMap("recovered", true), Collections.<String, byte[]>emptyMap(),
                    Files.getLastModifiedTime(files.get(files.size() - 1)).toMillis(), demo);
        }
        if (!closed) Files.write(s.resolve("closed"), new byte[0]); // killed from here on, it does not become a second moment
        for (Path f : list(s, "seg-*.bbs")) Files.deleteIfExists(f);
        for (Path f : list(s, "*")) Files.deleteIfExists(f); // "closed" goes after all that it is about
        Files.deleteIfExists(s);
    }

    /**
     * Which of the two files has the world before the oldest segment. A demo keeps the segments since its start; the black
     * box goes on and begins later than it, once the demo is longer than that.
     */
    static Path base(Path session, List<Path> segments) {
        Path demo = session.resolve(DEMO), base = session.resolve(Recording.BASE);
        try {
            if (Files.exists(demo) && !segments.isEmpty() && number(segments.get(0)) >= Integer.parseInt(new String(Files.readAllBytes(demo), StandardCharsets.UTF_8))) return session.resolve(DEMO_BASE);
        } catch (IOException | NumberFormatException e) { // of an older version: there the black box waited for the demo
            return base;
        }
        return base;
    }

    static boolean inUse(Path session) {
        Path file = session.resolve("lock");
        if (!Files.exists(file)) return false;
        try (FileChannel c = FileChannel.open(file, StandardOpenOption.WRITE); FileLock lock = c.tryLock()) {
            return lock == null;
        } catch (Exception e) {
            return true;
        }
    }

    static List<Path> list(Path dir, String glob) throws IOException {
        List<Path> found = new ArrayList<>();
        if (!Files.isDirectory(dir)) return found;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, glob)) {
            for (Path p : stream) found.add(p);
        }
        Collections.sort(found);
        return found;
    }

    private static String stamp(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date(millis));
    }

    private static byte[] picture(Shot s, String kind) throws IOException {
        BufferedImage image = new BufferedImage(s.width, s.height, BufferedImage.TYPE_INT_RGB);
        int[] row = new int[s.width];
        for (int y = 0; y < s.height; y++) {
            int at = (s.height - 1 - y) * s.width * 4;
            for (int x = 0; x < s.width; x++, at += 4) {
                row[x] = (s.bgra[at + 2] & 255) << 16 | (s.bgra[at + 1] & 255) << 8 | s.bgra[at] & 255;
            }
            image.setRGB(0, y, s.width, 1, row, 0, s.width);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, kind, bytes);
        return bytes.toByteArray();
    }

    private static void closeQuietly(OutputStream s) {
        try {
            if (s != null) s.close();
        } catch (IOException ignored) {
        }
    }
}
