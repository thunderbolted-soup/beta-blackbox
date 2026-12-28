package blackbox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A made up world of twelve chunks changes in every way there is; what is read back must be the same at every tick. */
class WorldTest {
    static final String[] STATES = {"minecraft:stone 1", "minecraft:dirt 3", "minecraft:wool 35", "some:lamp[lit=true] 200", "minecraft:water 8"};
    static final int SECTIONS = 5;

    @TempDir Path dir;
    final AtomicReference<Throwable> failure = new AtomicReference<>();
    final Random random = new Random(7);
    /** chunk -> cells, in the numbers of this test: index of the state plus one, shifted by four, and the metadata. */
    final Map<Long, int[]> real = new HashMap<>(), followed = new HashMap<>();
    final TreeMap<Long, Map<Long, int[]>> truth = new TreeMap<>();
    Recorder r;

    Recorder start(int keepMinutes) {
        return new Recorder(dir, Collections.singletonMap("game", "test"), new Settings(true, false, keepMinutes, 0, 1 << 30), failure::set);
    }

    int cell() {
        int state = random.nextInt(STATES.length + 1);
        return state == 0 ? 0 : state << 4 | (random.nextInt(4) == 0 ? random.nextInt(16) : 0);
    }

    int[] land() {
        int[] cells = new int[SECTIONS * 4096];
        for (int i = 0; i < 2 * 4096; i++) cells[i] = random.nextInt(50) == 0 ? cell() : 1 << 4;
        if (random.nextBoolean()) for (int i = 0; i < 300; i++) cells[random.nextInt(cells.length)] = cell();
        return cells;
    }

    int state(int cell) {
        return cell >> 4 == 0 ? 0 : r.state(STATES[(cell >> 4) - 1]);
    }

    /** The way the game holds it: a palette for each section, and numbers that do not cross a long. */
    void copy(long key, ChunkCopy.Why why) {
        int[] cells = real.get(key);
        ChunkCopy c = r.copy();
        c.begin((int) (key >> 32), (int) key, why);
        for (int s = 0; s < SECTIONS; s++) {
            List<Integer> palette = new ArrayList<>(List.of(9999)); // one that is not used any more
            for (int i = 0; i < 4096; i++) if (!palette.contains(cells[s * 4096 + i] >> 4)) palette.add(cells[s * 4096 + i] >> 4);
            int bits = 5, in = 64 / bits;
            long[] blocks = new long[(4096 + in - 1) / in];
            byte[] meta = new byte[2048];
            for (int i = 0; i < 4096; i++) {
                blocks[i / in] |= (long) palette.indexOf(cells[s * 4096 + i] >> 4) << i % in * bits;
                int x = i & 15, z = i >> 4 & 15, y = i >> 8, at = x << 8 | y << 4 | z;
                meta[at >> 1] |= (cells[s * 4096 + i] & 15) << (at & 1) * 4;
            }
            c.section(s, bits, blocks, meta);
            for (int p : palette) c.state(p == 9999 ? 0 : state(p << 4));
        }
        r.chunk(c);
        followed.put(key, null);
    }

    void set(long key, int place, int cell, boolean tell) {
        real.get(key)[place] = cell;
        if (tell && followed.containsKey(key)) {
            int x = (int) (key >> 32) << 4 | place & 15, z = (int) key << 4 | place >> 4 & 15;
            assertTrue(r.block(x, place >> 8, z, state(cell), cell & 15, r.name("other"), random.nextInt(3) == 0 ? 0 : random.nextInt(1000)));
        }
    }

    /** Place -> what is in it: a number for the words, one that counts, and how it counts. */
    final Map<Long, long[]> tiles = new HashMap<>();
    final TreeMap<Long, Map<Long, String>> tileTruth = new TreeMap<>();

    void tiles() {
        tiles.values().forEach(t -> t[1] += t[2]);
        long key = Blocks.key(random.nextInt(4) - 2, random.nextInt(3) - 1);
        tiles.keySet().removeIf(k -> !followed.containsKey(Blocks.key((int) (k >> 38) >> 4, (int) (k << 26 >> 38) >> 4)));
        if (!followed.containsKey(key)) return;
        int x = (int) (key >> 32) * 16 + random.nextInt(3), y = random.nextInt(2), z = (int) key * 16 + random.nextInt(2);
        long place = Tile.key(x, y, z);
        long[] t = tiles.get(place);
        int[] names = {r.name("BurnTime")};
        if (t != null && random.nextInt(4) == 0) {
            tiles.remove(place);
            r.tile(x, y, z, 0, null, null, null, null, null);
        } else if (t != null && random.nextBoolean()) {
            t[1] = random.nextInt(100);
            t[2] = random.nextInt(3) - 1;
            r.tile(x, y, z, 0, "", null, names, new long[]{t[1]}, new byte[]{(byte) t[2]});
        } else {
            tiles.put(place, t = new long[]{random.nextInt(100), random.nextInt(100), random.nextInt(3) - 1});
            r.tile(x, y, z, r.name("Furnace"), "0:x*" + t[0], "{a:" + t[0] + "}", names, new long[]{t[1]}, new byte[]{(byte) t[2]});
        }
    }

    void run(int ticks, boolean silent) throws Exception {
        if (r.tick() == 0) r.worldBegins(0);
        for (int t = 1; t <= ticks; t++) {
            r.beginTick();
            for (int n = random.nextInt(30); n > 0 && !real.isEmpty(); n--) {
                List<Long> keys = new ArrayList<>(real.keySet());
                set(keys.get(random.nextInt(keys.size())), random.nextInt(SECTIONS * 4096), cell(), true);
            }
            long key = Blocks.key(random.nextInt(4) - 2, random.nextInt(3) - 1);
            switch (random.nextInt(12)) {
                case 0 -> {
                    if (followed.containsKey(key)) {
                        r.forgetChunk((int) (key >> 32), (int) key);
                        followed.remove(key);
                    }
                }
                case 1 -> { // many blocks at once, by nobody's hand
                    if (followed.containsKey(key)) {
                        for (int n = random.nextInt(3000); n > 0; n--) set(key, random.nextInt(SECTIONS * 4096), cell(), false);
                        copy(key, ChunkCopy.Why.DECORATED);
                    }
                }
                case 2 -> {
                    if (silent && followed.containsKey(key)) {
                        set(key, random.nextInt(4096), 5 << 4 | 3, false);
                        copy(key, ChunkCopy.Why.CHECK);
                    }
                }
                default -> {
                    real.computeIfAbsent(key, k -> land());
                    copy(key, followed.containsKey(key) ? ChunkCopy.Why.CHECK : ChunkCopy.Why.NEW);
                }
            }
            tiles();
            r.player(new PlayerTick());
            Map<Long, int[]> now = new HashMap<>();
            if (t % 7 == 0) {
                Map<Long, String> in = new HashMap<>();
                tiles.forEach((k, v) -> in.put(k, "0:x*" + v[0] + "{a:" + v[0] + "}BurnTime=" + v[1] + (v[2] > 0 ? "+" : "") + (v[2] == 0 ? "" : v[2])));
                tileTruth.put(r.tick(), in);
                for (long k : followed.keySet()) now.put(k, real.get(k).clone());
                truth.put(r.tick(), now);
            }
            r.endTick();
            if (!r.copiesTaken()) again();
            if (!silent || t % 5 == 0) Thread.sleep(2);
            for (int w = 0; w < 1000 && r.behind() > 1 << 20; w++) Thread.sleep(2); // a busy machine is not what is tested here
        }
    }

    void same(Recording back, long from) {
        assertEquals(Collections.emptyList(), back.problems);
        int compared = 0;
        for (Map.Entry<Long, Map<Long, int[]>> e : truth.subMap(from, true, Math.max(from, back.lastTick()), true).entrySet()) {
            WorldLog.At at = back.world.at(e.getKey());
            assertEquals(e.getValue().size(), at.chunks().size(), "chunks at " + e.getKey());
            Map<Long, String> in = new HashMap<>();
            for (BlockContent c : at.contents()) in.put(Tile.key(c.x, c.y, c.z), c.holds + c.nbt + c.clocks);
            assertEquals(tileTruth.get(e.getKey()), in, "contents at " + e.getKey());
            e.getValue().forEach((key, cells) -> {
                for (int i = 0; i < cells.length; i++) {
                    int x = (int) (key >> 32) << 4 | i & 15, z = (int) (long) key << 4 | i >> 4 & 15;
                    String should = cells[i] >> 4 == 0 ? "" : STATES[(cells[i] >> 4) - 1];
                    if (!should.equals(at.state(x, i >> 8, z)) || (cells[i] & 15) != at.meta(x, i >> 8, z)) {
                        fail("t=" + e.getKey() + " " + x + "," + (i >> 8) + "," + z + ": " + should + ":" + (cells[i] & 15) + " but read " + at.state(x, i >> 8, z) + ":" + at.meta(x, i >> 8, z));
                    }
                }
            });
            compared++;
        }
        assertTrue(compared > 2, "compared " + compared + ", from tick " + from + " to " + back.lastTick() + ", " + back.segments + " segments; " + r.takeTrouble());
    }

    Path moment() throws Exception {
        // the writer gives way to everybody: on a machine that is busy with other things it may get no turn for seconds
        for (int w = 0; w < 600 && Writer.list(dir.resolve("moments"), "*.bbx").isEmpty(); w++) Thread.sleep(50);
        List<Path> all = Writer.list(dir.resolve("moments"), "*.bbx");
        return all.get(all.size() - 1);
    }

    @Test
    void worldReadsBackAtEveryTick() throws Exception {
        r = start(10);
        run(300, true);
        r.saveNow("test");
        r.close();
        assertNull(failure.get());
        Recording back = Recording.open(moment());
        same(back, 0);
        assertTrue(back.events.stream().anyMatch(e -> e.name.equals("silent") && e.level == Level.WARN && e.fields.get("what").toString().contains("water:3@(")));
        assertTrue(back.blocks.stream().anyMatch(b -> b.how.equals("silent")) && back.blocks.stream().anyMatch(b -> b.how.equals("decorated")));
        BlockChange c = back.blocks.stream().filter(b -> b.how.equals("other") && b.was != null).skip(500).findFirst().get();
        assertEquals(c.was, back.world.at(c.tick - 1).block(c.x, c.y, c.z).equals(c.was) ? c.was : back.blocks.stream()
                .filter(b -> b.tick == c.tick && b.x == c.x && b.y == c.y && b.z == c.z).findFirst().get().was.equals(c.was) ? c.was : "the change before in the same tick");
    }

    @Test
    void startOfTheBlackBoxIsForgottenAndTheWorldIsNot() throws Exception {
        long normal = Writer.segmentMillis;
        Writer.segmentMillis = 60;
        try {
            r = start(10);
            Settings shorter = new Settings(true, false, 10, 0, 1 << 30);
            shorter.keepMillis = 1000;
            r.settings(shorter);
            run(900, false);
            Path live = Writer.list(dir.resolve("live"), "*").get(0);
            assertTrue(Files.exists(live.resolve("base.bbs")));
            assertFalse(Files.exists(live.resolve("seg-000001.bbs")));
            r.flush();
            Thread.sleep(300);
            Recording running = null;
            while (running == null) try {
                running = Recording.fromSegments(allOf(live), null, Want.ALL);
            } catch (NoSuchFileException e) { // on a busy machine the oldest one goes between the list and the reading
            }
            r.saveNow("test"); // before the long comparison: what is older than a second is forgotten
            r.close();
            same(running, running.firstTick() + 1);
            assertNull(failure.get());
            Recording back = Recording.open(moment());
            assertTrue(back.firstTick() > 100, "nothing was forgotten: from tick " + back.firstTick() + " to " + back.lastTick() + ", " + back.segments + " segments; " + r.takeTrouble());
            same(back, back.firstTick());
        } finally {
            Writer.segmentMillis = normal;
        }
    }

    /** Another program holds the base: nothing it needs is deleted, and nothing stops. */
    @Test
    void baseThatCannotBeReplacedKeepsItsSegments() throws Exception {
        long normal = Writer.segmentMillis;
        Writer.segmentMillis = 60;
        Path base = null;
        try {
            r = start(10);
            Settings shorter = new Settings(true, false, 10, 0, 1 << 30);
            shorter.keepMillis = 500;
            r.settings(shorter);
            run(500, false);
            Path live = Writer.list(dir.resolve("live"), "*").get(0);
            base = live.resolve("base.bbs");
            assertTrue(base.toFile().setReadOnly());
            Thread.sleep(200);
            int before = Writer.list(live, "seg-*.bbs").size();
            run(700, false);
            assertTrue(Writer.list(live, "seg-*.bbs").size() > before + 6);
            r.flush();
            Thread.sleep(300);
            Recording running = null;
            while (running == null) try {
                running = Recording.fromSegments(allOf(live), null, Want.ALL);
            } catch (NoSuchFileException e) { // on a busy machine the oldest one goes between the list and the reading
            }
            same(running, running.firstTick() + 1);
            assertTrue(r.takeTrouble().startsWith("base.bbs"));
            run(100, false);
            r.saveNow("test");
            Thread.sleep(500);
            Recording back = Recording.open(moment());
            same(back, back.firstTick());
            base.toFile().setWritable(true);
            int held = Writer.list(live, "seg-*.bbs").size();
            run(700, false);
            assertTrue(Writer.list(live, "seg-*.bbs").size() < held);
            r.close();
            assertNull(failure.get());
        } finally {
            if (base != null) base.toFile().setWritable(true);
            Writer.segmentMillis = normal;
        }
    }

    static List<Path> allOf(Path live) throws Exception {
        List<Path> files = new ArrayList<>(List.of(live.resolve("base.bbs")));
        files.addAll(Writer.list(live, "seg-*.bbs"));
        return files;
    }

    @Test
    void demoBeginsWithTheWorldAsItWas() throws Exception {
        long normal = Writer.segmentMillis;
        Writer.segmentMillis = 60;
        try {
            r = start(10);
            run(200, false);
            assertTrue(r.startDemo());
            long from = r.tick() + 1;
            run(200, false);
            r.stopDemo();
            r.close();
            assertNull(failure.get());
            Recording back = Recording.open(moment());
            assertTrue(back.firstTick() >= from);
            same(back, back.firstTick());
        } finally {
            Writer.segmentMillis = normal;
        }
    }

    @Test
    void whatTheDiskMissedIsNotKnownInsteadOfWrong() throws Exception {
        r = start(10);
        long key = Blocks.key(0, 0);
        real.put(key, land());
        int normal = Recorder.heavyLimit;
        for (int t = 1; t <= 9; t++) {
            r.beginTick();
            if (t == 1) r.worldBegins(0);
            if (t == 2 || t == 7) copy(key, ChunkCopy.Why.NEW);
            if (t == 5) {
                Recorder.heavyLimit = -1;
                try {
                    assertFalse(r.block(1, 2, 3, 0, 0, r.name("other"), 0));
                } finally {
                    Recorder.heavyLimit = normal;
                }
                real.get(key)[Blocks.place(1, 2, 3)] = 0;
                r.forgetChunk(0, 0);
            }
            r.player(new PlayerTick());
            r.endTick();
        }
        r.saveNow("test");
        r.close();
        Recording back = Recording.open(moment());
        assertNotNull(back.world.at(4).block(1, 2, 3));
        assertNull(back.world.at(5).block(1, 2, 3));
        assertEquals("air", back.world.at(7).block(1, 2, 3));
        assertTrue(back.events.stream().anyMatch(e -> e.name.equals("gap") && e.fields.get("blocks").toString().equals("1")));
    }

    @Test
    void sameChunkIsWrittenOnce() throws Exception {
        r = start(10);
        r.worldBegins(-1);
        real.put(Blocks.key(-1, 5), land());
        for (int i = 0; i < 10; i++) {
            r.beginTick();
            if (i % 2 == 0) copy(Blocks.key(-1, 5), ChunkCopy.Why.NEW);
            else r.forgetChunk(-1, 5);
            r.player(new PlayerTick());
            r.endTick();
        }
        r.saveNow("test");
        r.close();
        Recording back = Recording.open(moment());
        assertEquals(1, back.world.bodies());
        assertEquals(10, back.chunks.size());
        assertEquals(-1, back.world.at(5).dimension());
        assertNull(back.world.at(4).block(-1, 0, 85));
        assertNotNull(back.world.at(5).block(-1, 0, 85));
    }

    // ---- what moments share, docs/adr/0018

    /** Short segments, and what is needed to save moments one after the other. */
    private void quick(Settings settings, int moments, int ticksBetween) throws Exception {
        r = new Recorder(dir, Collections.singletonMap("game", "test"), settings, failure::set);
        run(400, false);
        for (int i = 0; i < moments; i++) {
            if (i > 0) run(ticksBetween, false);
            r.requestSave("key");
            run(1, false);
            for (int wait = 0; wait < 500 && r.takeSaved() == null; wait++) Thread.sleep(10);
        }
    }

    private long pieces() throws Exception {
        long sum = 0;
        for (Path p : Shared.all(dir.resolve("moments"))) sum += Files.size(p);
        return sum;
    }

    private List<Path> saved() throws Exception {
        return Writer.list(dir.resolve("moments"), "*.bbx");
    }

    private void quickly(Try test) throws Exception {
        long normal = Writer.segmentMillis;
        Writer.segmentMillis = 60;
        try {
            test.run();
            assertNull(failure.get());
        } finally {
            Writer.segmentMillis = normal;
        }
    }

    private void started() throws Exception {
        Recorder next = start(10);
        Thread.sleep(600);
        next.close();
    }

    private interface Try {
        void run() throws Exception;
    }

    static Settings plenty() {
        return new Settings(true, false, 10, 0, 1 << 30);
    }

    @Test
    void tenMomentsTakeLessThanTwoAndAnyOfThemCanGo() throws Exception {
        quickly(() -> {
            quick(plenty(), 10, 10);
            r.close();
            List<Path> all = saved();
            assertEquals(10, all.size());
            long together = pieces(), one = 0;
            for (Path p : all) together += Files.size(p);
            Path whole = dir.resolve("whole.bbx");
            assertEquals(List.of(), Export.whole(all.get(0), whole));
            one = Files.size(whole);
            assertTrue(together < 2 * one, together + " bytes, and one is " + one);
            for (int gone : new int[]{4, 0, 7}) {
                Files.delete(all.remove(gone));
                new Moments(dir, "none", (what, t) -> fail(what + t)).limit(1L << 40);
                for (Path p : all) {
                    Recording back = Recording.open(p);
                    same(back, back.lastTick() - 30);
                }
            }
        });
    }

    @Test
    void theFirstMomentsGoWithWhatOnlyTheyNeed() throws Exception {
        quickly(() -> {
            Settings settings = plenty();
            settings.keepMillis = 700;
            quick(settings, 4, 500);
            List<Path> all = saved();
            r.keep(all.get(1).getFileName().toString(), true);
            Thread.sleep(400);
            long before = pieces();
            Settings little = new Settings(true, false, 10, 0, 1000);
            little.keepMillis = 700;
            r.settings(little);
            run(10, false);
            r.close();
            assertEquals(List.of(all.get(1), all.get(3)), saved(), "of " + all);
            assertTrue(pieces() < before * 3 / 4, pieces() + " of " + before);
            for (Path p : saved()) {
                Recording back = Recording.open(p);
                same(back, back.firstTick());
            }
            assertTrue(r.usage().keptBytes > Files.size(all.get(1)));
        });
    }

    @Test
    void withoutThePiecesItOpensAndSaysWhatIsMissing() throws Exception {
        quickly(() -> {
            quick(plenty(), 2, 30);
            r.close();
            Path moment = saved().get(1), alone = Files.createDirectories(dir.resolve("mail")).resolve("a.bbx"), whole = dir.resolve("mail").resolve("b.bbx");
            Files.copy(moment, alone);
            Export.whole(moment, whole);
            Recording back = Recording.open(alone);
            assertEquals(1, back.problems.size(), back.problems.toString());
            assertTrue(back.problems.get(0).contains(".chunks is not beside this file"), back.problems.get(0));
            Recording full = Recording.open(whole);
            same(full, full.firstTick());
            assertEquals(full.players.size(), Recording.open(moment).players.size());
            assertNull(full.manifest.get("shared"));
            Path piece = Shared.all(dir.resolve("moments")).stream().filter(p -> p.toString().contains("seg-000003")).findFirst().get();
            byte[] was = Files.readAllBytes(piece);
            Files.delete(piece);
            back = Recording.open(moment);
            assertTrue(back.problems.get(0).contains("seg-000003.bbs") && back.problems.get(0).contains("1 of "), back.problems.toString());
            assertTrue(back.problems.get(1).endsWith("are missing"), back.problems.toString());
            was[was.length / 2] ^= 1;
            Files.write(piece, was);
            assertTrue(Recording.open(moment).problems.toString().contains("seg-000003.bbs: damaged block"));
        });
    }

    @Test
    void spoiledPieceIsWrittenAgainForTheNextMoment() throws Exception {
        quickly(() -> {
            quick(plenty(), 1, 0);
            Path first = saved().get(0);
            for (Path p : Shared.all(dir.resolve("moments"))) {
                byte[] was = Files.readAllBytes(p);
                if (p.toString().contains("minute")) Files.delete(p);
                else Files.write(p, Arrays.copyOf(was, was.length / 2));
            }
            assertFalse(Recording.open(first).problems.isEmpty());
            run(20, false);
            r.saveNow("key");
            r.close();
            Recording back = Recording.open(moment());
            same(back, back.firstTick());
            for (Path p : saved()) assertFalse(Recording.open(p).problems.toString().contains("seg-"), p.toString());
        });
    }

    @Test
    void whenNothingCanBeSharedTheMomentIsWhole() throws Exception {
        quickly(() -> {
            r = start(10);
            run(100, false);
            Path folder = dir.resolve("moments").resolve(Writer.list(dir.resolve("live"), "*").get(0).getFileName() + ".chunks");
            Files.createDirectories(folder.getParent());
            Files.write(folder, new byte[0]); // a file where the folder should be
            r.saveNow("key");
            run(20, false);
            r.close();
            assertTrue(r.takeTrouble().contains(".chunks"));
            Recording back = Recording.open(moment());
            assertNull(back.manifest.get("shared"));
            same(back, back.firstTick());
        });
    }

    /** The black box forgets while a demo goes on, and the demo does not. */
    @Test
    void longDemoIsWholeAndSoIsOneThatWasKilled() throws Exception {
        quickly(() -> {
            Settings settings = plenty();
            settings.keepMillis = 500;
            r = new Recorder(dir, Collections.singletonMap("game", "test"), settings, failure::set);
            run(300, false);
            assertTrue(r.startDemo());
            long from = r.tick() + 1;
            run(900, false);
            r.flush();
            Thread.sleep(300);
            Path live = Writer.list(dir.resolve("live"), "*").get(0);
            Recording running = Recording.open(live);
            Path killed = Files.createDirectories(dir.resolve("other").resolve("live").resolve("2020-01-01_00-00-00"));
            for (Path p : Writer.list(live, "*")) if (!p.endsWith("lock")) Files.copy(p, killed.resolve(p.getFileName()));
            assertTrue(Files.exists(live.resolve("base.bbs")), "nothing was forgotten");
            r.stopDemo();
            run(20, false);
            r.close();
            Recording back = Recording.open(moment());
            assertEquals(from, back.firstTick());
            same(back, from);
            same(running, from);
            assertNull(back.manifest.get("shared"));
            assertTrue(Writer.list(live, "seg-*.bbs").size() < back.segments / 2, "the segments of the demo are still there");
            assertFalse(Files.exists(live.resolve("demo.bbs")));
            Recorder next = new Recorder(dir.resolve("other"), new HashMap<>(), plenty(), failure::set);
            next.close();
            Path saved = Writer.list(dir.resolve("other").resolve("moments"), "*.bbx").get(0);
            assertTrue(saved.toString().endsWith("_demo+crash.bbx"));
            back = Recording.open(saved);
            assertEquals(from, back.firstTick());
            same(back, from);
        });
    }

    @Test
    void piecesThatNobodyNeedsGo() throws Exception {
        quickly(() -> {
            quick(plenty(), 1, 0);
            r.close();
            Path moments = dir.resolve("moments"), old = Files.createDirectories(moments.resolve("2020-01-01_00-00-00.chunks")), other = Files.createDirectories(moments.resolve("mine.chunks"));
            int needed = Shared.all(moments).size();
            java.nio.file.attribute.FileTime longAgo = java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 7_200_000);
            for (String n : new String[]{"seg-000001.bbs", "bodies-000001.bbs.part", "minute-00000001-00000002.bbs"}) Files.setLastModifiedTime(Files.write(old.resolve(n), new byte[9]), longAgo);
            Files.write(other.resolve("seg-000001.bbs"), new byte[9]); // just come
            Files.setLastModifiedTime(Files.write(other.resolve("notes.txt"), new byte[9]), longAgo);
            Files.createDirectories(moments.resolve("0 folder.bbx")); // never to be read, and no reason to keep everything
            started();
            assertFalse(Files.exists(old));
            assertEquals(2, Writer.list(other, "*").size());
            assertEquals(needed + 1, Shared.all(moments).size());
            Files.setLastModifiedTime(other.resolve("seg-000001.bbs"), longAgo);
            started();
            assertEquals(List.of(other.resolve("notes.txt")), Writer.list(other, "*"));
            Recording back = Recording.open(moment());
            same(back, back.firstTick());
        });
    }

    @Test
    void deletedPiecesAreNotHeldInMemory() throws Exception {
        Shared shared = new Shared(dir, "s");
        Path live = Files.write(dir.resolve("seg-000001.bbs"), new byte[9]), other = Files.write(dir.resolve("seg-000002.bbs"), new byte[9]);
        shared.segment(live);
        shared.segment(other);
        Files.delete(dir.resolve("s.chunks").resolve("seg-000001.bbs"));
        shared.forgetDeleted();
        assertEquals(1, shared.known());
        shared.segment(live);
        assertEquals(2, shared.known());
        assertEquals(2, Shared.all(dir).size());
    }

    /** The game takes all the memory there is: the writer, whatever it is doing, gets an error for asking. */
    @Test
    void withoutMemoryThereIsAHoleAndTheRecordingGoesOn() throws Exception {
        Writer.patience = 50;
        starving = true;
        try {
            quickly(() -> {
                Settings settings = plenty();
                settings.keepMillis = 1500;
                r = new Recorder(dir, Collections.singletonMap("game", "test"), settings, failure::set);
                run(100, false);
                Random when = new Random(11);
                for (int round = 0; round < 12; round++) {
                    Writer.starveIn.set(1 + when.nextInt(round % 3 == 2 ? 3 : 400));
                    int before = holes;
                    for (int t = 0; t < 600 && holes == before; t++) {
                        if (t % 40 == 39) r.requestSave("key");
                        if (round == 5 && t == 0) r.starved(); // the other thread had none
                        run(1, false);
                    }
                    Writer.starveIn.set(0);
                    run(60, false);
                }
                r.saveNow("test");
                r.close();
                assertNull(failure.get(), String.valueOf(failure.get()));
                assertTrue(holes >= 5, "holes " + holes); // the writer waits longer every time
                int gaps = 0, known = 0;
                for (Path p : saved()) {
                    Recording back = Recording.open(p);
                    for (Event e : back.events) if (e.name.equals("gap") && "memory".equals(e.fields.get("why"))) gaps++;
                    for (String problem : back.problems) assertTrue(problem.endsWith("are missing"), problem);
                    for (Map.Entry<Long, Map<Long, int[]>> e : truth.subMap(back.firstTick(), true, back.lastTick(), true).entrySet()) {
                        if (back.players.get(back.rowAt(e.getKey())).tick != e.getKey()) continue; // in the hole
                        WorldLog.At at = back.world.at(e.getKey());
                        for (int[] c : at.chunks()) {
                            int[] cells = e.getValue().get(Blocks.key(c[0], c[1]));
                            assertNotNull(cells, p + " t=" + e.getKey());
                            for (int i = 0; i < cells.length; i += 7) assertEquals(cells[i] & 15, at.meta(c[0] << 4 | i & 15, i >> 8, c[1] << 4 | i >> 4 & 15), p + " t=" + e.getKey());
                            known++;
                        }
                    }
                }
                assertTrue(gaps > 0 && known > 100, gaps + " gaps told, " + known + " chunks compared");
            });
        } finally {
            Writer.patience = 2_000;
            Writer.starveIn.set(0);
        }
    }

    private boolean starving;
    private int holes;

    /** As the mod does it. */
    private void again() {
        assertTrue(starving);
        holes++;
        followed.clear();
        tiles.clear();
        r.worldBegins(0);
    }
}
