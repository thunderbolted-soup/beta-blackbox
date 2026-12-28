package blackbox.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class SettingsTest {
    @TempDir
    Path dir;
    final AtomicReference<Throwable> failure = new AtomicReference<>();
    final List<String> problems = new ArrayList<>();

    @Test
    void nothingGivenIsTheUsual() {
        Settings s = Settings.of(Collections.emptyMap(), problems);
        assertEquals(Collections.emptyList(), problems);
        assertEquals(Settings.DEFAULTS, s.values);
        assertTrue(s.recording && s.saveOnDeath && s.saveOnThreads && s.screenshots);
        assertEquals(2L << 30, s.diskBytes);
        assertEquals(Levels.NORMAL, s.levels);
    }

    @Test
    void whatMakesNoSenseIsUsualAndTold() {
        Map<String, Object> m = new HashMap<>();
        m.put("recording", "maybe");
        m.put("keepMinutes", 600);
        m.put("afterSeconds", "ten");
        m.put("diskGb", Double.NaN);
        m.put("mode", "loud");
        m.put("levels", "INFO ai=TRACE cats=DEBUG sound=LOUD");
        m.put("saveOnJump", "false");
        m.put("fromTheFuture", 1);
        Settings s = Settings.of(m, problems);
        assertTrue(s.recording);
        assertFalse(s.saveOnJump);
        assertEquals(10, s.keepMinutes);
        assertEquals(10, s.afterSeconds);
        assertEquals(2L << 30, s.diskBytes);
        assertEquals("INFO ai=TRACE", s.values.get("levels"));
        assertEquals(7, problems.size(), problems.toString());
        assertTrue(problems.contains("keepMinutes: '600' is not a whole number from 1 to 60, 10 is used"), problems.toString());
    }

    @Test
    void modes() {
        Map<String, Object> m = new HashMap<>();
        m.put("levels", "WARN move=TRACE ai=DEBUG damage=INFO");
        m.put("traceEntity", 812);
        assertEquals(Levels.NORMAL, Settings.of(m, problems).levels);
        m.put("mode", "detailed");
        assertEquals(Levels.detailed(812, 0), Settings.of(m, problems).levels);
        m.put("mode", "custom");
        Levels own = Settings.of(m, problems).levels;
        assertEquals(Level.TRACE, own.disk(Category.MOVE));
        assertEquals(Level.WARN, own.collected(Category.SOUND));
        assertEquals(Level.DEBUG, own.memory(Category.DAMAGE));
        assertEquals(Level.TRACE, own.memory(Category.AI)); // narrowed to one mob
        assertEquals(812, own.entity);
        assertEquals(Collections.emptyList(), problems);
    }

    @Test
    void aChangedLevelMakesTheModeCustomAndReadsBack() {
        Levels own = Levels.detailed(-1, 0).choose(Category.SOUND, Level.ERROR);
        assertEquals(Levels.Mode.CUSTOM, own.mode);
        assertEquals("DEBUG sound=WARN", own.text());
        assertEquals(own, Levels.custom(own.text(), -1, 0, problems));
    }

    @Test
    void theAgentReadsTheFileOfTheScreen() throws Exception {
        Path file = dir.resolve("blackbox.yml");
        Files.write(file, Arrays.asList("######", "##  CONFIG: x  ##", "", "# From 1 to 60", "keepMinutes: 7", "recording: false",
                "levels: \"INFO ai=TRACE\"", "mode: \"custom\"", "diskGb: 0.5"));
        Settings s = Settings.read(file, problems);
        assertEquals(Collections.emptyList(), problems);
        assertEquals(7, s.keepMinutes);
        assertFalse(s.recording);
        assertEquals(1L << 29, s.diskBytes);
        assertEquals(Level.TRACE, s.levels.disk(Category.AI));
        assertEquals(Settings.DEFAULTS, Settings.read(dir.resolve("none"), problems).values);
        assertEquals(1, problems.size());
    }

    // ---- what the recorder does with them

    private Recorder start(Settings s) {
        return new Recorder(dir, new HashMap<>(), s, failure::set);
    }

    private static void tick(Recorder r) {
        r.beginTick();
        r.player(new PlayerTick());
        r.endTick();
    }

    private List<String> moments() throws Exception {
        return Writer.list(dir.resolve("moments"), "*").stream().map(p -> p.getFileName().toString()).collect(Collectors.toList());
    }

    private void old(String... names) throws Exception {
        Files.createDirectories(dir.resolve("moments"));
        for (String n : names) Files.write(dir.resolve("moments").resolve(n), new byte[n.endsWith(".keep") ? 0 : 1000]);
    }

    @Test
    void aLowerLimitDeletesOldMomentsAtOnceButNotWhatIsKept() throws Exception {
        old("2001_key.bbx", "2002_demo.bbx", "2002_demo.bbx.keep", "2003_key.bbx", "2003_key.bbx.keep", "2004_key.bbx", "2005_key.bbx");
        Recorder r = start(new Settings(true, true, 10, 0, 1 << 30));
        Thread.sleep(600);
        assertEquals(7, moments().size());
        r.settings(new Settings(true, true, 10, 0, 2000));
        Thread.sleep(600);
        assertEquals(Arrays.asList("2002_demo.bbx", "2002_demo.bbx.keep", "2003_key.bbx", "2003_key.bbx.keep", "2004_key.bbx", "2005_key.bbx"), moments());
        r.settings(new Settings(true, true, 10, 0, 10));
        Thread.sleep(600);
        assertEquals(Arrays.asList("2002_demo.bbx", "2002_demo.bbx.keep", "2003_key.bbx", "2003_key.bbx.keep", "2005_key.bbx"), moments());
        assertEquals(1, r.usage().moments);
        assertEquals(2000, r.usage().keptBytes);
        r.keep("2005_key.bbx", true);
        r.keep("2002_demo.bbx", false);
        Thread.sleep(600);
        r.close();
        assertEquals(Arrays.asList("2003_key.bbx", "2003_key.bbx.keep", "2005_key.bbx", "2005_key.bbx.keep"), moments());
        assertNull(failure.get());
    }

    @Test
    void aDemoHoldsEverythingAndAMomentInsideItDoesNot() throws Exception {
        long normal = Writer.segmentMillis;
        Writer.segmentMillis = 100;
        try {
            Settings s = new Settings(true, true, 1, 0, 1 << 30);
            s.keepMillis = 300;
            Recorder r = start(s);
            for (int i = 0; i < 10; i++) step(r);
            assertTrue(r.startDemo());
            assertFalse(r.startDemo());
            for (int i = 0; i < 40; i++) step(r);
            assertEquals(40, r.demoTicks());
            r.requestSave("key");
            step(r);
            r.stopDemo();
            assertEquals(-1, r.demoTicks());
            for (int i = 0; i < 30; i++) step(r);
            r.close();
            assertNull(failure.get());
            List<String> all = moments();
            String demo = all.stream().filter(n -> n.contains("_demo") && n.endsWith(".bbx")).findFirst().get();
            assertTrue(all.contains(demo + ".keep"), all.toString());
            Recording whole = Recording.open(dir.resolve("moments").resolve(demo));
            assertEquals(Collections.emptyList(), whole.problems);
            assertEquals(51, whole.lastTick());
            assertTrue(whole.firstTick() == 10 || whole.firstTick() == 11, "first tick " + whole.firstTick());
            assertEquals(41, whole.players.size());
            Recording moment = Recording.open(dir.resolve("moments").resolve(all.stream().filter(n -> n.contains("_key")).findFirst().get()));
            assertTrue(moment.firstTick() > 20, "first tick " + moment.firstTick());
            Recording box = Recording.open(Writer.list(dir.resolve("live"), "*").get(0));
            assertTrue(box.firstTick() > 40, "the black box forgets again, first tick " + box.firstTick());
        } finally {
            Writer.segmentMillis = normal;
        }
    }

    private static void step(Recorder r) throws Exception {
        tick(r);
        Thread.sleep(30);
    }

    @Test
    void recordingSwitchedOffEndsTheDemo() throws Exception {
        Recorder r = start(new Settings(true, true, 10, 0, 1 << 30));
        tick(r);
        r.startDemo();
        tick(r);
        r.settings(r.settings().off());
        assertEquals(-1, r.demoTicks());
        r.close();
        assertEquals(2, moments().size(), moments().toString());
    }

    @Test
    void aDemoOfAKilledGameIsSavedEvenWithoutCrashMoments() throws Exception {
        Recorder r = start(new Settings(true, true, 10, 0, 1 << 30));
        tick(r);
        r.close();
        Path session = Writer.list(dir.resolve("live"), "*").get(0);
        Files.delete(session.resolve("closed"));
        Files.write(session.resolve("demo"), new byte[0]);
        Settings quiet = Settings.of(Collections.singletonMap("saveOnCrash", false), problems);
        Thread.sleep(1100); // the name of a session is its second
        start(quiet).close();
        assertEquals(2, moments().size(), moments().toString());
        assertTrue(moments().get(0).contains("demo+crash"));

        Path second = Writer.list(dir.resolve("live"), "*").get(0);
        Files.deleteIfExists(second.resolve("closed"));
        Thread.sleep(1100);
        start(quiet).close();
        assertEquals(2, moments().size(), "a crash without a demo is not saved: " + moments());
    }
}
