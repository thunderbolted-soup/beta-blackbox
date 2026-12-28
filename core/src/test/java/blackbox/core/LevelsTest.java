package blackbox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/** What goes to the disk, what stays in memory, and what is never lost. */
class LevelsTest {
    @TempDir Path dir;
    final AtomicReference<Throwable> failure = new AtomicReference<>();
    final int light = Recorder.lightLimit, heavy = Recorder.heavyLimit;

    @AfterEach
    void restore() {
        Writer.slowMillis = 0;
        Recorder.lightLimit = light;
        Recorder.heavyLimit = heavy;
        assertNull(failure.get());
    }

    Recorder start(Levels levels, int afterSeconds) {
        return new Recorder(dir, new HashMap<>(), new Settings(true, true, 10, afterSeconds, 1 << 30, levels), failure::set);
    }

    static Event event(Level level, String category, String name) {
        return new Event(level, category, name, "player#1");
    }

    Recording live() throws Exception {
        return Recording.open(Writer.list(dir.resolve("live"), "*").get(0));
    }

    Recording moment() throws Exception {
        return Recording.open(Writer.list(dir.resolve("moments"), "*.bbx").get(0));
    }

    static Set<String> names(Recording r) {
        Set<String> all = new TreeSet<>();
        for (Event e : r.events) all.add(e.name);
        return all;
    }

    static Event named(Recording r, String name) {
        return r.events.stream().filter(e -> e.name.equals(name)).findFirst().orElseThrow(() -> new AssertionError(name + " not in " + names(r)));
    }

    @Test
    void detailIsInTheMomentAndNotOnTheDisk() throws Exception {
        Recorder r = start(Levels.NORMAL, 1);
        for (int t = 1; t <= 3000; t++) {
            r.beginTick();
            long path = r.event(event(Level.DEBUG, "ai", "path" + t));
            if (t % 100 == 0) r.event(event(Level.INFO, "ai", "attack" + t).because(Link.Kind.STATE, path, "path"));
            r.event(event(Level.TRACE, "ai", "node"));
            r.player(new PlayerTick());
            if (t == 2900) r.requestSave("key");
            r.endTick();
            if (t % 200 == 0) Thread.sleep(50);
        }
        r.close();
        Recording disk = live(), saved = moment();
        assertEquals(30, disk.events.size());
        assertTrue(named(disk, "attack2900").statesOff);
        assertTrue(named(disk, "attack2900").text().endsWith("  <state:off"));
        assertEquals("state:path:e" + named(saved, "path2900").id, named(saved, "attack2900").links.get(0).toString());
        assertFalse(names(saved).contains("node"));
        long first = saved.events.stream().filter(e -> e.level == Level.DEBUG).mapToLong(e -> e.tick).min().orElse(0);
        // a minute before it was asked for, not before it was saved
        assertTrue(first <= 1700 && first > 1600, "detail from tick " + first);
        for (long t = 1700; t <= 2920; t++) assertTrue(names(saved).contains("path" + t), "tick " + t);
        assertEquals(Collections.emptyList(), saved.problems);
    }

    @Test
    void damageBringsItsCausesWhateverTheLevels() throws Exception {
        Levels quiet = Levels.NORMAL;
        for (Category c : Category.values()) quiet = quiet.with(c, Level.ERROR, Level.ERROR);
        Recorder r = start(quiet, 0);
        r.beginTick();
        long key = r.event(event(Level.INFO, "input", "key"));
        long jump = r.event(event(Level.INFO, "move", "jump").because(Link.Kind.INPUT, key));
        r.event(event(Level.INFO, "move", "unrelated"));
        r.endTick();
        r.beginTick();
        long blast = r.reserve(); // is still going on when the player is hurt, and is recorded after that
        long path = r.event(event(Level.DEBUG, "ai", "path"));
        Event hit = event(Level.INFO, "damage", "hit").because(Link.Kind.STATE, jump, "fall").because(Link.Kind.CALL, blast);
        hit.vital = true;
        r.event(hit);
        Event explosion = event(Level.INFO, "world", "explosion").because(Link.Kind.LATER, path);
        explosion.id = blast;
        r.event(explosion);
        r.event(event(Level.WARN, "sound", "missing"));
        r.endTick();
        r.close();
        Recording back = live();
        assertEquals(Set.of("key", "jump", "path", "explosion", "hit", "missing"), names(back));
        assertEquals("state:fall:e" + jump, named(back, "hit").links.get(0).toString());
    }

    @Test
    void stateLinksOfAnEventOnTheDiskComeWithTheDamage() throws Exception {
        Recorder r = start(Levels.NORMAL, 0);
        r.beginTick();
        long left = r.event(event(Level.INFO, "move", "left_ground"));
        long fall = r.event(event(Level.INFO, "move", "fall_start").because(Link.Kind.STATE, left, "ground"));
        r.event(event(Level.INFO, "move", "other").because(Link.Kind.STATE, left, "ground"));
        r.endTick();
        r.beginTick();
        Event hit = event(Level.INFO, "damage", "hit").because(Link.Kind.STATE, fall, "fall");
        hit.vital = true;
        r.event(hit);
        r.endTick();
        r.close();
        Recording back = live();
        assertEquals("state:ground:e" + left, named(back, "fall_start").links.get(0).toString());
        assertFalse(named(back, "fall_start").statesOff);
        assertTrue(named(back, "other").statesOff);
    }

    @Test
    void detailedModeTakesDebugToTheDisk() throws Exception {
        assertEquals(Level.DEBUG, Levels.detailed(-1, 0).collected(Category.AI));
        assertEquals(Level.TRACE, Levels.detailed(-1, 8).memory(Category.AI));
        assertEquals(Level.TRACE, Levels.detailed(0, 0).memory(Category.AI));
        Recorder r = start(Levels.detailed(812, 0), 0);
        r.beginTick();
        r.event(event(Level.DEBUG, "ai", "path"));
        r.event(event(Level.TRACE, "ai", "node"));
        r.requestSave("key");
        r.endTick();
        r.close();
        assertEquals(Set.of("path"), names(live()));
        assertEquals(Set.of("path", "node"), names(moment()));
        assertEquals("{mode=detailed, disk=DEBUG, memory=TRACE, trace=entity 812}", live().levels.toString());
    }

    @Test
    void aChangeOfLevelsActsAtOnceAndIsRecorded() throws Exception {
        Recorder r = start(Levels.NORMAL, 0);
        r.beginTick();
        r.event(event(Level.INFO, "sound", "before"));
        r.settings(new Settings(true, true, 10, 0, 1 << 30, Levels.NORMAL.with(Category.SOUND, Level.WARN, Level.WARN)));
        r.event(event(Level.INFO, "sound", "after"));
        r.settings(new Settings(true, false, 10, 0, 1 << 30, Levels.NORMAL.with(Category.SOUND, Level.WARN, Level.WARN))); // the same levels
        r.endTick();
        r.close();
        assertEquals(Set.of("before", "levels"), names(live()));
        assertEquals(2, live().events.size());
        assertEquals("custom", named(live(), "levels").fields.get("mode"));
        assertEquals("INFO sound=WARN", named(live(), "levels").fields.get("disk"));
    }

    @Test
    void aSlowDiskTakesDetailFirstAndNeverTheDamage() throws Exception {
        Recorder.lightLimit = 100_000;
        Recorder.heavyLimit = 200_000;
        Recorder r = start(Levels.detailed(-1, 0), 0);
        Writer.slowMillis = 400;
        List<Long> hits = new ArrayList<>(), warnings = new ArrayList<>(), causes = new ArrayList<>();
        long worst = 0;
        for (int t = 1; t <= 600; t++) {
            if (t == 400) Writer.slowMillis = 0;
            long start = System.nanoTime();
            r.beginTick();
            for (int i = 0; i < 40; i++) r.event(event(Level.DEBUG, "ai", "path").with("nodes", "(12,64,8)(12,64,9)(13,64,10)(13,63,11)"));
            long cause = r.event(event(Level.INFO, "move", "land"));
            r.event(event(Level.INFO, "move", "step"));
            if (t % 50 == 0) {
                warnings.add(r.event(event(Level.WARN, "move", "teleport")));
                Event hit = event(Level.INFO, "damage", "hit").because(Link.Kind.CALL, cause);
                hit.vital = true;
                hits.add(r.event(hit));
                causes.add(cause);
            }
            r.player(new PlayerTick());
            r.endTick();
            if (t > 100) worst = Math.max(worst, System.nanoTime() - start);
            Thread.sleep(5);
        }
        r.close();
        Recording back = live();
        Set<Long> ids = new HashSet<>();
        long steps = 0, paths = 0;
        for (Event e : back.events) {
            ids.add(e.id);
            if (e.name.equals("step")) steps++;
            if (e.name.equals("path")) paths++;
        }
        assertTrue(ids.containsAll(hits) && ids.containsAll(warnings) && ids.containsAll(causes));
        assertTrue(paths < 600 * 40 / 2, "paths " + paths);
        assertTrue(steps > paths / 40, "INFO holds out longer: " + steps + " of 600, " + paths + " of 24000");
        List<Event> gaps = back.events.stream().filter(e -> e.name.equals("gap")).collect(java.util.stream.Collectors.toList());
        assertFalse(gaps.isEmpty());
        long lostDetail = 0, lostEvents = 0, lostRows = 0;
        for (Event g : gaps) {
            lostDetail += (Long) g.fields.get("detail");
            lostEvents += (Long) g.fields.get("events");
            lostRows += (Long) g.fields.get("ticks");
        }
        assertEquals(600 * 40 - paths, lostDetail); // every one is accounted for
        assertEquals(600 - back.players.size(), lostRows);
        assertTrue(lostEvents >= 600 - steps);
        assertTrue(worst < 200_000_000, "the game waited " + worst / 1e6 + " ms"); // one write takes 400
    }

    /** The player quits, and the disk is so far behind that the queue is full. */
    @Test
    void aSaveAskedForAtExitIsNotLostToAFullQueue() throws Exception {
        Recorder r = start(Levels.NORMAL, 10);
        Writer.slowMillis = 8000;
        for (int t = 1; t <= 1100; t++) {
            r.beginTick();
            r.event(event(Level.INFO, "ai", "attack"));
            r.player(new PlayerTick());
            r.endTick();
        }
        r.event(event(Level.INFO, "ai", "last"));
        r.requestSave("end");
        r.close(100);
        Writer.slowMillis = 0;
        Path closed = Writer.list(dir.resolve("live"), "*").get(0).resolve("closed");
        for (int i = 0; i < 600 && !Files.exists(closed); i++) Thread.sleep(50);
        assertTrue(named(moment(), "last").tick > 0);
    }

    @Test
    void linksToWhatWasNotAskedForSayWhatItWas() {
        Link link = new Link(Link.Kind.STATE, Link.off(Category.AI, Level.DEBUG), "path");
        assertEquals("ai DEBUG", link.off());
        assertEquals("state:path:off(ai,DEBUG)", link.toString());
        for (Category c : Category.values()) for (Level l : Level.values()) {
            assertEquals(c.id + " " + l, new Link(Link.Kind.CALL, Link.off(c, l), null).off());
        }
    }
}
