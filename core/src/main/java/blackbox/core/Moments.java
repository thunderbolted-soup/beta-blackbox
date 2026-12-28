package blackbox.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * The folder of moments: what they take, which of them go when that is too much, and which pieces beside them nobody needs
 * any more. The writer's own. Nothing here may stop a recording: what cannot be deleted stays, and is told of.
 */
final class Moments {
    /** Somebody may be copying moments here, first their pieces and then themselves. */
    private static final long OLD = 60 * 60_000;

    private static final class Known {
        long size, modified;
        Set<Path> needs = Collections.emptySet();
    }

    final Path folder;
    private final Path live;
    /** This session. */
    private final String mine;
    private final BiConsumer<String, Throwable> trouble;
    private final Map<Path, Known> known = new HashMap<>();
    /** Pieces of moments that have been deleted here. */
    private final Set<Path> gone = new HashSet<>();
    /** One of them could not be read just now, so nobody knows what it needs. */
    private boolean blind;

    Moments(Path dir, String session, BiConsumer<String, Throwable> trouble) {
        folder = dir.resolve("moments");
        live = dir.resolve("live");
        mine = session + Shared.FOLDER;
        this.trouble = trouble;
    }

    /** A moment with a file NAME.keep beside it stays. */
    static Path markOf(Path moment) {
        return moment.resolveSibling(moment.getFileName() + ".keep");
    }

    private Known known(Path moment) {
        try {
            long size = Files.size(moment), modified = Files.getLastModifiedTime(moment).toMillis();
            Known k = known.get(moment);
            if (k != null && k.size == size && k.modified == modified) return k;
            Known fresh = new Known();
            fresh.size = size;
            fresh.modified = modified;
            known.put(moment, fresh);
            fresh.needs = needs(moment);
            return fresh;
        } catch (NoSuchFileException e) {
            return new Known();
        } catch (IOException e) { // another program has it now
            Known held = known.remove(moment);
            blind = true;
            return held == null ? new Known() : held;
        }
    }

    static Set<Path> needs(Path moment) throws IOException {
        try (ZipFile zip = new ZipFile(moment.toFile())) {
            ZipEntry m = zip.getEntry(Recording.MANIFEST);
            if (m == null) return Collections.emptySet();
            try (InputStream in = zip.getInputStream(m)) {
                return Shared.files(moment, Json.object(new String(Recording.all(in), StandardCharsets.UTF_8)));
            }
        } catch (ZipException | java.io.EOFException | RuntimeException e) { // not a recording, or a spoiled one: nobody will ever read it
            return Collections.emptySet();
        }
    }

    /** A folder with such a name is nobody's moment, and it could not be read ever: nothing would be cleaned for its sake. */
    private List<Path> files() throws IOException {
        List<Path> all = Writer.list(folder, "*.bbx");
        all.removeIf(Files::isDirectory);
        return all;
    }

    private boolean delete(Path file) {
        try {
            Files.deleteIfExists(file);
            return true;
        } catch (IOException e) {
            trouble.accept(file.getFileName().toString(), e);
            return false;
        }
    }

    private static long size(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            return 0;
        }
    }

    /**
     * Oldest moments go first, each with the pieces that only it needs. What is marked stays and is not counted either, nor
     * is what it needs: a long demo would push all the moments out. The newest one stays too, somebody has just asked for it.
     */
    void limit(long bytes) throws IOException {
        blind = false;
        List<Path> all = files(), loose = new ArrayList<>();
        known.keySet().retainAll(all);
        Map<Path, Integer> users = new HashMap<>();
        Set<Path> pinned = new HashSet<>();
        long total = 0;
        for (Path p : all) {
            Known k = known(p);
            for (Path piece : k.needs) users.merge(piece, 1, Integer::sum);
            if (Files.exists(markOf(p))) pinned.addAll(k.needs);
            else {
                loose.add(p);
                total += k.size;
            }
        }
        Map<Path, Long> pieces = new HashMap<>();
        for (Path p : Shared.all(folder)) pieces.put(p, size(p));
        for (Map.Entry<Path, Long> p : pieces.entrySet()) if (users.containsKey(p.getKey()) && !pinned.contains(p.getKey())) total += p.getValue();
        for (Path p : loose) {
            if (total <= bytes || p.equals(all.get(all.size() - 1))) break;
            Known k = known(p);
            total -= k.size; // also when it is read-only or held by another program: newer ones must not go instead of it
            if (!delete(p)) continue;
            for (Path piece : k.needs) {
                if (users.merge(piece, -1, Integer::sum) > 0) continue;
                users.remove(piece);
                gone.add(piece);
                total -= pieces.getOrDefault(piece, 0L);
            }
        }
        if (!blind) clean(pieces.keySet(), users.keySet());
    }

    /** Pieces that no moment names. Those of another game that is running are its own business. */
    private void clean(Collection<Path> pieces, Set<Path> needed) throws IOException {
        Map<Path, Boolean> free = new HashMap<>();
        Set<Path> folders = new TreeSet<>();
        for (Path p : pieces) {
            Path of = p.getParent();
            if (needed.contains(p) || !free.computeIfAbsent(of, this::free)) continue;
            boolean ours = gone.remove(p) || of.getFileName().toString().equals(mine);
            // what the moment that is gone needed goes at once; what nobody is known to have needed only when it has been here for long
            if (!ours && System.currentTimeMillis() - modified(p) < OLD) continue;
            if (delete(p)) folders.add(of);
        }
        for (Path of : folders) {
            if (!Writer.list(of, "*").isEmpty()) continue;
            delete(of);
        }
    }

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return Long.MAX_VALUE;
        }
    }

    private boolean free(Path folder) {
        String name = folder.getFileName().toString();
        return name.equals(mine) || !Writer.inUse(live.resolve(name.substring(0, name.length() - Shared.FOLDER.length())));
    }

    /** Everything about moments that is told to the player. */
    void count(Usage u) throws IOException {
        Set<Path> kept = new HashSet<>(), loose = new HashSet<>();
        for (Path p : files()) {
            Known k = known(p);
            u.newestKept = Files.exists(markOf(p));
            u.newest = p.getFileName().toString();
            if (u.newestKept) {
                u.kept++;
                u.keptBytes += k.size;
                kept.addAll(k.needs);
            } else {
                u.moments++;
                u.momentBytes += k.size;
                loose.addAll(k.needs);
            }
        }
        for (Path p : kept) u.keptBytes += size(p);
        for (Path p : loose) if (!kept.contains(p)) u.momentBytes += size(p);
    }
}
