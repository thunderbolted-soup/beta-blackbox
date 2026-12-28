package blackbox.core;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What the moments of one session have in common, docs/adr/0018: a folder of pieces beside them, moments/SESSION.chunks. A
 * piece is a segment in its own right, it is written once, gets its name when all of it is on the disk, and never changes;
 * a moment names those it needs. So whatever happens to a piece, or while one is written, costs nobody else anything. If
 * nothing can be put here a moment is made whole, as it was before there was this folder.
 *
 * <pre>
 * seg-000012.bbs                  ten seconds, the same file as in the black box
 * bodies-000003.bbs               chunks that are in none of the segments, written for the third moment
 * minute-00000120-00000171.bbs    pieces of the detailed minute, by their numbers
 * </pre>
 */
final class Shared {
    static final String FOLDER = ".chunks";
    /** Nothing else is ever read or deleted, whatever a file says that somebody was given. */
    private static final Pattern PIECE = Pattern.compile("(seg|bodies|minute)-[0-9]+(-[0-9]+)?\\.bbs(\\.part)?"), NAME = Pattern.compile("[0-9A-Za-z_-]+\\.chunks");

    static boolean isPiece(Path file) {
        return PIECE.matcher(file.getFileName().toString()).matches();
    }

    private static final class Piece {
        final String name;
        long size, modified;
        /** Of bodies: what is in it, and how many bytes each takes. */
        final Map<Body.Print, Integer> bodies = new HashMap<>();
        /** Of the minute. */
        long first, last;

        Piece(String name) {
            this.name = name;
        }
    }

    interface Content {
        void write(OutputStream out) throws IOException;
    }

    private final Path folder;
    private final Map<String, Piece> pieces = new LinkedHashMap<>();
    /** The files of the minute that follow on one another, the last one last. */
    private final List<Piece> chain = new ArrayList<>();
    private int count;

    Shared(Path moments, String session) {
        folder = moments.resolve(session + FOLDER);
    }

    String folder() {
        return folder.getFileName().toString();
    }

    private Piece put(String name, Content content) throws IOException {
        Files.createDirectories(folder);
        Path file = folder.resolve(name), part = folder.resolve(name + ".part");
        try {
            write(part, content);
            Files.move(part, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(part);
            } catch (IOException ignored) { // somebody holds it, it goes at the next cleaning
            }
            throw e;
        }
        Piece p = new Piece(name);
        p.size = Files.size(file);
        p.modified = Files.getLastModifiedTime(file).toMillis();
        pieces.put(name, p);
        return p;
    }

    /** All of it is on the disk when this returns, not in the memory of the system: a name given to it then stays true without power too. */
    static void write(Path file, Content content) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            OutputStream out = new BufferedOutputStream(Channels.newOutputStream(channel), 1 << 16);
            content.write(out);
            out.flush();
            channel.force(true);
        }
    }

    /** Whether it is still there as it was written. Then it can be named once more, even when somebody else is reading it. */
    private boolean whole(Piece p) {
        if (p == null) return false;
        Path file = folder.resolve(p.name);
        try {
            if (Files.size(file) == p.size && Files.getLastModifiedTime(file).toMillis() == p.modified) return true;
        } catch (IOException ignored) {
        }
        pieces.remove(p.name);
        chain.clear();
        return false;
    }

    /** What the cleaning took away is not held in memory either: the names of its chunks are most of it. */
    void forgetDeleted() {
        for (Piece p : new ArrayList<>(pieces.values())) if (!Files.exists(folder.resolve(p.name))) whole(p);
    }

    int known() {
        return pieces.size();
    }

    /** One that was spoiled is written again, for the older moments too. */
    String segment(Path live) throws IOException {
        String name = live.getFileName().toString();
        if (!whole(pieces.get(name))) put(name, out -> Files.copy(live, out));
        return name;
    }

    /**
     * Files that have all these bodies. One that was written for an earlier moment is taken when this one needs at least half
     * of it: otherwise a few chunks of the morning would keep all of it on the disk until the evening.
     */
    List<String> bodies(Map<Body.Print, Body> needed, java.util.function.Function<Collection<Body>, Content> file) throws IOException {
        List<String> names = new ArrayList<>();
        Map<Body.Print, Body> left = new HashMap<>(needed);
        List<Piece> newest = new ArrayList<>(pieces.values());
        Collections.reverse(newest);
        for (Piece p : newest) {
            if (p.bodies.isEmpty()) continue;
            long used = 0;
            for (Map.Entry<Body.Print, Integer> b : p.bodies.entrySet()) if (left.containsKey(b.getKey())) used += b.getValue();
            if (used * 2 < p.size || !whole(p)) continue;
            left.keySet().removeAll(p.bodies.keySet());
            names.add(p.name);
        }
        if (left.isEmpty()) return names;
        Piece p = put(String.format("bodies-%06d.bbs", ++count), file.apply(left.values()));
        for (Body b : left.values()) p.bodies.put(b.print, b.packed.length);
        names.add(p.name);
        return names;
    }

    /**
     * Files with the pieces of the detailed minute from one number to another. They have to follow on one another, for what
     * is in them is told by its difference from what was before.
     *
     * @param file writes those from one number to another
     */
    List<String> minute(long first, long last, java.util.function.BiFunction<Long, Long, Content> file) throws IOException {
        List<String> names = new ArrayList<>();
        for (Piece p : new ArrayList<>(chain)) if (!whole(p)) break; // that has cleared the chain
        while (!chain.isEmpty() && (chain.get(0).last - Math.max(first, chain.get(0).first) + 1) * 2 < chain.get(0).last - chain.get(0).first + 1) chain.remove(0);
        long from = chain.isEmpty() ? last + 1 : chain.get(0).first, to = chain.isEmpty() ? last : chain.get(chain.size() - 1).last;
        if (from > first) chain.add(0, minutes(first, from - 1, file));
        if (to < last) chain.add(minutes(to + 1, last, file));
        for (Piece p : chain) names.add(p.name);
        return names;
    }

    private Piece minutes(long first, long last, java.util.function.BiFunction<Long, Long, Content> file) throws IOException {
        Piece p = put(String.format("minute-%08d-%08d.bbs", first, last), file.apply(first, last));
        p.first = first;
        p.last = last;
        return p;
    }

    // ---- reading

    /** What stands in the manifest. */
    static Map<String, Object> manifest(String folder, Collection<String> files) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("folder", folder);
        m.put("files", new ArrayList<>(files));
        return m;
    }

    /** The files that this moment needs besides itself, there or not; none when it is whole. */
    static Set<Path> files(Path moment, Map<String, Object> manifest) {
        Set<Path> files = new java.util.TreeSet<>();
        Object shared = manifest == null ? null : manifest.get("shared");
        if (!(shared instanceof Map)) return files;
        Object folder = ((Map<?, ?>) shared).get("folder"), names = ((Map<?, ?>) shared).get("files");
        if (!(names instanceof List) || !NAME.matcher(String.valueOf(folder)).matches()) return files;
        Path at = moment.resolveSibling((String) folder);
        for (Object name : (List<?>) names) if (PIECE.matcher(String.valueOf(name)).matches()) files.add(at.resolve((String) name));
        return files;
    }

    /** All the pieces in all the folders beside the moments. */
    static List<Path> all(Path moments) throws IOException {
        List<Path> all = new ArrayList<>();
        for (Path folder : Writer.list(moments, "*" + FOLDER)) {
            if (!NAME.matcher(folder.getFileName().toString()).matches()) continue;
            try {
                for (Path p : Writer.list(folder, "*")) if (isPiece(p)) all.add(p);
            } catch (IOException | java.nio.file.DirectoryIteratorException e) { // not to be looked into now: then nothing in it is deleted either
            }
        }
        return all;
    }
}
