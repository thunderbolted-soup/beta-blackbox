package blackbox.cli;

import blackbox.core.*;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.*;
import java.util.*;
import java.util.regex.Pattern;
import org.duckdb.DuckDBAppender;
import org.duckdb.DuckDBConnection;

/**
 * The recording as a DuckDB database, open for questions only. A .bbx keeps its database beside it, in NAME.bbx.duckdb,
 * which can be deleted at any time. A live folder is loaded into memory: it changes, and the game deletes old session
 * folders itself, where a file held open by us would make it fail.
 */
final class Database implements AutoCloseable {
    /** Raise when the same recording must give different tables. New columns are noticed without it. */
    private static final int BUILD = 2;
    private static final Pattern OURS = Pattern.compile("(.+\\.bbx)\\.duckdb(\\.\\d+\\.part)?(\\.wal)?");
    private static final List<String> FIXED = List.of(
            "CREATE TYPE level AS ENUM ('ERROR', 'WARN', 'INFO', 'DEBUG', 'TRACE')",
            "CREATE TABLE events (id BIGINT, tick BIGINT, frame INTEGER, level level, category VARCHAR, name VARCHAR, who VARCHAR, "
                    + "fields JSON, text VARCHAR)",
            "CREATE TABLE links (tick BIGINT, effect BIGINT, cause BIGINT, kind VARCHAR, field VARCHAR)",
            "CREATE TABLE meta (key VARCHAR, value VARCHAR)");

    final Connection connection;
    /** How long building took, or -1 when a ready database was used. */
    final long builtMillis;
    private final Path temporary;

    private Database(Connection connection, long builtMillis, Path temporary) {
        this.connection = connection;
        this.builtMillis = builtMillis;
        this.temporary = temporary;
    }

    static Path beside(Path recording) {
        return recording.resolveSibling(recording.getFileName() + ".duckdb");
    }

    static Database open(Path recording) throws Exception {
        return open(recording, blackbox.core.Want.ALL);
    }

    static Database open(Path recording, blackbox.core.Want want) throws Exception {
        long start = System.nanoTime();
        if (Files.isDirectory(recording) || want != blackbox.core.Want.ALL) { // a part is not kept: the next question will be about another
            Recording r = Main.read(recording, want);
            Connection c = connect("", false);
            fill(c, r, "in memory");
            lock(c);
            return new Database(c, millis(start), null);
        }
        Path file = beside(recording);
        String print = fingerprint(recording);
        if (Files.exists(file)) {
            Connection c = null;
            try {
                c = connect(file.toString(), true);
                if (print.equals(built(c))) {
                    lock(c);
                    return new Database(c, -1, null);
                }
            } catch (SQLException e) {
                // broken, or made by another version of DuckDB: build again
            }
            if (c != null) c.close();
        }
        sweep(recording);
        Recording r = Main.read(recording);
        Path part = file.resolveSibling(file.getFileName() + "." + ProcessHandle.current().pid() + ".part");
        try {
            Files.deleteIfExists(part);
            try (Connection c = connect(part.toString(), false)) {
                fill(c, r, print);
            }
        } catch (SQLException e) {
            Files.deleteIfExists(part);
            throw new Main.Usage("cannot write the database beside the recording: " + first(e)
                    + "\nCopy the recording to a folder with free space where you can write, and ask there");
        }
        Path use = part;
        try {
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
            use = file;
        } catch (IOException e) {
            // another bbx still reads the old one: answer from ours and throw it away
        }
        Connection c = connect(use.toString(), true);
        lock(c);
        return new Database(c, millis(start), use == part ? part : null);
    }

    @Override
    public void close() throws Exception {
        connection.close();
        if (temporary != null) Files.deleteIfExists(temporary);
    }

    static String first(SQLException e) {
        return String.valueOf(e.getMessage()).strip();
    }

    private static long millis(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }

    /** A query must not reach anything but its recording: no files, no network, no extensions, nothing spilled to disk. */
    private static Connection connect(String file, boolean readOnly) throws SQLException {
        Properties p = new Properties();
        p.setProperty("enable_external_access", "false");
        p.setProperty("autoinstall_known_extensions", "false");
        p.setProperty("autoload_known_extensions", "false");
        p.setProperty("temp_directory", "");
        p.setProperty("memory_limit", "1GB");
        if (readOnly) p.setProperty("duckdb.read_only", "true");
        return DriverManager.getConnection("jdbc:duckdb:" + file, p);
    }

    private static void lock(Connection c) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.execute("SET lock_configuration = true");
        }
    }

    private static String fingerprint(Path recording) throws IOException {
        BasicFileAttributes a = Files.readAttributes(recording, BasicFileAttributes.class);
        StringBuilder tables = new StringBuilder(String.join(";", FIXED));
        for (Tables t : Tables.of(null)) tables.append(';').append(t.ddl());
        return BUILD + " size=" + a.size() + " modified=" + a.lastModifiedTime().toInstant() + " beside=" + blackbox.core.Export.beside(recording) + " tables="
                + Integer.toHexString(tables.toString().hashCode());
    }

    private static String built(Connection c) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT value FROM meta WHERE key = 'bbx.built'")) {
            return r.next() ? r.getString(1) : null;
        }
    }

    private static void fill(Connection c, Recording r, String print) throws SQLException {
        List<Tables> tables = Tables.of(r);
        try (Statement s = c.createStatement()) {
            for (String ddl : FIXED) s.execute(ddl);
            for (Tables t : tables) s.execute(t.ddl());
        }
        for (Tables t : tables) {
            try (DuckDBAppender a = appender(c, t.name())) {
                for (Object row : t.rows()) {
                    a.beginRow();
                    put(a, t.tick(r, row));
                    for (Field f : t.columns()) if (!f.getName().equals("tick")) put(a, Tables.value(row, f));
                    a.endRow();
                }
            }
        }
        try (DuckDBAppender a = appender(c, "events"); DuckDBAppender l = appender(c, "links")) {
            for (Event e : r.events) {
                a.beginRow();
                a.append(e.id).append(e.tick).append(e.frame).append(e.level.name()).append(e.category).append(e.name).append(e.who)
                        .append(Json.write(e.fields)).append(e.text());
                a.endRow();
                for (Link link : e.links) {
                    l.beginRow();
                    l.append(e.tick).append(e.id);
                    put(l, link.event < 0 ? null : link.event); // null: there was a cause, but its level was off
                    l.append(link.kind.name().toLowerCase(Locale.ROOT));
                    put(l, link.field);
                    l.endRow();
                }
            }
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        if (r.manifest != null) flatten("", r.manifest, meta);
        if (r.passport != null) flatten("passport", r.passport, meta);
        if (r.levels != null) flatten("levels", r.levels, meta);
        meta.keySet().removeIf(k -> k.equals("problems") || k.startsWith("problems.")); // the reader's own list is newer
        flatten("problems", r.problems, meta);
        flatten("screens", r.screens, meta);
        meta.put("firstTick", r.firstTick());
        meta.put("lastTick", r.lastTick());
        meta.put("segments", r.segments);
        meta.put("bbx.built", print);
        try (DuckDBAppender a = appender(c, "meta")) {
            for (Map.Entry<String, Object> m : meta.entrySet()) {
                a.beginRow();
                a.append(m.getKey());
                put(a, m.getValue() == null ? null : m.getValue().toString());
                a.endRow();
            }
        }
    }

    private static DuckDBAppender appender(Connection c, String table) throws SQLException {
        return ((DuckDBConnection) c).createAppender("main", table);
    }

    private static void put(DuckDBAppender a, Object v) throws SQLException {
        if (v == null) a.appendNull();
        else if (v instanceof Double d) a.append(d.doubleValue());
        else if (v instanceof Float f) a.append(f.floatValue());
        else if (v instanceof Long l) a.append(l.longValue());
        else if (v instanceof Boolean b) a.append(b.booleanValue());
        else if (v instanceof Integer || v instanceof Short || v instanceof Byte) a.append(((Number) v).intValue());
        else a.append(v instanceof Map || v instanceof Iterable ? Json.write(v) : v.toString());
    }

    private static void flatten(String key, Object v, Map<String, Object> into) {
        String dot = key.isEmpty() ? "" : key + ".";
        if (v instanceof Map<?, ?> m) m.forEach((k, inner) -> flatten(dot + k, inner, into));
        else if (v instanceof List<?> l) for (int i = 0; i < l.size(); i++) flatten(dot + i, l.get(i), into);
        else into.put(key, v);
    }

    /** Databases whose recording is gone, and halves left by a killed bbx. Only files that bbx itself made. */
    private static void sweep(Path recording) throws IOException {
        Path dir = recording.toAbsolutePath().getParent();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*.bbx.duckdb*")) {
            for (Path p : files) {
                var m = OURS.matcher(p.getFileName().toString());
                if (!m.matches()) continue;
                boolean orphan = !Files.exists(p.resolveSibling(m.group(1)));
                boolean half = m.group(2) != null && Files.getLastModifiedTime(p).toMillis() < System.currentTimeMillis() - 3_600_000;
                if (orphan || half) p.toFile().delete(); // one in use stays until next time
            }
        }
    }
}
