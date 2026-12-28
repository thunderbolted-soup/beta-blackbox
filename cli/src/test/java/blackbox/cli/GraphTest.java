package blackbox.cli;

import static org.junit.jupiter.api.Assertions.*;

import blackbox.core.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GraphTest {
    @TempDir Path dir;

    static Event event(String category, String name) {
        return new Event(Level.INFO, category, name, "player#1");
    }

    /** Three events before what is kept, then a chain, then a hole in the numbers. */
    Recording recording() throws Exception {
        Recorder r = new Recorder(dir, Map.of(), Settings.defaults(), t -> fail(t));
        for (int i = 0; i < 3; i++) r.reserve();
        r.beginTick();
        long key = r.event(event("input", "key"));                                                             // e4
        long jump = r.event(event("move", "jump").because(Link.Kind.INPUT, key));                              // e5
        r.reserve();                                                                                           // e6
        long land = r.event(event("move", "land").because(Link.Kind.STATE, jump, "fall").because(Link.Kind.LATER, 2)); // e7
        Event hit = event("damage", "hit").because(Link.Kind.CALL, land).because(Link.Kind.STATE, jump, "velocity").because(Link.Kind.LATER, 6);
        hit.vital = true;
        r.event(hit);                                                                                          // e8
        r.endTick();
        r.close();
        try (var sessions = Files.list(dir.resolve("live"))) {
            return Recording.open(sessions.findFirst().orElseThrow());
        }
    }

    @Test
    void causesAreFollowedToTheirEnds() throws Exception {
        Recording r = recording();
        assertEquals("""
                e8 t=1 INFO damage hit player#1
                ├─ [call] e7 t=1 INFO move land player#1
                │  ├─ [state: fall] e5 t=1 INFO move jump player#1
                │  │  └─ [input] e4 t=1 INFO input key player#1
                │  │     └─ the player pressed it
                │  └─ [later] e2: older than this recording, which starts at tick 1
                ├─ [state: velocity] e5 move.jump, shown above
                └─ [later] e6: left out by its level: the disk took INFO; more detail is kept in memory for a minute and is only in saved moments""", String.join("\n", new Graph(r).tree(r.events.get(3), true)).replaceAll(" +\n", "\n"));
    }

    @Test
    void effectsGoForward() throws Exception {
        Recording r = recording();
        List<String> tree = new Graph(r).tree(r.events.get(0), false);
        assertEquals(5, tree.size());
        assertTrue(tree.get(2).contains("e7") && tree.get(3).contains("e8"), tree.toString());
        assertEquals("└─ nothing recorded came of it", new Graph(r).tree(r.events.get(3), false).get(1));
        assertTrue(Json.write(new Graph(r).json(r.events.get(3), true)).contains("the player pressed it"));
    }

    /** A chain must not look finished where a level cut it. */
    @Test
    void anEndMadeByALevelSaysSo() throws Exception {
        Recorder r = new Recorder(dir, Map.of(), Settings.defaults(), t -> fail(t));
        r.beginTick();
        long jump = r.event(event("move", "jump"));
        r.event(event("ai", "attack").because(Link.Kind.STATE, Link.off(Category.AI, Level.DEBUG), "path"));
        r.event(event("move", "fall_start").because(Link.Kind.STATE, jump, "ground"));
        Event hit = event("damage", "hit").because(Link.Kind.CALL, Link.off(Category.AI, Level.DEBUG));
        hit.vital = true;
        r.event(hit);
        r.event(new Event(Level.WARN, "system", "gap", "recorder").with("from", 5).with("to", 9).with("first", "e10").with("last", "e20"));
        Event late = event("damage", "death").because(Link.Kind.CALL, 12);
        late.vital = true;
        r.event(late);
        r.endTick();
        r.close();
        Recording back;
        try (var sessions = Files.list(dir.resolve("live"))) {
            back = Recording.open(sessions.findFirst().orElseThrow());
        }
        Graph graph = new Graph(back);
        assertTrue(graph.tree(back.events.get(1), true).get(1).startsWith("└─ what it read, and who had written that, was not recorded"));
        assertTrue(graph.tree(back.events.get(2), true).get(1).contains("DEBUG of the category 'cause'"));
        assertEquals("└─ [call] not recorded, its level was off: ai DEBUG", graph.tree(back.events.get(3), true).get(1));
        assertEquals("└─ [call] e12: lost between ticks 5 and 9, when the disk was too slow", graph.tree(back.events.get(5), true).get(1));
        assertTrue(Json.write(graph.json(back.events.get(3), true)).contains("its level was off"));
    }
}
