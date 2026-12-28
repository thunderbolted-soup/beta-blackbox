package blackbox.cli;

import static org.junit.jupiter.api.Assertions.*;

import blackbox.core.*;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class SqlTest extends Asking {
    static final int TICKS = 12_000, PLANTED = 7_300;
    static final String ODD_FALL = """
            SELECT tick, fall, before FROM (
              SELECT tick, fall, ground, lag(fall) OVER (ORDER BY tick) AS before FROM player_ticks)
            WHERE ground AND fall > before ORDER BY tick""";

    /** Ten minutes of falling and landing with honest physics, and one tick where the fall grows on the ground. */
    static void walk(Recorder r, PlayerTick p, int t) {
        int phase = t % 40; // twelve ticks in the air of every forty
        p.x = t / 3.0;
        p.feetY = 64 + Math.sin(t);
        p.y = p.feetY + 1.62;
        p.vy = -0.0784000015258789;
        p.ground = phase >= 12;
        p.fall = p.ground ? 0 : phase * 0.3f;
        if (t >= PLANTED && t < PLANTED + 3) {
            p.ground = true;
            p.fall = (t - PLANTED + 1) * 0.7f;
        }
        if (phase == 12) r.event(new Event(Level.INFO, "move", "land", "player#1").with("fell", 3.3));
    }

    @Test
    void findsTheFallThatGrowsOnTheGroundInTenMinutes() throws Exception {
        assertEquals(20, PLANTED % 40);
        Path file = moment(TICKS, SqlTest::walk);
        long start = System.nanoTime();
        String answer = ask("sql", file, ODD_FALL);
        long built = System.nanoTime();
        assertEquals("""
                tick  fall  before
                7300  0.7   0.0
                7301  1.4   0.7
                7302  2.1   1.4
                """, answer.replaceAll(" +\n", "\n").replace("2.1000001", "2.1"));
        assertEquals(answer, ask("sql", file, ODD_FALL));
        System.out.printf("ten minutes: first answer %d ms with building, second %d ms, database %d KB%n", (built - start) / 1_000_000,
                (System.nanoTime() - built) / 1_000_000, Files.size(Database.beside(file)) >> 10);
    }

    /** Every field of every tick: odd doubles, negative zero, the smallest number, infinity. */
    @Test
    void numbersAreTheSameBitsAsInTheRecordingAndInTrack() throws Exception {
        double[] odd = {-0.0, Double.MIN_VALUE, Double.MAX_VALUE, Math.nextUp(64.1), 1 / 3.0, Double.POSITIVE_INFINITY, Double.NaN};
        Random random = new Random(1);
        Path file = moment(500, (r, p, t) -> {
            p.x = t < odd.length ? odd[t] : Double.longBitsToDouble(random.nextLong() & ~(1L << 62));
            p.y = random.nextGaussian();
            p.vy = -random.nextDouble() * 1e-9;
            p.fall = t % 2 == 0 ? random.nextFloat() : Float.MIN_VALUE;
            r.event(new Event(Level.INFO, "test", "number", "player#1").with("real", p.x).with("n", Long.MAX_VALUE - t));
        });
        Recording r = Recording.open(file);
        try (Database db = Database.open(file); Statement s = db.connection.createStatement()) {
            ResultSet rows = s.executeQuery("SELECT * FROM player_ticks ORDER BY tick");
            for (PlayerTick p : r.players) {
                assertTrue(rows.next());
                for (String field : PlayerTick.FIELDS) assertSame(p.get(field), rows.getObject(field), field + " at " + p.tick);
            }
            assertFalse(rows.next());
            rows = s.executeQuery("SELECT (fields->>'real')::DOUBLE, (fields->>'n')::BIGINT FROM events ORDER BY id");
            for (Event e : r.events) {
                assertTrue(rows.next());
                assertSame(e.fields.get("real"), rows.getObject(1), "real of e" + e.id);
                assertEquals(e.fields.get("n"), rows.getObject(2));
            }
        }
        String fields = String.join(",", PlayerTick.FIELDS);
        String track = ask("track", file, "--fields", fields, "--json", "--limit", 1000);
        assertEquals(500, track.lines().count());
        assertEquals(track, ask("sql", file, "SELECT tick, " + fields + " FROM player_ticks ORDER BY tick", "--json", "--limit", 1000));
    }

    static void assertSame(Object a, Object b, String where) {
        if (a instanceof Double d && !d.isNaN()) assertEquals(Double.doubleToRawLongBits(d), Double.doubleToRawLongBits((Double) b), where);
        else if (a instanceof Float f && !f.isNaN()) assertEquals(Float.floatToRawIntBits(f), Float.floatToRawIntBits((Float) b), where);
        else assertEquals(a, b, where);
    }

    @Test
    void theDatabaseIsRebuiltWhenDeletedStaleOrBroken() throws Exception {
        Path file = moment(100, SqlTest::walk), db = Database.beside(file);
        String query = "SELECT count(*) AS n, sum(x) AS x FROM player_ticks", answer = ask("sql", file, query);
        try (Database ready = Database.open(file)) {
            assertEquals(-1, ready.builtMillis);
        }
        Files.delete(db);
        assertEquals(answer, ask("sql", file, query));

        Files.setLastModifiedTime(file, FileTime.from(Instant.now().plusSeconds(60)));
        try (Database again = Database.open(file)) {
            assertTrue(again.builtMillis >= 0);
        }
        Files.writeString(db, "not a database");
        assertEquals(answer, ask("sql", file, query));

        Path orphan = db.resolveSibling("gone.bbx.duckdb"), other = db.resolveSibling("notes.duckdb");
        Files.writeString(orphan, "");
        Files.writeString(other, "");
        Files.delete(db);
        ask("sql", file, query);
        assertFalse(Files.exists(orphan));
        assertTrue(Files.exists(other));
        try (var all = Files.list(file.getParent())) {
            assertEquals(4, all.count()); // the moment, its database, notes.duckdb, and the folder with the pieces of the moment
        }
    }

    @Test
    void aDatabaseInUseDoesNotStopTheNextQuestion() throws Exception {
        Path file = moment(100, SqlTest::walk);
        String query = "SELECT max(tick) AS t FROM player_ticks";
        ask("sql", file, query);
        Process other = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Djava.library.path=" + System.getProperty("java.library.path"), "-cp", System.getProperty("java.class.path"),
                Holder.class.getName(), file.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try {
            assertEquals('r', other.getInputStream().read());
            Files.setLastModifiedTime(file, FileTime.from(Instant.now().plusSeconds(60)));
            assertEquals("t\n100\n", ask("sql", file, query));
        } finally {
            other.getOutputStream().close();
            other.waitFor();
        }
        try (var all = Files.list(file.getParent())) {
            assertEquals(3, all.count()); // the moment, its pieces, its database
        }
    }

    /** Another bbx in the middle of its answer. */
    public static final class Holder {
        public static void main(String[] args) throws Exception {
            try (Database db = Database.open(Path.of(args[0]))) {
                System.out.print("r");
                System.out.flush();
                System.in.read();
            }
        }
    }

    @Test
    void aGrowingFolderIsReadAfreshAndNothingIsPutIntoIt() throws Exception {
        Recorder r = new Recorder(dir, Map.of(), Settings.defaults(), t -> fail(t));
        String query = "SELECT count(*) AS n FROM player_ticks";
        long before = 0;
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < 50; i++) {
                r.beginTick();
                r.player(new PlayerTick());
                r.endTick();
            }
            Thread.sleep(1500); // blocks reach the disk once a second
            Path session;
            try (var all = Files.list(dir.resolve("live"))) {
                session = all.findFirst().orElseThrow();
            }
            long now = Long.parseLong(ask("sql", session, query).split("\n")[1]);
            assertTrue(now > before, before + " then " + now);
            before = now;
            try (var all = Files.list(session)) {
                assertTrue(all.allMatch(p -> p.toString().endsWith(".bbs") || p.endsWith("lock")));
            }
        }
        r.close();
        try (var all = Files.list(dir.resolve("live"))) {
            assertEquals(1, all.count());
        }
    }

    /** What the game was killed in the middle of is still answered, and the damage can be asked about. */
    @Test
    void aCutOffRecordingSaysSo() throws Exception {
        Recorder r = new Recorder(dir, Map.of(), Settings.defaults(), t -> fail(t));
        for (int i = 0; i < 50; i++) {
            r.beginTick();
            r.player(new PlayerTick());
            r.endTick();
        }
        Thread.sleep(1500);
        r.beginTick();
        r.player(new PlayerTick());
        r.endTick();
        r.close();
        Path session;
        try (var all = Files.list(dir.resolve("live"))) {
            session = all.findFirst().orElseThrow();
        }
        Path segment = session.resolve("seg-000001.bbs");
        byte[] whole = Files.readAllBytes(segment);
        Files.write(segment, Arrays.copyOf(whole, whole.length - 5));
        assertEquals("n\n50\n", ask("sql", session, "SELECT count(*) AS n FROM player_ticks"));
        assertTrue(ask("sql", session, "SELECT value FROM meta WHERE key LIKE 'problems.%'").contains("cut off"));
        assertTrue(ask("sql", session, "SELECT * FROM events").startsWith("no data: this recording has nothing in events"));
        assertTrue(ask("sql", session, "SELECT * FROM player_ticks WHERE hp = 99").contains("no rows match; the recording covers ticks 1..50; it has 1 problems"));
    }

    @Test
    void aQueryReachesNothingOutside() throws Exception {
        Path file = moment(10, SqlTest::walk), secret = Files.writeString(dir.resolve("secret.txt"), "secret");
        String to = dir.toString().replace('\\', '/');
        for (boolean live : new boolean[]{false, true}) {
            Path target = file;
            if (live) {
                try (var all = Files.list(dir.resolve("live"))) {
                    target = all.findFirst().orElseThrow();
                }
            }
            for (String query : List.of("COPY player_ticks TO '" + to + "/out.csv'", "COPY player_ticks TO '" + to + "/out.parquet'",
                    "EXPORT DATABASE '" + to + "/out'", "ATTACH '" + to + "/out.duckdb' AS o", "SELECT * FROM read_text('" + to + "/secret.txt')",
                    "SELECT * FROM '" + to + "/secret.txt'", "SELECT * FROM glob('" + to + "/*')", "INSTALL httpfs", "LOAD httpfs", "LOAD '" + to + "/x.duckdb_extension'",
                    "SET enable_external_access = true", "SET temp_directory = '" + to + "/tmp'", "RESET lock_configuration",
                    "SELECT * FROM read_csv('https://example.com/x.csv')")) {
                refused("sql", target, query);
                refused("sql", target, "SELECT 1; " + query);
            }
        }
        for (String query : List.of("DROP TABLE events", "UPDATE player_ticks SET hp = 1", "CREATE TABLE z (a INT)", "INSERT INTO meta VALUES ('a', 'b')")) {
            assertTrue(refused("sql", file, query).contains("no changes"), query);
        }
        try (var all = Files.list(dir)) {
            assertEquals(Set.of("live", "moments", "secret.txt"), new TreeSet<>(all.map(p -> p.getFileName().toString()).toList()));
        }
        assertEquals("secret", Files.readString(secret));
    }

    @Test
    void fieldsLinksAndLevelsCanBeAsked() throws Exception {
        Path file = moment(3, (r, p, t) -> {
            if (t != 2) return;
            long jump = r.event(new Event(Level.INFO, "move", "jump", "player#1"));
            long unknown = r.event(new Event(Level.DEBUG, "ai", "path.found", "zombie#7").with("target", "player#1").with("len", 6));
            r.event(new Event(Level.WARN, "damage", "hit", "player#1").with("cause", "fall").with("dealt", 2.5).with("text", "it's \"odd\"\n%")
                    .because(Link.Kind.STATE, jump, "fall").because(Link.Kind.CALL, unknown));
        });
        assertEquals("cause  dealt  never\nfall   2.5    NULL\n",
                ask("sql", file, "SELECT fields->>'cause' AS cause, (fields->>'dealt')::DOUBLE AS dealt, fields->>'never' AS never FROM events WHERE category = 'damage'"));
        assertEquals("{\"kind\":\"state\",\"field\":\"fall\",\"name\":\"jump\"}\n{\"kind\":\"call\",\"field\":null,\"name\":\"path.found\"}\n",
                ask("sql", file, "SELECT kind, field, name FROM links JOIN events ON id = cause ORDER BY cause", "--json"));
        assertEquals("name\njump\nhit\n", ask("sql", file, "SELECT name FROM events WHERE level <= 'INFO'::LEVEL ORDER BY id"));
        assertEquals("name\nhit\njump\npath.found\n", ask("sql", file, "SELECT name FROM events ORDER BY level"));
        String json = ask("sql", file, "SELECT fields, [1, 2] AS l, {'a': 1.5} AS s, id, id FROM events WHERE name = 'hit'", "--json");
        Map<String, Object> row = Json.object(json);
        assertEquals("it's \"odd\"\n%", ((Map<?, ?>) row.get("fields")).get("text"));
        assertEquals(List.of(1L, 2L), row.get("l"));
        assertEquals(Map.of("a", 1.5), row.get("s"));
        assertEquals(row.get("id"), row.get("id_2"));
        assertEquals("value\n1.0\n", ask("sql", file, "SELECT value FROM meta WHERE key = 'passport.mods.halite'"));
        // a frame knows the last tick finished when it was drawn
        assertEquals("[null, null, 1, 1, 1, 2, 2, 2, 3]\n", ask("sql", file, "SELECT list(tick ORDER BY frame) AS t FROM frames").lines().skip(1)
                .findFirst().orElse("").replace(",", ", ") + "\n");
        assertTrue(ask("sql", file).contains("player_ticks, 3 rows: tick BIGINT, frame INTEGER, x DOUBLE"));
    }

    @Test
    void mistakesAreExplained() throws Exception {
        Path file = moment(3, SqlTest::walk);
        assertTrue(refused("sql", file, "SELECT cause FROM events").contains("fields->>'cause'"));
        assertTrue(refused("sql", file, "SELECT * FROM nosuch").contains("player_ticks(tick, "));
        assertTrue(refused("sql", file, "SELEC 1").contains("syntax error"));
        assertTrue(refused("sql", file, "SELECT", "1").contains("quotes"));
        assertTrue(refused("sql", file, "SELECT list(a) FROM range(1000000000) t(a)").contains("Ask for less"));
        Sql.seconds = 1;
        try {
            for (String endless : List.of("WITH RECURSIVE t(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM t) SELECT max(n) FROM t",
                    "SELECT count(*) FROM range(10000000) a, range(10000000) b WHERE a.range * b.range = 7")) {
                assertTrue(refused("sql", file, endless).contains("Stopped after 1 s"), endless);
            }
        } finally {
            Sql.seconds = 60;
        }
        assertTrue(refused("sql", dir.resolve("no.bbx"), "SELECT 1").contains("no such recording"));
        assertTrue(refused("sql", Files.writeString(dir.resolve("bad.bbx"), "junk"), "SELECT 1").contains("not a .bbx recording"));
        assertTrue(refused("events", file, "--form", 1).contains("--from"));
        assertTrue(refused("track", file, "--limit", 0).contains("--limit"));
    }

    @Test
    void everyAnswerComesInPages() throws Exception {
        Path file = moment(700, (r, p, t) -> {
            walk(r, p, t);
            r.event(new Event(Level.DEBUG, "ai", "step", "zombie#7").with("n", t));
        });
        for (List<Object> c : List.<List<Object>>of(List.of("events", file), List.of("track", file), List.of("story", file, "--who", "zombie#7", "--json"),
                List.of("sql", file, "SELECT tick FROM player_ticks ORDER BY tick", "--json"))) {
            assertEquals(200, ask(c.toArray()).lines().count(), c.toString());
            assertTrue(errors.contains("next: --offset 200"), errors);
        }
        String query = "SELECT tick FROM player_ticks ORDER BY tick";
        assertEquals("tick\n696\n697\n698\n699\n700\n", ask("sql", file, query, "--offset", 695));
        assertTrue(errors.contains("shown 696..700 of 700, this is the end"), errors);
        assertEquals("", ask("sql", file, query, "--offset", 900, "--json"));
        assertTrue(errors.contains("nothing at --offset 900: the answer has 700 rows"), errors);
        assertEquals(200, ask("sql", file, "SELECT * FROM range(100000000)", "--json").lines().count());
        assertTrue(errors.contains("of more than 999999"), errors);
        ask("info", file, "--limit", 3);
        assertTrue(errors.contains("shown 1..3 of"), errors);
    }

    /** The examples are what an agent copies, so each of them must run. */
    @Test
    void examplesInTheDocsRun() throws Exception {
        EntityTick.Track track = new EntityTick.Track();
        Path file = moment(100, (r, p, t) -> {
            walk(r, p, t);
            EntityTick zombie = new EntityTick();
            zombie.id = 8;
            zombie.x = t;
            assertTrue(r.beginEntities());
            r.entity(track, r.name("zombie"), zombie);
            r.endEntities();
            if (t == 5) r.event(new Event(Level.DEBUG, "ai", "path.found", "zombie#8").with("us", 40).with("visited", 9).with("target", "player#1"));
            if (t == 7) assertTrue(r.block(1, 2, 3, r.state("minecraft:stone 1"), 0, r.name("player"), r.event(new Event(Level.INFO, "interact", "use_block", "player#1"))));
            if (t % 40 == 12) r.event(new Event(Level.INFO, "damage", "hit", "player#1").with("cause", "fall").with("dealt", 2)
                    .because(Link.Kind.CALL, 1));
        });
        var block = java.util.regex.Pattern.compile("```sql\\R(.*?)```", java.util.regex.Pattern.DOTALL)
                .matcher(Files.readString(Path.of("../docs/QUERIES.md")));
        int found = 0;
        while (block.find()) {
            found++;
            String answer = ask("sql", file, block.group(1));
            assertFalse(answer.startsWith("no data"), block.group(1));
        }
        assertTrue(found >= 10, "examples found: " + found);
    }
}
