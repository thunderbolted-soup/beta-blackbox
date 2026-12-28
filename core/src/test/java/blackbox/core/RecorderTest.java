package blackbox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecorderTest {
    @TempDir Path dir;
    final AtomicReference<Throwable> failure = new AtomicReference<>();

    Recorder start(int afterSeconds) {
        return new Recorder(dir, Collections.singletonMap("game", "test"),
                new Settings(true, true, 10, afterSeconds, 1 << 30), failure::set);
    }

    static void tick(Recorder r, double y) {
        r.beginTick();
        PlayerTick p = new PlayerTick();
        p.y = y;
        p.fall = 0.1f;
        p.hp = 20;
        p.ground = true;
        r.player(p);
        r.endTick();
    }

    List<Path> moments() throws IOException {
        return Writer.list(dir.resolve("moments"), "*.bbx");
    }

    @Test
    void savedMomentReadsBackBitForBit() throws Exception {
        Recorder r = start(0);
        double odd = Math.nextUp(64.1);
        tick(r, odd);
        r.beginTick();
        r.event(new Event(Level.INFO, "damage", "hit", "player#1").with("cause", "fall").with("hp", 12).with("real", odd));
        r.requestSave("damage");
        r.player(new PlayerTick());
        r.endTick();
        r.close();
        assertNull(failure.get());
        Recording back = Recording.open(moments().get(0));
        assertEquals(Collections.emptyList(), back.problems);
        assertEquals(2, back.players.size());
        assertEquals(odd, back.players.get(0).y);
        assertEquals(0.1f, back.players.get(0).fall);
        assertTrue(back.players.get(0).ground);
        assertEquals("e1 t=2 INFO  damage  hit          player#1  cause=fall hp=12 real=64.1000", back.events.get(0).text());
        assertEquals("damage", back.manifest.get("reason"));
        assertEquals("test", back.passport.get("game"));
    }

    @Test
    void requestsWhileWaitingMakeOneMoment() throws Exception {
        Recorder r = start(1);
        for (int i = 0; i < 30; i++) {
            if (i < 10) r.requestSave("damage");
            if (i == 5) r.requestSave("key");
            tick(r, i);
        }
        r.close();
        assertEquals(1, moments().size());
        assertTrue(moments().get(0).toString().endsWith("_damage+key.bbx"));
    }

    @Test
    void laterRequestsPutTheSaveOffButNotForever() throws Exception {
        Recorder r = start(3);
        for (int i = 1; i <= 100; i++) {
            if (i <= 41) r.requestSave("damage");
            tick(r, i);
        }
        assertFalse(r.savePending());
        for (int i = 0; i < 1300; i++) {
            r.requestSave("damage");
            tick(r, i);
            if (i == 1100) assertTrue(r.savePending());
            if (i % 200 == 0) Thread.sleep(100); // the queue holds a thousand ticks
        }
        r.close();
        assertNull(failure.get());
        assertEquals(3, moments().size()); // the first lot, a minute of the second, its rest at the end
        double first = Double.MAX_VALUE; // made within one second, so the names do not tell the order
        for (Path moment : moments()) first = Math.min(first, Recording.open(moment).lastTick());
        assertEquals(100, first, 1);
    }

    @Test
    void crashIsSavedWithoutWaiting() throws Exception {
        Recorder r = start(10);
        tick(r, 1);
        r.event(new Event(Level.ERROR, "system", "crash", "game"));
        r.saveNow("crash");
        assertFalse(r.savePending());
        r.close();
        assertEquals("crash", Recording.open(moments().get(0)).events.get(0).name);
    }

    @Test
    void killedSessionIsRecoveredAndCutTailIsReported() throws Exception {
        Path dead = dir.resolve("live").resolve("2020-01-01_00-00-00");
        Recorder r = start(0);
        for (int i = 0; i < 50; i++) tick(r, i);
        r.close();
        Path session = Writer.list(dir.resolve("live"), "*").get(0);
        Files.createDirectories(dead);
        byte[] seg = Files.readAllBytes(session.resolve("seg-000001.bbs"));
        byte[] cut = Arrays.copyOf(seg, seg.length + 7);
        Files.write(dead.resolve("seg-000001.bbs"), cut);
        start(0).close();
        assertEquals(1, moments().size());
        assertTrue(moments().get(0).toString().endsWith("_crash.bbx"));
        Recording back = Recording.open(moments().get(0));
        assertEquals(50, back.players.size());
        assertTrue(back.problems.get(0).contains("unreadable") || back.problems.get(0).contains("cut off"), back.problems.toString());
        assertFalse(Files.exists(dead));
    }

    @Test
    void damagedBlockIsSkippedNotFatal() throws Exception {
        Recorder r = start(0);
        for (int i = 0; i < 40; i++) {
            tick(r, i);
            if (i == 20) Thread.sleep(1600); // two blocks
        }
        r.close();
        Path seg = Writer.list(Writer.list(dir.resolve("live"), "*").get(0), "seg-*").get(0);
        byte[] data = Files.readAllBytes(seg);
        data[data.length - 20] ^= 1;
        Files.write(seg, data);
        Recording back = Recording.open(seg.getParent());
        assertTrue(back.problems.get(0).contains("damaged block"));
        assertTrue(back.players.size() >= 20 && back.players.size() < 40);
    }

    @Test
    void failureTurnsRecordingOffAndDoesNotEscape() {
        Recorder r = start(0);
        tick(r, 1);
        r.injectFault();
        tick(r, 2);
        assertFalse(r.active());
        assertNotNull(failure.get());
        tick(r, 3);
        r.event(new Event(Level.INFO, "a", "b", "c"));
        r.close();
    }

    @Test
    void oldMinutesAreForgotten() throws Exception {
        long normal = Writer.segmentMillis;
        Writer.segmentMillis = 200;
        try {
            Settings s = new Settings(true, true, 1, 0, 1 << 30);
            s.keepMillis = 600;
            Recorder r = new Recorder(dir, new HashMap<>(), s, failure::set);
            for (int i = 0; i < 40; i++) {
                tick(r, i);
                Thread.sleep(50);
            }
            r.close();
            Recording back = Recording.open(Writer.list(dir.resolve("live"), "*").get(0));
            assertEquals(40, back.lastTick());
            assertTrue(back.firstTick() > 10 && back.firstTick() < 32, "first tick " + back.firstTick());
            assertEquals(Collections.emptyList(), back.problems);
        } finally {
            Writer.segmentMillis = normal;
        }
    }

    /** What moved on the disk leads back through every wire, though the wires themselves are detail for the memory. */
    @Test
    void changesThatLedToSomethingOnTheDiskGoThereToo() throws Exception {
        Recorder r = start(0);
        r.beginTick();
        long lever = r.event(new Event(Level.INFO, "interact", "use_block", "player#0"));
        long last = lever, idle = 0;
        for (int i = 0; i < 5; i++) {
            last = r.event(new Event(Level.DEBUG, "world", "block", "wire" + i).because(Link.Kind.CALL, last));
            idle = r.event(new Event(Level.DEBUG, "world", "block", "idle" + i).because(Link.Kind.CALL, last));
        }
        long open = r.reserve(); // a change that is still going on
        long sound = r.event(new Event(Level.INFO, "sound", "play", "block").because(Link.Kind.CALL, open));
        Event change = new Event(Level.DEBUG, "world", "block", "piston").because(Link.Kind.LATER, last);
        change.id = open;
        r.event(change);
        r.player(new PlayerTick());
        r.endTick();
        r.close();
        Recording back = Recording.open(Writer.list(dir.resolve("live"), "*").get(0)); // without the minute from memory
        Map<Long, Event> all = new HashMap<>();
        for (Event e : back.events) all.put(e.id, e);
        List<String> chain = new ArrayList<>();
        for (Event e = all.get(sound); e != null; e = e.links.isEmpty() ? null : all.get(e.links.get(0).event)) chain.add(e.who);
        assertEquals(List.of("block", "piston", "wire4", "wire3", "wire2", "wire1", "wire0", "player#0"), chain);
        assertNull(all.get(idle));
        assertNull(failure.get());
    }

    /** A menu: frames go on and ticks do not. */
    private static void pause(Recorder r, int millis) throws Exception {
        for (long until = System.currentTimeMillis() + millis; System.currentTimeMillis() < until; Thread.sleep(5)) {
            FrameTick f = new FrameTick();
            f.screen = "menu";
            r.frame(f);
            r.flush();
        }
        assertTrue(r.active());
    }

    @Test
    void aPauseDoesNotPushOutWhatWasPlayed() throws Exception {
        long normal = Writer.segmentMillis;
        Writer.segmentMillis = 50;
        try {
            Settings s = new Settings(true, true, 1, 0, 1 << 30);
            s.keepMillis = 1000;
            Recorder r = new Recorder(dir, new HashMap<>(), s, failure::set);
            for (int i = 0; i < 20; i++) {
                tick(r, i);
                Thread.sleep(2);
            }
            // the folder is made by the writer thread, which on a busy machine begins later than these ticks end
            for (long until = System.currentTimeMillis() + 10_000; Writer.list(dir.resolve("live"), "*").isEmpty() && System.currentTimeMillis() < until; ) Thread.sleep(10);
            Path live = Writer.list(dir.resolve("live"), "*").get(0);
            pause(r, 2000);
            int half = Writer.list(live, "seg-*").size();
            pause(r, 2000);
            int all = Writer.list(live, "seg-*").size();
            assertTrue(all < half + 10, "a pause takes more and more: " + half + ", then " + all);
            assertTrue(r.boxMillis() < 1000, "played " + r.boxMillis());
            assertTrue(r.startDemo());
            pause(r, 2000);
            tick(r, 20);
            r.saveNow("key");
            r.stopDemo();
            pause(r, 100);
            r.close();
            assertNull(failure.get());
            assertTrue(Writer.list(live, "seg-*").size() < all + 10, "the segments of the demo are still there");
            Recording demo = Recording.open(moments().stream().filter(p -> p.toString().contains("_demo")).findFirst().get());
            assertTrue(demo.framesInAll > 100, "frames of the demo: " + demo.framesInAll);
            Recording back = Recording.open(moments().stream().filter(p -> p.toString().contains("_key")).findFirst().get());
            assertEquals(1, back.firstTick());
            assertEquals(21, back.lastTick());
            assertEquals(Collections.emptyList(), back.problems);
        } finally {
            Writer.segmentMillis = normal;
        }
    }

    @Test
    void switchedOffRecordsNothing() throws Exception {
        Recorder r = start(0);
        r.settings(new Settings(false, true, 10, 0, 1 << 30));
        tick(r, 1);
        r.requestSave("key");
        r.close();
        assertTrue(moments().isEmpty());
        assertEquals(0, r.tick());
    }

    @Test
    void oldestMomentsGoWhenDiskIsFullButKeptOnesStay() throws Exception {
        Files.createDirectories(dir.resolve("moments"));
        for (String n : new String[]{"2001_a.bbx", "2002_b.bbx", "2003_c.bbx"}) Files.write(dir.resolve("moments").resolve(n), new byte[1000]);
        Files.write(dir.resolve("moments").resolve("2001_a.bbx.keep"), new byte[0]);
        Recorder r = new Recorder(dir, new HashMap<>(), new Settings(true, true, 10, 0, 2500), failure::set);
        r.requestSave("key");
        tick(r, 1);
        r.close();
        List<String> left = new ArrayList<>();
        for (Path p : moments()) left.add(p.getFileName().toString().substring(0, 4));
        assertEquals("2001", left.get(0));
        assertFalse(left.contains("2002"));
        assertTrue(left.size() >= 2);
    }

    /** Nothing of this may stop a recording: the disk belongs to the user, and other programs hold and lock files. */
    @Test
    void lockedOldMomentStaysAndRecordingGoesOn() throws Exception {
        Files.createDirectories(dir.resolve("moments"));
        for (String n : new String[]{"2001_a.bbx", "2002_b.bbx", "2003_c.bbx"}) Files.write(dir.resolve("moments").resolve(n), new byte[1000]);
        Path locked = dir.resolve("moments").resolve("2001_a.bbx");
        locked.toFile().setReadOnly();
        try {
            Recorder r = new Recorder(dir, new HashMap<>(), new Settings(true, true, 10, 0, 2500), failure::set);
            r.requestSave("key");
            tick(r, 1);
            r.close();
            assertNull(failure.get());
            assertTrue(r.takeTrouble().startsWith("2001_a.bbx"));
            List<Path> left = moments();
            assertEquals(locked, left.get(0));
            assertTrue(left.get(left.size() - 1).toString().endsWith("_key.bbx"));
        } finally {
            locked.toFile().setWritable(true);
        }
    }

    @Test
    void brokenOldSessionDoesNotStopTheNewOne() throws Exception {
        Path dead = dir.resolve("live").resolve("2020-01-01_00-00-00");
        Files.createDirectories(dead.resolve("seg-000001.bbs")); // a folder where a file should be: it can be neither read nor packed
        Files.write(dead.resolve("seg-000001.bbs").resolve("x"), new byte[1]);
        Recorder r = start(0);
        tick(r, 1);
        r.requestSave("key");
        tick(r, 2);
        r.close();
        assertNull(failure.get());
        assertTrue(r.takeTrouble().startsWith("old session"));
        assertEquals(1, moments().size());
    }

    @Test
    void busyEventsLogDoesNotStopRecording() throws Exception {
        Files.createDirectories(dir.resolve("events.log")); // cannot be opened, like a file that another program has locked
        Files.createDirectories(dir.resolve("events.previous.log"));
        Files.write(dir.resolve("events.previous.log").resolve("x"), new byte[1]);
        Recorder r = start(0);
        tick(r, 1);
        r.event(new Event(Level.INFO, "damage", "hit", "player#1"));
        r.requestSave("key");
        tick(r, 2);
        r.close();
        assertNull(failure.get());
        assertEquals("hit", Recording.open(moments().get(0)).events.get(0).name);
    }

    @Test
    void whatIsLeftOfAKilledSaveIsCleared() throws Exception {
        Path moments = Files.createDirectories(dir.resolve("moments"));
        Files.write(moments.resolve("2001_demo.bbx.part"), new byte[1000]);
        Files.write(moments.resolve("2001_demo.bbx.keep"), new byte[0]);
        Files.write(moments.resolve("2000_demo.bbx"), new byte[10]);
        Files.write(moments.resolve("2000_demo.bbx.keep"), new byte[0]);
        start(0).close();
        assertNull(failure.get());
        List<Path> left = Writer.list(moments, "*");
        assertEquals(2, left.size(), left.toString());
        assertTrue(left.get(0).toString().endsWith("2000_demo.bbx"));
    }

    @Test
    void failedSaveLeavesNoHalfAndTheNextStartRecovers() throws Exception {
        Files.write(dir.resolve("moments"), new byte[0]); // nothing can be saved into it
        Recorder r = start(0);
        for (int i = 0; i < 20; i++) tick(r, i);
        r.requestSave("key");
        tick(r, 20);
        r.close();
        assertNotNull(failure.getAndSet(null));
        Files.delete(dir.resolve("moments"));
        Path live = Writer.list(dir.resolve("live"), "*").get(0);
        Files.move(live, live.resolveSibling("2020-01-01_00-00-00")); // it was a minute ago, not in this very second
        start(0).close();
        assertNull(failure.get());
        assertEquals(21, Recording.open(moments().get(0)).players.size());
    }

    @Test
    void linksReadBackAndInnerEventsKeepTheirPlace() throws Exception {
        Recorder r = start(0);
        r.beginTick();
        Event outer = new Event(Level.INFO, "damage", "hit", "player#1");
        outer.id = r.reserve();
        long inner = r.event(new Event(Level.INFO, "move", "knockback", "player#1").because(Link.Kind.CALL, outer.id));
        r.event(outer.because(Link.Kind.LATER, 7).because(Link.Kind.STATE, 8, "fall").because(Link.Kind.INPUT, 9).because(Link.Kind.CALL, 0));
        r.requestSave("key");
        r.endTick();
        r.close();
        Recording back = Recording.open(moments().get(0));
        assertEquals(outer.id, back.events.get(0).id);
        assertEquals(inner, back.events.get(1).id);
        assertTrue(back.events.get(0).text().endsWith("  <state:fall:e8,later:e7,input:e9"), back.events.get(0).text());
        assertTrue(back.events.get(1).text().endsWith("  <e1"), back.events.get(1).text());
    }

    @Test
    void filesOfTheFirstVersionStillOpen() throws Exception {
        Recorder r = start(0);
        r.beginTick();
        r.event(new Event(Level.INFO, "damage", "hit", "player#1").with("cause", "fall"));
        r.endTick();
        r.close();
        Path seg = Writer.list(Writer.list(dir.resolve("live"), "*").get(0), "seg-*").get(0);
        byte[] data = Files.readAllBytes(seg);
        data[7] = 1; // an event without links has the same bytes in both versions
        Files.write(seg, data);
        Recording back = Recording.open(seg.getParent());
        assertEquals(Collections.emptyList(), back.problems);
        assertEquals("fall", back.events.get(0).fields.get("cause"));
    }

    /** Causes that were left out by their level come after the damage they led to, some of them long after their time. */
    @Test
    void theLogIsWhatTheRecordingReads() throws Exception {
        Recorder r = new Recorder(dir, new HashMap<>(), new Settings(true, true, 10, 0, 1 << 30, Levels.NORMAL.with(Category.MOVE, Level.ERROR, Level.DEBUG)), failure::set);
        Random random = new Random(5);
        List<Long> kept = new ArrayList<>();
        for (int t = 0; t < 600; t++) {
            r.beginTick();
            r.player(new PlayerTick());
            Event outer = new Event(Level.INFO, "ai", "thinks", "zombie#1");
            outer.id = r.reserve();
            for (int n = random.nextInt(60); n > 0; n--) {
                Event e = new Event(random.nextInt(3) == 0 ? Level.DEBUG : Level.INFO, random.nextBoolean() ? "move" : "ai", "step", "pig#" + n).with("n", n);
                if (!kept.isEmpty()) e.because(Link.Kind.STATE, kept.get(random.nextInt(kept.size())), "x");
                long id = r.event(e);
                if (random.nextInt(40) == 0) kept.add(id);
            }
            r.event(outer);
            if (t % 50 == 49) {
                Event hit = new Event(Level.INFO, "damage", "hit", "player#0").because(Link.Kind.CALL, kept.get(t < 300 ? kept.size() - 1 : random.nextInt(kept.size())));
                hit.vital = true;
                r.event(hit);
            }
            r.endTick();
            if (t % 20 == 0) Thread.sleep(5);
        }
        r.saveNow("test");
        r.close();
        assertNull(failure.get());
        Path moment = moments().get(0);
        Recording back = Recording.open(moment);
        StringBuilder lines = new StringBuilder();
        for (Event e : back.events) lines.append(e.text()).append('\n');
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(moment.toFile())) {
            assertEquals(lines.toString(), new String(Recording.all(zip.getInputStream(zip.getEntry("events.log"))), java.nio.charset.StandardCharsets.UTF_8));
        }
        List<Path> segments = Writer.list(Writer.list(dir.resolve("live"), "*").get(0), "seg-*.bbs");
        java.io.ByteArrayOutputStream patient = new java.io.ByteArrayOutputStream(), hasty = new java.io.ByteArrayOutputStream();
        new Digest(segments, null).log(patient);
        int normal = Digest.latest;
        Digest.latest = 100; // things come later than that, so it has to look twice
        try {
            new Digest(segments, null).log(hasty);
        } finally {
            Digest.latest = normal;
        }
        assertEquals(patient.toString("UTF-8"), hasty.toString("UTF-8"));
        assertEquals((long) back.events.size(), back.manifest.get("events"));
        assertEquals(back.firstTick(), back.manifest.get("firstTick"));
        assertTrue(back.events.size() > 15_000, "events " + back.events.size());
    }

    /** One row for every frame that is different, and small pictures of the last minute only. */
    @Test
    void whatWasDrawnAndSmallPictures() throws Exception {
        Recorder r = start(0);
        DrawnFrame d = new DrawnFrame();
        byte[] pixels = new byte[32 * 18 * 4];
        for (int i = 1; i <= Recorder.MEMORY_TICKS + 100; i++) {
            d.sections = i / 10;
            d.entities = 300;
            r.drawn(d);
            FrameTick f = new FrameTick();
            f.screen = "none";
            r.frame(f);
            if (i % 50 == 0) r.smallPicture(pixels, 32, 18, i);
            tick(r, 0);
        }
        r.requestSave("key");
        tick(r, 0);
        r.close();
        assertNull(failure.get());
        Recording back = Recording.open(moments().get(0));
        assertEquals(Collections.emptyList(), back.problems);
        assertEquals((Recorder.MEMORY_TICKS + 100) / 10 + 1, back.drawn.size());
        DrawnFrame last = back.drawn.get(back.drawn.size() - 1);
        assertEquals(Recorder.MEMORY_TICKS / 10 + 10, last.sections);
        assertEquals(300, last.entities);
        List<String> small = new ArrayList<>(back.screens);
        Collections.sort(small);
        assertFalse(small.isEmpty()); // some may be left out, this goes faster than any game
        assertTrue(small.get(0).compareTo("screens/small/t000150.jpg") >= 0, small.get(0));
        try (var zip = new java.util.zip.ZipFile(moments().get(0).toFile())) {
            assertEquals(32, javax.imageio.ImageIO.read(zip.getInputStream(zip.getEntry(small.get(0)))).getWidth());
        }
    }
}
