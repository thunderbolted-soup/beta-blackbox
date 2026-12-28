package blackbox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Who watches reads a recording by the window, and must not be able to tell. */
class ReelTest {
    @TempDir Path dir;

    private Path live() throws Exception {
        long normal = Writer.segmentMillis;
        Writer.segmentMillis = 60; // many short pieces
        try {
            WorldTest world = new WorldTest();
            world.dir = dir;
            world.r = world.start(10);
            for (int i = 0; i < 8; i++) {
                world.run(100, true);
                Thread.sleep(70);
            }
            world.r.saveNow("test");
            world.r.close();
        } finally {
            Writer.segmentMillis = normal;
        }
        return Writer.list(dir.resolve("moments"), "*.bbx").get(0);
    }

    @Test
    void theWindowShowsTheSameAsAllOfIt() throws Exception {
        Path file = live();
        long room = Reel.ROOM;
        try {
            for (long some : new long[]{room, 1}) { // and with room for next to nothing
                Reel.ROOM = some;
                Recording whole = Recording.open(file);
                try (Reel reel = Reel.open(file, new Reel.Progress())) {
                    assertTrue(reel.world());
                    assertEquals(whole.problems, reel.recording.problems);
                    assertEquals(whole.events.size(), reel.recording.events.size());
                    assertTrue(whole.segments > 4, "pieces " + whole.segments);
                    assertEquals(0, WatchCheck.check("", Seek.toWatch(whole), reel.seek(), whole.firstTick(), whole.lastTick(), 80, 7));
                    Map<Long, Integer> changes = new HashMap<>();
                    for (BlockChange c : whole.blocks) if (!"decorated".equals(c.how)) changes.merge(c.tick, 1, Integer::sum);
                    for (long t = whole.lastTick(); t >= whole.firstTick(); t--) assertEquals(changes.getOrDefault(t, 0), reel.changes(t).size(), "tick " + t);
                }
            }
        } finally {
            Reel.ROOM = room;
        }
    }

    @Test
    void whatIsLostIsToldAndNothingElse() throws Exception {
        Path file = live();
        List<Path> pieces = new ArrayList<>(Shared.all(dir.resolve("moments")));
        pieces.removeIf(p -> !p.getFileName().toString().startsWith("seg-"));
        Files.delete(pieces.get(pieces.size() / 2));
        Recording whole = Recording.open(file);
        try (Reel reel = Reel.open(file, new Reel.Progress())) {
            assertEquals(whole.problems, reel.recording.problems);
            assertEquals(1, reel.recording.holes().size());
            Reel other = Reel.open(file, new Reel.Progress());
            assertEquals(0, WatchCheck.check("", other.seek(), reel.seek(), whole.firstTick(), whole.lastTick(), 80, 7));
            other.close();
        }
        for (Path p : Shared.all(dir.resolve("moments"))) Files.delete(p);
        try (Reel reel = Reel.open(file, new Reel.Progress())) {
            assertFalse(reel.world());
            assertTrue(reel.recording.lostFolder.endsWith(".chunks"));
        }
    }

    @Test
    void mapByPlaceIsAMap() {
        LongMap<Integer> map = new LongMap<>();
        Map<Long, Integer> real = new HashMap<>();
        Random dice = new Random(2);
        for (int i = 0; i < 200_000; i++) {
            long key = Blocks.key(dice.nextInt(40) - 20, dice.nextInt(40) - 20);
            if (dice.nextInt(3) > 0) assertEquals(real.put(key, i), map.put(key, i));
            else assertEquals(real.remove(key), map.remove(key));
            if (i % 20_000 == 0) {
                assertEquals(real, map);
                LongMap<Integer> copy = new LongMap<>(map);
                copy.values().removeIf(v -> v % 2 == 0);
                real.values().removeIf(v -> v % 2 == 0);
                assertEquals(real, copy);
                map = copy;
            }
        }
        assertEquals(real.size(), map.size());
        assertEquals(real, map);
    }
}
