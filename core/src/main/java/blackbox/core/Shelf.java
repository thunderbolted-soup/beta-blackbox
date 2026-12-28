package blackbox.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** The saved recordings, for whoever wants to find one and to throw others away. */
public final class Shelf {
    /** One moment or demo. */
    public static final class Item {
        public final Path file;
        /** Milliseconds; of a spoiled one, when the file was changed. */
        public long when;
        /** "damage+key". */
        public String reason = "";
        public long firstTick, lastTick;
        /** Null, or why it cannot be read. */
        public String broken;
        /** Pieces beside it that are not there. */
        public int lost;
        private long bytes, modified;
        private Set<Path> needs = Collections.emptySet();

        Item(Path file) {
            this.file = file;
        }

        @Override
        public String toString() {
            return file.toString();
        }

        public String name() {
            return file.getFileName().toString();
        }

        /** It is not deleted when the room is used up. */
        public boolean kept() {
            return Files.exists(Moments.markOf(file));
        }

        /** With what lies beside it: so much one file with all of it takes. */
        public long bytes() {
            long sum = bytes;
            for (Path p : needs) sum += size(p);
            return sum;
        }

        /** None of what it needs lies beside it. */
        public boolean whole() {
            return needs.isEmpty();
        }
    }

    private static final Map<Path, Item> KNOWN = new HashMap<>();

    private Shelf() {
    }

    private static long size(Path p) {
        try {
            return Files.size(p);
        } catch (IOException e) {
            return 0;
        }
    }

    /** The newest first. What has not changed since the last time is not looked into again. */
    public static synchronized List<Item> all(Path moments) throws IOException {
        List<Item> all = new ArrayList<>();
        if (!Files.isDirectory(moments)) return all;
        List<Path> files = Writer.list(moments, "*.bbx");
        KNOWN.keySet().retainAll(files);
        Set<Path> there = new HashSet<>(Shared.all(moments));
        for (Path f : files) {
            long bytes = size(f), modified = 0;
            try {
                modified = Files.getLastModifiedTime(f).toMillis();
            } catch (IOException e) { // it goes just now
            }
            Item i = KNOWN.get(f);
            if (i == null || i.bytes != bytes || i.modified != modified) {
                i = look(f);
                i.bytes = bytes;
                i.modified = modified;
                if (i.broken != null) i.when = modified;
                KNOWN.put(f, i);
            }
            i.lost = 0;
            for (Path p : i.needs) if (!there.contains(p)) i.lost++;
            all.add(i);
        }
        all.sort((a, b) -> a.when != b.when ? Long.compare(b.when, a.when) : b.name().compareTo(a.name()));
        return all;
    }

    private static Item look(Path file) {
        Item i = new Item(file);
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry m = zip.getEntry(Recording.MANIFEST);
            if (m == null) throw new IOException("there is no " + Recording.MANIFEST + " in it");
            Map<String, Object> all = Json.object(new String(Recording.all(zip.getInputStream(m)), StandardCharsets.UTF_8));
            i.when = ((Number) all.get("savedMillis")).longValue();
            i.reason = String.valueOf(all.get("reason"));
            i.firstTick = ((Number) all.get("firstTick")).longValue();
            i.lastTick = ((Number) all.get("lastTick")).longValue();
            i.needs = Shared.files(file, all);
        } catch (IOException | RuntimeException e) {
            i.broken = e.getMessage() == null ? e.toString() : e.getMessage();
        }
        return i;
    }

    // ---- what one sees of it in the list

    /** How it went for the player. */
    public static final class Story {
        /** The death, or else the last damage, or null. */
        public Event end;
        /** How often the player was hurt. */
        public int hits;
        /** The last picture, or null. */
        public byte[] picture;
    }

    private static final Pattern LINE = Pattern.compile("e(\\d+) t=(-?\\d+) +([A-Z]+) +damage +(hit|death|unexplained) +(player#?\\S*) +(.*)");
    private static final Pattern FIELD = Pattern.compile("(\\w+)=(\\S*)"), SCREEN = Pattern.compile("screens/t(\\d+)_.*\\.png");

    /** Reads all that happened: some hundredths of a second, for a long demo more. */
    public static Story story(Path file) throws IOException {
        Story s = new Story();
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry log = zip.getEntry(Recording.LOG), shot = null;
            if (log != null) try (BufferedReader in = new BufferedReader(new InputStreamReader(zip.getInputStream(log), StandardCharsets.UTF_8), 1 << 16)) {
                for (String line; (line = in.readLine()) != null; ) {
                    if (!line.contains(" damage ") || !line.contains(" player")) continue;
                    Matcher m = LINE.matcher(line);
                    if (!m.matches()) continue;
                    boolean death = m.group(4).equals("death");
                    if (!death) s.hits++;
                    if (s.end != null && s.end.name.equals("death") && !death) continue;
                    Event e = new Event(Level.valueOf(m.group(3)), "damage", m.group(4), m.group(5));
                    e.id = Long.parseLong(m.group(1));
                    e.tick = Long.parseLong(m.group(2));
                    for (Matcher f = FIELD.matcher(m.group(6)); f.find() && !f.group(1).equals("stack"); ) e.with(f.group(1), f.group(2));
                    s.end = e;
                }
            }
            long last = -1;
            for (ZipEntry e : Collections.list(zip.entries())) {
                Matcher m = SCREEN.matcher(e.getName());
                if (!m.matches() || Long.parseLong(m.group(1)) < last) continue;
                last = Long.parseLong(m.group(1));
                shot = e;
            }
            if (shot != null) s.picture = Recording.all(zip.getInputStream(shot));
        }
        return s;
    }

    // ---- what one does with it

    /** Marks it, or takes the mark away. */
    public static void keep(Item i, boolean on) throws IOException {
        Path mark = Moments.markOf(i.file);
        if (on && !Files.exists(mark)) Files.createFile(mark);
        else if (!on) Files.deleteIfExists(mark);
    }

    /** Pieces that no other recording needs. Nothing when one of the others cannot be read just now: nobody knows what that one needs. */
    private static synchronized Set<Path> alone(Item i) throws IOException {
        Set<Path> mine = new HashSet<>(i.needs);
        if (mine.isEmpty()) return mine;
        for (Path f : Writer.list(i.file.getParent(), "*.bbx")) {
            if (f.equals(i.file)) continue;
            try {
                mine.removeAll(Moments.needs(f));
            } catch (IOException e) {
                return Collections.emptySet();
            }
        }
        return mine;
    }

    /** How much room there is more when it is gone. */
    public static long frees(Item i) throws IOException {
        long sum = i.bytes;
        for (Path p : alone(i)) sum += size(p);
        return sum;
    }

    /** For good: with its mark and with the pieces that only it needs. What cannot be deleted stops it, pieces go at the next cleaning. */
    public static void delete(Item i) throws IOException {
        Set<Path> pieces = alone(i);
        Files.deleteIfExists(i.file);
        Files.deleteIfExists(Moments.markOf(i.file));
        Set<Path> folders = new HashSet<>();
        for (Path p : pieces) try {
            Files.deleteIfExists(p);
            folders.add(p.getParent());
        } catch (IOException e) { // another program has it
        }
        for (Path f : folders) if (Writer.list(f, "*").isEmpty()) Files.deleteIfExists(f);
    }

    /** All of it as one file in a folder beside the moments. @return that file */
    public static Path export(Item i) throws IOException {
        Path folder = i.file.toAbsolutePath().getParent().resolveSibling("exported");
        Files.createDirectories(folder);
        Path to = folder.resolve(i.name());
        for (int n = 2; Files.exists(to); n++) to = folder.resolve(i.name().replaceFirst("\\.bbx$", "-" + n + ".bbx"));
        Export.whole(i.file, to);
        return to;
    }
}
