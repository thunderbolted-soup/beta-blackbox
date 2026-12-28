package blackbox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ShelfTest {
    @TempDir Path dir;

    private List<Path> moments() throws Exception {
        WorldTest world = new WorldTest();
        world.dir = dir;
        world.r = world.start(10);
        for (int i = 0; i < 3; i++) {
            world.run(150, false);
            Event e = new Event(Level.INFO, "damage", i == 1 ? "death" : "hit", "player#0").with("cause", "fall").with("by", "none").with("dealt", 3 + i);
            world.r.event(e);
            world.run(5, false);
            world.r.saveNow("test");
            for (int wait = 0; Writer.list(dir.resolve("moments"), "*.bbx").size() <= i && wait < 500; wait++) Thread.sleep(10);
        }
        world.r.close();
        return Writer.list(dir.resolve("moments"), "*.bbx");
    }

    @Test
    void oneGoesAndTheOthersStayWhole() throws Exception {
        List<Path> files = moments();
        assertEquals(3, files.size());
        Path at = dir.resolve("moments");
        List<Shelf.Item> all = Shelf.all(at);
        assertEquals(3, all.size());
        for (Shelf.Item i : all) assertNull(i.broken);
        assertTrue(all.get(0).when >= all.get(2).when);

        Map<Path, String> before = new HashMap<>();
        for (Shelf.Item i : all) before.put(i.file, told(i.file));
        assertEquals("death", Shelf.story(all.get(0).file).end.name);
        assertEquals(2, Shelf.story(all.get(0).file).hits);
        assertEquals("fall", Shelf.story(all.get(2).file).end.fields.get("cause"));

        Shelf.keep(all.get(1), true);
        assertTrue(all.get(1).kept());
        long room = room(at), frees = Shelf.frees(all.get(1));
        Shelf.delete(all.get(1));
        assertEquals(room - frees, room(at));
        assertEquals(2, Shelf.all(at).size());
        assertFalse(Files.exists(Moments.markOf(all.get(1).file)));
        for (int i : new int[]{0, 2}) assertEquals(before.get(all.get(i).file), told(all.get(i).file));

        Path one = Shelf.export(all.get(0)), again = Shelf.export(all.get(0));
        assertNotEquals(one, again);
        assertEquals(before.get(all.get(0).file), told(one));
        Shelf.delete(all.get(0));
        Shelf.delete(all.get(2));
        assertEquals(List.of(), Writer.list(at, "*")); // and no folder of pieces either
        assertEquals(before.get(all.get(0).file), told(one));
    }

    @Test
    void spoiledOneIsNamedAndTheOthersWork() throws Exception {
        List<Path> files = moments();
        Files.write(files.get(1), new byte[]{1, 2, 3});
        List<Shelf.Item> all = Shelf.all(dir.resolve("moments"));
        assertEquals(1, all.stream().filter(i -> i.broken != null && i.file.equals(files.get(1))).count());
        assertEquals(3, all.size());
        for (Path p : Shared.all(dir.resolve("moments"))) if (p.getFileName().toString().startsWith("seg-")) {
            Files.delete(p);
            break;
        }
        assertTrue(Shelf.all(dir.resolve("moments")).stream().anyMatch(i -> i.lost > 0));
    }

    private static long room(Path folder) throws Exception {
        long sum = 0;
        for (Path p : Writer.list(folder, "*.bbx")) sum += Files.size(p);
        for (Path p : Shared.all(folder)) sum += Files.size(p);
        return sum;
    }

    private static String told(Path file) throws Exception {
        Recording r = Recording.open(file);
        assertEquals(List.of(), r.problems);
        return r.events.size() + " " + r.players.size() + " " + r.blocks.size() + " " + r.chunks.size() + " " + r.world.at(r.lastTick()).chunks().size();
    }
}
