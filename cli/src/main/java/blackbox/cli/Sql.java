package blackbox.cli;

import blackbox.core.Json;

import java.nio.file.Path;
import java.sql.*;
import java.util.*;
import java.util.regex.Pattern;

/** bbx sql: any question, answered by DuckDB. */
final class Sql {
    private static final int WIDEST = 40;
    /** An endless query must not eat the processor behind a game that is running. */
    static int seconds = 60;

    private Sql() {
    }

    static int run(Path file, String query, blackbox.core.Want want, Page page, boolean json) throws Exception {
        try (Database db = Database.open(file, want); Statement s = db.connection.createStatement()) {
            if (query == null) {
                tables(s, page, json);
                return 0;
            }
            Thread watch = new Thread(() -> {
                try {
                    Thread.sleep(seconds * 1000L);
                    s.cancel();
                } catch (InterruptedException | SQLException e) {
                    // the answer came first
                }
            });
            watch.setDaemon(true);
            watch.start();
            boolean rows;
            try {
                rows = s.execute(query);
            } catch (SQLException e) {
                throw explained(e, db.connection);
            }
            if (!rows) throw new Main.Usage("the query returns no rows; the database is for questions only, start with SELECT");
            long found;
            try (ResultSet r = s.getResultSet()) {
                found = print(r, page, json);
            } catch (SQLException e) { // results are streamed, so a query can also fail here
                throw explained(e, db.connection);
            } finally {
                watch.interrupt();
            }
            if (found == 0) (json ? System.err : Main.out).println(nothing(db.connection, query));
            return 0;
        }
    }

    /** The failed statement is closed, so what follows takes a new one. */
    private static Main.Usage explained(SQLException e, Connection c) throws SQLException {
        String text = Database.first(e);
        String help = "";
        if (text.contains("disabled by configuration") || text.contains("read-only mode") || text.contains("has been locked")) {
            help = "\nA query sees only its own recording: no files, no network, no extensions, no changes";
        } else if (text.contains("INTERRUPT")) {
            help = "\nStopped after " + seconds + " s. Is the recursion endless, or is a join without a condition?";
        } else if (text.contains("Out of Memory")) {
            help = "\nAsk for less: filter by tick, aggregate, or add LIMIT";
        } else if (text.contains("Binder Error") && text.contains("not found")) {
            help = "\nAn event keeps its own details in the JSON column: fields->>'cause'. Text in quotes: 'text', not \"text\"";
        }
        List<String> names = new ArrayList<>();
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT table_name || '(' || string_agg(column_name, ', ' ORDER BY column_index) || ')' "
                + "FROM duckdb_columns() WHERE NOT internal GROUP BY table_name ORDER BY table_name")) {
            while (r.next()) names.add(r.getString(1));
        }
        return new Main.Usage(text + help + "\nTables:\n  " + String.join("\n  ", names) + "\nExamples: docs/QUERIES.md");
    }

    /** "Nothing recorded" and "nothing matched" are different answers. */
    private static String nothing(Connection c, String query) throws SQLException {
        try (Statement s = c.createStatement()) {
            List<String> empty = new ArrayList<>();
            for (String table : names(s)) {
                if (Pattern.compile("\\b" + table + "\\b", Pattern.CASE_INSENSITIVE).matcher(query).find() && count(s, table) == 0) empty.add(table);
            }
            if (!empty.isEmpty()) return "no data: this recording has nothing in " + String.join(", ", empty);
            try (ResultSet r = s.executeQuery("SELECT max(value) FILTER (key = 'firstTick'), max(value) FILTER (key = 'lastTick'), "
                    + "count(*) FILTER (key LIKE 'problems.%') FROM meta")) {
                r.next();
                return "no rows match; the recording covers ticks " + r.getString(1) + ".." + r.getString(2) + (r.getLong(3) == 0 ? ""
                        : "; it has " + r.getLong(3) + " problems, see: SELECT * FROM meta WHERE key LIKE 'problems.%'");
            }
        }
    }

    private static List<String> names(Statement s) throws SQLException {
        List<String> names = new ArrayList<>();
        try (ResultSet r = s.executeQuery("SELECT table_name FROM duckdb_tables() WHERE NOT internal ORDER BY table_name")) {
            while (r.next()) names.add(r.getString(1));
        }
        return names;
    }

    private static long count(Statement s, String table) throws SQLException {
        try (ResultSet r = s.executeQuery("SELECT count(*) FROM \"" + table + "\"")) {
            r.next();
            return r.getLong(1);
        }
    }

    /** What there is to ask about. */
    private static void tables(Statement s, Page page, boolean json) throws SQLException {
        for (String table : names(s)) {
            Map<String, Object> columns = new LinkedHashMap<>();
            try (ResultSet r = s.executeQuery("SELECT column_name, CASE WHEN data_type LIKE 'ENUM%' THEN 'LEVEL' ELSE data_type END "
                    + "FROM duckdb_columns() WHERE NOT internal AND table_name = '" + table + "' ORDER BY column_index")) {
                while (r.next()) columns.put(r.getString(1), r.getString(2));
            }
            long rows = count(s, table);
            if (json) page.row(Json.write(Main.ordered("table", table, "rows", rows, "columns", columns)));
            else page.row(table + ", " + rows + " rows: " + String.join(", ", columns.entrySet().stream().map(c -> c.getKey() + " " + c.getValue()).toList()));
        }
        if (!json) page.row("Examples: docs/QUERIES.md");
    }

    private static long print(ResultSet r, Page page, boolean json) throws SQLException {
        ResultSetMetaData about = r.getMetaData();
        int n = about.getColumnCount();
        String[] names = new String[n];
        Set<String> met = new HashSet<>();
        for (int i = 0; i < n; i++) {
            String name = about.getColumnLabel(i + 1);
            names[i] = name;
            for (int k = 2; !met.add(names[i]); k++) names[i] = name + "_" + k;
        }
        List<String[]> table = new ArrayList<>(List.<String[]>of(names));
        long found = 0;
        while (r.next()) {
            found++;
            if (page.wanted()) {
                String[] cells = new String[n];
                for (int i = 0; i < n; i++) cells[i] = json ? Json.write(names[i]) + ":" + json(r.getObject(i + 1)) : text(r.getObject(i + 1));
                if (json) Main.out.println(Mappings.readable("{" + String.join(",", cells) + "}"));
                else table.add(cells);
            }
            if (!page.count()) break;
        }
        if (!json && table.size() > 1) {
            int[] width = new int[n];
            for (String[] row : table) for (int i = 0; i < n; i++) if (row[i].length() <= WIDEST) width[i] = Math.max(width[i], row[i].length());
            for (String[] row : table) {
                StringBuilder line = new StringBuilder();
                for (int i = 0; i < n; i++) line.append(row[i]).append(" ".repeat(i == n - 1 ? 0 : Math.max(0, width[i] - row[i].length()) + 2));
                Main.out.println(line);
            }
        }
        return found;
    }

    /** Numbers in full: the shortest text that reads back to the same bits, as in bbx track --json. */
    private static String text(Object v) throws SQLException {
        Object p = plain(v);
        String s = p == null ? "NULL" : p instanceof Map || p instanceof List ? Json.write(p) : p.toString();
        return Mappings.readable(s.replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t"));
    }

    private static String json(Object v) throws SQLException {
        return v instanceof org.duckdb.JsonNode ? v.toString() : Json.write(plain(v));
    }

    private static Object plain(Object v) throws SQLException {
        if (v == null || v instanceof Number || v instanceof Boolean) return v;
        if (v instanceof java.sql.Array a) return plain(Arrays.asList((Object[]) a.getArray()));
        if (v instanceof org.duckdb.DuckDBStruct s) return plain(s.getMap());
        if (v instanceof List<?> l) {
            List<Object> list = new ArrayList<>();
            for (Object o : l) list.add(plain(o));
            return list;
        }
        if (v instanceof Map<?, ?> m) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : m.entrySet()) map.put(String.valueOf(e.getKey()), plain(e.getValue()));
            return map;
        }
        return v.toString();
    }
}
