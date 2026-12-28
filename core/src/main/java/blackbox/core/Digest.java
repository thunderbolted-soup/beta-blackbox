package blackbox.core;

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * What a file says about itself, manifest.json and events.log, worked out from its segments without holding them: a demo can
 * be an hour long. One look at every segment is enough unless something came very late to its event, then it takes another.
 */
final class Digest {
    /** So many events wait for what may still come to them, or before them: one with things inside it is written after those. */
    static int latest = 1 << 14; // a test lowers it

    Map<String, Object> passport;
    long firstTick, lastTick, events;
    List<String> problems;

    private final Collection<Path> files;
    /** The segment kept in memory, or null. */
    private final byte[] minute;
    /** Whole events that were written after all, and links that came by themselves. */
    private final TreeMap<Long, Event> late = new TreeMap<>();
    private final Map<Long, List<Link>> links = new HashMap<>();
    private boolean ticks;
    /** events.log, compressed. */
    private byte[] text;

    Digest(Collection<Path> files, byte[] minute) throws IOException {
        this.files = files;
        this.minute = minute;
        if (!look()) look();
    }

    /** False when something was missed that is known now. */
    private boolean look() throws IOException {
        problems = new ArrayList<>();
        ticks = false;
        firstTick = lastTick = events = 0;
        TreeMap<Long, Event> late = new TreeMap<>(this.late);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        boolean all = true;
        long told = Long.MIN_VALUE;
        try (OutputStream out = new BufferedOutputStream(new DeflaterOutputStream(bytes), 1 << 16); Sorted memory = new Sorted(true); Sorted disk = new Sorted(false)) {
            while (true) {
                Event a = memory.peek(), b = disk.peek();
                for (Event e : fresh) {
                    if (e.id <= told) all = false;
                    late.put(e.id, e);
                }
                fresh.clear();
                for (long id : freshLinks) if (id <= told) all = false;
                freshLinks.clear();
                long id = Math.min(a == null ? Long.MAX_VALUE : a.id, Math.min(b == null ? Long.MAX_VALUE : b.id, late.isEmpty() ? Long.MAX_VALUE : late.firstKey()));
                if (id == Long.MAX_VALUE) break;
                Event e = disk.take(id, memory.take(id, null));
                if (!late.isEmpty() && late.firstKey() == id) {
                    Event l = late.pollFirstEntry().getValue();
                    if (e == null || e.statesOff) e = l;
                }
                List<Link> more = links.get(id);
                if (more != null && e.statesOff) {
                    e.links.addAll(0, more);
                    e.statesOff = false;
                }
                told = Math.max(told, id);
                if (!ticks) {
                    if (events == 0) firstTick = e.tick;
                    lastTick = e.tick;
                }
                events++;
                out.write((e.text() + '\n').getBytes(StandardCharsets.UTF_8));
            }
        }
        text = bytes.toByteArray();
        return all;
    }

    /** Came since the last look at them. */
    private final List<Event> fresh = new ArrayList<>();
    private final List<Long> freshLinks = new ArrayList<>();

    private void player(long tick) {
        if (!ticks) firstTick = tick;
        else if (tick != lastTick + 1) problems.add("ticks " + (lastTick + 1) + ".." + (tick - 1) + " are missing");
        ticks = true;
        lastTick = tick;
    }

    /** Events of the minute, or of the segments one after the other, in the order of their numbers. */
    private final class Sorted implements Closeable {
        private final ArrayDeque<Path> left = new ArrayDeque<>();
        private boolean memory;
        private SegmentReader in;
        private final PriorityQueue<Event> near = new PriorityQueue<>(Comparator.comparingLong((Event e) -> e.id));

        Sorted(boolean memory) {
            this.memory = memory && minute != null;
            if (!memory) left.addAll(files);
        }

        private Buf.In next() throws IOException {
            while (true) {
                Buf.In r = in == null ? null : in.next();
                if (r != null) return r;
                close();
                if (memory) {
                    memory = false;
                    in = new SegmentReader(Recording.MINUTE, new ByteArrayInputStream(minute), minute.length, problems);
                } else if (!left.isEmpty()) in = new SegmentReader(left.poll(), problems);
                else return null;
                if (in.head != null && in.head.get("passport") instanceof Map) {
                    @SuppressWarnings("unchecked") Map<String, Object> p = (Map<String, Object>) in.head.get("passport");
                    passport = p;
                }
            }
        }

        Event peek() throws IOException {
            while (near.size() < latest) {
                Buf.In r = next();
                if (r == null) break;
                if (in.type == Format.EVENT) near.add(Event.read(r, in.names));
                else if (in.type == Format.PLAYER) player(PlayerTick.read(r).tick);
                else if (in.type == Format.LINKS) {
                    long event = r.i64();
                    r.i64(); // its tick
                    if (links.putIfAbsent(event, Event.readLinks(r, in.names)) == null) freshLinks.add(event);
                } else if (in.type == Format.LATE) {
                    Event e = Event.read(r, in.names);
                    if (late.putIfAbsent(e.id, e) == null) fresh.add(e);
                }
            }
            return near.peek();
        }

        /** The one with this number if there is one, unless what is known already is better. */
        Event take(long id, Event known) throws IOException {
            Event e = near.peek();
            if (e == null || e.id != id) return known;
            near.poll();
            return known == null || known.statesOff ? e : known;
        }

        @Override
        public void close() throws IOException {
            if (in != null) in.close();
            in = null;
        }
    }

    /** Every event once, whole if it is whole anywhere. */
    void log(OutputStream out) throws IOException {
        InputStream in = new InflaterInputStream(new ByteArrayInputStream(text));
        byte[] some = new byte[1 << 16];
        for (int n; (n = in.read(some)) > 0; ) out.write(some, 0, n);
    }

    void tell(Map<String, Object> manifest, Map<String, Object> otherwise) {
        manifest.put("passport", passport != null ? passport : otherwise);
        manifest.put("firstTick", firstTick);
        manifest.put("lastTick", lastTick);
        manifest.put("events", events);
        manifest.put("problems", problems);
    }
}
