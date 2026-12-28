package blackbox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Rows of entities: exact, only changes, and never a wrong number when a part is lost. */
class EntityTickTest {
    @TempDir Path dir;
    final AtomicReference<Throwable> failure = new AtomicReference<>();
    final Map<Integer, EntityTick.Track> tracks = new HashMap<>();
    /** What was true, by tick and number. */
    final Map<String, EntityTick> truth = new HashMap<>();

    Recorder start(Levels levels) {
        return new Recorder(dir, new HashMap<>(), settings(levels), failure::set);
    }

    /** Ten entities: some walk, some stand, one has the oddest numbers there are. */
    void tick(Recorder r, int t) {
        r.beginTick();
        Random random = new Random(t);
        int kind = r.name("zombie");
        boolean wanted = r.beginEntities();
        for (int id = 100; id < 110; id++) {
            EntityTick e = new EntityTick();
            e.id = id;
            e.hp = id == 105 ? -1 : 20 - t % 3;
            e.y = 64;
            if (id < 104) {
                e.x = 8 + t * 0.1 + id;
                e.vx = 0.1f;
                e.yaw = t;
            }
            if (id == 106) {
                e.x = Double.longBitsToDouble(random.nextLong());
                e.z = t % 2 == 0 ? -0.0 : 0.0;
                e.fall = t % 2 == 0 ? Float.MIN_VALUE : 0;
                e.fire = -t;
                e.wet = t % 5 == 0;
            }
            EntityTick copy = new EntityTick();
            copy.copy(e);
            truth.put(r.tick() + ":" + id, copy);
            if (wanted) r.entity(tracks.computeIfAbsent(id, i -> new EntityTick.Track()), kind, e);
        }
        if (wanted) r.endEntities();
        r.player(new PlayerTick());
        r.endTick();
    }

    void same(EntityTick row) {
        EntityTick real = truth.get(row.tick + ":" + row.id);
        assertEquals(0, row.mask(real), "tick " + row.tick + " entity " + row.id);
        assertEquals("zombie#" + row.id, row.who);
    }

    @Test
    void rowsReadBackBitForBitAndAMissingOneMeansNoChange() throws Exception {
        Recorder r = start(Levels.NORMAL);
        for (int t = 1; t <= 300; t++) {
            tick(r, t);
            if (t % 50 == 0) Thread.sleep(20);
            if (t == 299) r.requestSave("key");
        }
        r.close();
        assertNull(failure.get());
        Recording back = Recording.open(Writer.list(dir.resolve("moments"), "*.bbx").get(0));
        assertEquals(List.of(), back.problems);
        Map<Integer, EntityTick> last = new HashMap<>();
        Map<Integer, Integer> count = new HashMap<>();
        int at = 0;
        for (long t = 1; t <= back.lastTick(); t++) {
            for (; at < back.entities.size() && back.entities.get(at).tick == t; at++) {
                EntityTick row = back.entities.get(at);
                same(row);
                last.put(row.id, row);
                count.merge(row.id, 1, Integer::sum);
            }
            for (int id = 100; id < 110; id++) {
                EntityTick carried = new EntityTick();
                carried.copy(last.get(id));
                assertEquals(0, carried.mask(truth.get(t + ":" + id)), "tick " + t + " entity " + id);
            }
        }
        assertEquals(back.lastTick(), count.get(101).longValue());
        assertTrue(count.get(105) <= 4, "stands still: " + count.get(105)); // the first one and one every five seconds
        assertEquals(back.entities.size(), Recording.open(Writer.list(dir.resolve("live"), "*").get(0)).entities.size());
    }

    @Test
    void afterALossTheRowsAreMissingButNotWrong() throws Exception {
        Recorder r = start(Levels.detailed(-1, 0));
        for (int t = 1; t <= 200; t++) {
            tick(r, t);
            if (t % 40 == 0) Thread.sleep(1300); // a block of its own
        }
        r.close();
        Path seg = Writer.list(Writer.list(dir.resolve("live"), "*").get(0), "seg-*").get(0);
        Recording whole = Recording.open(seg.getParent());
        byte[] data = Files.readAllBytes(seg);
        data[data.length / 2] ^= 1;
        Files.write(seg, data);
        Recording back = Recording.open(seg.getParent());
        assertTrue(back.problems.get(0).contains("damaged block"), back.problems.toString());
        assertTrue(back.entities.size() < whole.entities.size() && back.entities.size() > whole.entities.size() / 3);
        for (EntityTick row : back.entities) same(row);
    }

    @Test
    void movingFromMemoryToTheDiskStartsAnew() throws Exception {
        Recorder r = start(Levels.NORMAL);
        for (int t = 1; t <= 90; t++) {
            if (t == 35) set(r, Levels.detailed(-1, 0));
            if (t == 65) set(r, Levels.NORMAL.with(Category.ENTITY, Level.WARN, Level.INFO));
            if (t == 75) set(r, Levels.NORMAL);
            tick(r, t);
            if (t == 89) r.requestSave("key");
        }
        r.close();
        Recording back = Recording.open(Writer.list(dir.resolve("moments"), "*.bbx").get(0));
        Set<Long> ticks = new TreeSet<>();
        long before = 0;
        for (EntityTick row : back.entities) {
            if (!row.gone) same(row);
            ticks.add(row.tick);
            assertTrue(row.tick >= before);
            before = row.tick;
        }
        assertTrue(ticks.contains(34L) && ticks.contains(35L) && ticks.contains(64L) && ticks.contains(75L));
        assertFalse(ticks.contains(70L));
        assertEquals(0, back.entitiesAt(70).size(), "nobody watches them now, and they are not said to stand still");
        assertTrue(back.entitiesAt(64).size() > 0 && back.entitiesAt(75).size() > 0);
    }

    /** They come, change their looks, go out of reach and come back; and the beginning of the black box is deleted. */
    @Test
    void whoIsThereIsKnownAtEveryTickFromAnyMiddle() throws Exception {
        long normal = Writer.segmentMillis;
        Writer.segmentMillis = 60;
        try {
            Settings shorter = settings(Levels.NORMAL);
            shorter.keepMillis = 1000;
            Recorder r = new Recorder(dir, new HashMap<>(), shorter, failure::set);
            Random random = new Random(5);
            Map<Integer, EntityTick> real = new TreeMap<>();
            Map<Long, Map<Integer, EntityTick>> was = new TreeMap<>();
            int limit = Recorder.lightLimit;
            for (int t = 1; t <= 900; t++) {
                r.beginTick();
                int id = random.nextInt(40);
                if (random.nextInt(4) == 0) real.remove(id);
                else {
                    EntityTick e = real.computeIfAbsent(id, i -> new EntityTick());
                    e.id = id;
                    e.x = random.nextInt(3);
                    e.look = random.nextBoolean() ? null : "size=" + random.nextInt(4);
                    e.vehicle = random.nextInt(3) - 1;
                    e.hurt = random.nextInt(3);
                    e.born = random.nextInt(9) - 4;
                    e.body = random.nextInt(2);
                    e.fuse = -random.nextInt(2);
                }
                if (t % 211 == 0) Recorder.lightLimit = -1; // the disk is behind for a tick
                if (r.beginEntities()) {
                    for (EntityTick e : real.values()) r.entity(tracks.computeIfAbsent(e.id, i -> new EntityTick.Track()), r.name("pig"), e);
                    r.endEntities();
                    Map<Integer, EntityTick> copy = new TreeMap<>();
                    real.forEach((i, e) -> {
                        EntityTick c = new EntityTick();
                        c.copy(e);
                        copy.put(i, c);
                    });
                    was.put(r.tick(), copy);
                }
                Recorder.lightLimit = limit;
                r.player(new PlayerTick());
                r.endTick();
                Thread.sleep(2);
            }
            r.saveNow("key");
            r.close();
            assertNull(failure.get());
            Recording back = Recording.open(Writer.list(dir.resolve("moments"), "*.bbx").get(0));
            assertTrue(back.firstTick() > 100, "nothing was deleted");
            int compared = 0;
            for (long t = back.firstTick(); t <= back.lastTick(); t += 7) {
                if (!was.containsKey(t)) continue;
                Map<Integer, EntityTick> there = back.entitiesAt(t);
                assertEquals(was.get(t).keySet(), there.keySet(), "tick " + t);
                for (EntityTick e : there.values()) assertEquals(0, e.mask(was.get(t).get(e.id)), "tick " + t + " " + e.who);
                compared++;
            }
            assertTrue(compared > 5, "compared " + compared); // how many are left goes by the clock, and beside other tests a tick takes longer
        } finally {
            Writer.segmentMillis = normal;
        }
    }

    private static Settings settings(Levels levels) {
        return new Settings(true, true, 10, 0, 1 << 30, levels);
    }

    private static void set(Recorder r, Levels levels) {
        r.settings(settings(levels));
    }

    @Test
    void filesOfTheVersionBeforeStillOpen() throws Exception {
        Recorder r = start(Levels.NORMAL);
        r.beginTick();
        r.event(new Event(Level.INFO, "damage", "hit", "player#1").because(Link.Kind.CALL, 7));
        r.player(new PlayerTick());
        r.endTick();
        r.close();
        Path seg = Writer.list(Writer.list(dir.resolve("live"), "*").get(0), "seg-*").get(0);
        byte[] data = Files.readAllBytes(seg);
        data[7] = 3;
        Files.write(seg, data);
        Recording back = Recording.open(seg.getParent());
        assertEquals(List.of(), back.problems);
        assertEquals(1, back.players.size());
        assertEquals(7, back.events.get(back.events.size() - 1).links.get(0).event);
    }
}
