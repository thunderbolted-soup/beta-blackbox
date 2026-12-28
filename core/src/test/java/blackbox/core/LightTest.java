package blackbox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Light, hour, weather and seed: what is read back is what was there at every tick, also when the beginning is deleted. */
class LightTest {
    @TempDir Path dir;
    final AtomicReference<Throwable> failure = new AtomicReference<>();
    final Random random = new Random(3);
    /** chunk -> slot -> what the game holds; and the same at every tick. */
    final Map<Long, Map<Integer, byte[]>> real = new HashMap<>();
    final TreeMap<Long, Map<Long, Map<Integer, byte[]>>> truth = new TreeMap<>();
    final TreeMap<Long, String> skies = new TreeMap<>();
    final SkyTick sky = new SkyTick();
    Recorder r;

    static String say(SkyTick s) {
        return s.time + " " + s.rain + " " + s.thunder + " " + s.darkness + " " + s.flash + " " + s.difficulty;
    }

    byte[] half() {
        byte[] b = new byte[2048];
        Arrays.fill(b, (byte) (random.nextInt(3) * 5 * 17));
        if (random.nextBoolean()) for (int i = random.nextInt(300); i > 0; i--) b[random.nextInt(2048)] = (byte) random.nextInt(256);
        return b;
    }

    void copy(long key, Set<Integer> slots, int by) {
        LightCopy c = r.lightCopy();
        c.begin((int) (key >> 32), (int) key, by);
        for (int slot : slots) c.half(slot >> 1, (slot & 1) != 0, real.get(key).get(slot));
        r.light(c);
    }

    void run(int ticks) throws Exception {
        if (r.tick() == 0) r.worldBegins(0, 987654321L);
        for (int t = 0; t < ticks; t++) {
            r.beginTick();
            long key = Blocks.key(random.nextInt(4) - 2, random.nextInt(3) - 1);
            Map<Integer, byte[]> light = real.get(key);
            if (light == null) {
                ChunkCopy c = r.copy();
                c.begin((int) (key >> 32), (int) key, ChunkCopy.Why.NEW);
                r.chunk(c);
                real.put(key, light = new HashMap<>());
                for (int slot = -2; slot < 8; slot++) if (random.nextInt(4) > 0) light.put(slot, half());
                copy(key, light.keySet(), LightCopy.LOADED);
            } else if (random.nextInt(5) == 0) {
                r.forgetChunk((int) (key >> 32), (int) key);
                real.remove(key);
            } else {
                Set<Integer> some = new HashSet<>();
                for (int n = random.nextInt(4); n > 0; n--) some.add(random.nextInt(random.nextInt(10) == 0 ? 60 : 10) - 2);
                for (int slot : some) light.put(slot, half());
                copy(key, random.nextBoolean() ? some : light.keySet(), random.nextInt(8)); // more than has changed: written all the same only once
            }
            sky.time += random.nextInt(100) == 0 ? 500 : random.nextInt(50) == 0 ? 0 : 1;
            if (random.nextInt(30) == 0) sky.rain = random.nextInt(3) / 2F;
            if (random.nextInt(30) == 0) sky.thunder = random.nextFloat();
            if (random.nextInt(30) == 0) sky.darkness = random.nextInt(12);
            if (random.nextInt(60) == 0) sky.flash = 2;
            else if (sky.flash > 0) sky.flash--;
            r.sky(sky);
            skies.put(r.tick(), say(sky));
            Map<Long, Map<Integer, byte[]>> now = new HashMap<>();
            real.forEach((k, l) -> now.put(k, new HashMap<>(l)));
            truth.put(r.tick(), now);
            r.player(new PlayerTick());
            r.endTick();
            Thread.sleep(1);
        }
    }

    void same(Recording back) {
        assertEquals(List.of(), back.problems);
        int compared = 0;
        for (long t = back.firstTick(); t <= back.lastTick(); t += 3) {
            WorldLog.At at = back.world.at(t);
            assertEquals(987654321L, at.seed());
            assertEquals(skies.get(t), say(at.sky()), "tick " + t);
            assertEquals(skies.get(t), say(back.skyAt(t)));
            for (int[] c : at.chunks()) assertTrue(truth.get(t).containsKey(Blocks.key(c[0], c[1])));
            for (Map.Entry<Long, Map<Integer, byte[]>> e : truth.get(t).entrySet()) {
                int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey();
                for (int slot = -2; slot < 8; slot++) {
                    byte[] real = e.getValue().get(slot);
                    if (real == null) Arrays.fill(real = new byte[2048], (byte) ((slot & 1) == 0 ? 0 : 255));
                    assertArrayEquals(real, at.lightOf(x, z, slot >> 1, (slot & 1) != 0), "tick " + t + " chunk " + x + "," + z + " slot " + slot);
                }
                byte[] one = at.lightOf(x, z, 1, true);
                assertEquals(one[(3 << 8 | 5 << 4 | 7) >> 1] >> 4 & 15, at.light(x * 16 + 3, 16 + 5, z * 16 + 7, true));
            }
            compared++;
        }
        assertTrue(compared > 5, "compared " + compared); // how many are left goes by the clock, and beside other tests a tick takes longer
    }

    @Test
    void everyTickReadsBack() throws Exception {
        r = new Recorder(dir, new HashMap<>(), new Settings(true, false, 10, 0, 1 << 30), failure::set);
        run(400);
        r.saveNow("test");
        r.close();
        assertNull(failure.get());
        Recording back = Recording.open(Writer.list(dir.resolve("moments"), "*.bbx").get(0));
        same(back);
        assertTrue(back.lights.stream().anyMatch(l -> l.writers.equals("loaded")) && back.lights.stream().anyMatch(l -> l.writers.equals("game+shineko"))
                && back.lights.stream().anyMatch(l -> l.writers.equals("unseen")));
        assertTrue(back.skies.size() < 120, "rows " + back.skies.size());
    }

    /** Who shows it has the same light after any jumps, and it is never more than a second ahead of the recording. */
    @Test
    void anyWayToATickGivesTheSameLight() throws Exception {
        r = new Recorder(dir, new HashMap<>(), new Settings(true, false, 10, 0, 1 << 30), failure::set);
        run(400);
        r.saveNow("test");
        r.close();
        Recording back = Recording.open(Writer.list(dir.resolve("moments"), "*.bbx").get(0));
        Replay replay = new Replay(back);
        Map<Long, Map<Integer, byte[]>> seen = new HashMap<>();
        int[] halves = {0};
        Replay.Sink sink = new Replay.Sink() {
            @Override
            public void chunk(int x, int z) {
                Map<Integer, byte[]> all = new HashMap<>();
                for (int slot = -4; slot < 70; slot++) all.put(slot, replay.light(x, slot >> 1, z, (slot & 1) != 0));
                seen.put(Blocks.key(x, z), all);
            }

            @Override
            public void gone(int x, int z) {
                assertNotNull(seen.remove(Blocks.key(x, z)));
            }

            @Override
            public void block(int x, int y, int z, int cell) {
            }

            @Override
            public void light(int x, int y, int z, boolean sky) {
                seen.get(Blocks.key(x, z)).put(y * 2 + (sky ? 1 : 0), replay.light(x, y, z, sky));
                halves[0]++;
            }
        };
        long tick = 200;
        for (int jump = 0; jump < 200; jump++) {
            tick = Math.max(1, Math.min(400, random.nextInt(3) == 0 ? random.nextInt(400) : tick + random.nextInt(7) - 3));
            replay.to(tick);
            replay.tell(sink);
            WorldLog.At at = back.world.at(tick);
            assertEquals(at.seed(), replay.seed());
            for (Map.Entry<Long, Map<Integer, byte[]>> e : seen.entrySet()) for (int slot = -4; slot < 70; slot++) { // no blocks change here: nothing is moved
                byte[] real = at.lightOf((int) (e.getKey() >> 32), (int) (long) e.getKey(), slot >> 1, (slot & 1) != 0), is = e.getValue().get(slot);
                if (is != null) assertArrayEquals(real, is, "tick " + tick + " slot " + slot);
            }
        }
        assertTrue(halves[0] > 500, "halves " + halves[0]);
    }

    /** Light is found up to a second late: who watches sees it with the block that let it in, who asks sees it when it was found. */
    @Test
    void lightComesWithTheBlock() throws Exception {
        r = new Recorder(dir, new HashMap<>(), new Settings(true, false, 10, 0, 1 << 30), failure::set);
        r.worldBegins(0, 1L);
        byte[] dark = new byte[2048], day = new byte[2048];
        Arrays.fill(day, (byte) 255);
        for (int t = 1; t <= 90; t++) {
            r.beginTick();
            if (t == 1) for (int x = 0; x < 2; x++) {
                ChunkCopy c = r.copy();
                c.begin(x, 0, ChunkCopy.Why.NEW);
                r.chunk(c);
                real.put(Blocks.key(x, 0), new HashMap<>(Map.of(0, dark)));
                copy(Blocks.key(x, 0), Set.of(0), LightCopy.LOADED);
            }
            if (t == 30) r.block(5, 5, 5, 0, 0, r.name("dug"), 0);
            if (t == 43) for (int x = 0; x < 2; x++) { // the neighbour is lit by it too
                real.put(Blocks.key(x, 0), new HashMap<>(Map.of(0, day)));
                copy(Blocks.key(x, 0), Set.of(0), 2);
            }
            if (t == 80) { // nothing has changed near it for a long time
                real.put(Blocks.key(0, 0), new HashMap<>(Map.of(0, dark)));
                copy(Blocks.key(0, 0), Set.of(0), 2);
            }
            r.player(new PlayerTick());
            r.endTick();
            Thread.sleep(1);
        }
        r.saveNow("test");
        r.close();
        Recording back = Recording.open(Writer.list(dir.resolve("moments"), "*.bbx").get(0));
        Replay asked = new Replay(back), watched = Replay.toWatch(back);
        for (int t = 1; t <= 90; t++) for (int x = 0; x < 2; x++) {
            asked.to(t);
            watched.to(t);
            assertArrayEquals(t >= 43 && (x == 1 || t < 80) ? day : dark, asked.light(x, 0, 0, false), "asked at " + t);
            assertArrayEquals(t >= 30 && (x == 1 || t < 80) ? day : dark, watched.light(x, 0, 0, false), "watched at " + t);
        }
    }

    @Test
    void theBeginningIsDeletedAndTheRestIsWhole() throws Exception {
        long normal = Writer.segmentMillis;
        Writer.segmentMillis = 60;
        try {
            Settings shorter = new Settings(true, false, 10, 0, 1 << 30);
            shorter.keepMillis = 700;
            r = new Recorder(dir, new HashMap<>(), shorter, failure::set);
            run(1200);
            r.saveNow("test");
            r.close();
            assertNull(failure.get());
            Recording back = Recording.open(Writer.list(dir.resolve("moments"), "*.bbx").get(0));
            assertTrue(back.firstTick() > 100, "nothing was deleted");
            same(back);
        } finally {
            Writer.segmentMillis = normal;
        }
    }

    /** The disk stands still for seconds, many chunks blink: their light waits, nothing has to be begun anew. */
    @Test
    void aDiskThatStandsStillCostsNoCopies() throws Exception {
        r = new Recorder(dir, new HashMap<>(), new Settings(true, false, 10, 0, 1 << 30), failure::set);
        r.worldBegins(0, 1L);
        Set<Long> followed = new HashSet<>();
        int refused = 0, waited = 0;
        Writer.slowMillis = 1500;
        try {
            for (int t = 0; t < 120; t++) {
                r.beginTick();
                r.player(new PlayerTick());
                if (r.roomForCopies() && followed.size() < 400) for (int n = 0; n < 8; n++) {
                    ChunkCopy c = r.copy();
                    c.begin(followed.size(), 0, ChunkCopy.Why.NEW);
                    r.chunk(c);
                    followed.add(Blocks.key(followed.size(), 0));
                }
                if (r.roomForLight()) for (int n = 0; n < Math.min(60, followed.size()); n++) {
                    LightCopy c = r.lightCopy();
                    c.begin(n, 0, LightCopy.SHINEKO);
                    c.half(4, false, half());
                    r.light(c);
                }
                else waited++;
                r.endTick();
                if (!r.copiesTaken()) refused++;
                Thread.sleep(20);
            }
        } finally {
            Writer.slowMillis = 0;
        }
        r.close();
        assertNull(failure.get());
        assertEquals(0, refused, "ticks after which the whole world would be copied again");
        assertTrue(waited > 0, "the disk was never behind");
    }
}
