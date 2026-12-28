package blackbox.cli;

import static org.junit.jupiter.api.Assertions.*;

import blackbox.core.*;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;

/** bbx state, bbx story and what the commands say when there is nothing to show. */
class AnswersTest extends Asking {
    Path fight() throws Exception {
        return moment(60, (r, p, t) -> {
            p.hp = t < 30 ? 20 : 16;
            if (t == 10) r.event(new Event(Level.INFO, "entity", "spawn", "zombie#81"));
            if (t == 11) r.event(new Event(Level.INFO, "entity", "spawn", "zombie#812"));
            if (t == 20) r.event(new Event(Level.DEBUG, "ai", "path.found", "zombie#812").with("target", "player#1"));
            if (t == 30) r.event(new Event(Level.INFO, "damage", "hit", "player#1").with("by", "zombie#812").with("hp", 16));
            if (t == 31) r.event(new Event(Level.INFO, "damage", "hit", "pig#5").with("all", "zombie#81,zombie#8120").with("stack", "zombie#812"));
        });
    }

    @Test
    void aStoryHasWhatOneDidAndWhatOthersSayOfIt() throws Exception {
        Path file = fight();
        String story = ask("story", file, "--who", "zombie#812");
        assertEquals(4, story.lines().count(), story);
        assertTrue(story.startsWith("zombie#812: 3 events, ticks 11..30; 2 its own, 1 of others that name it"), story);
        assertTrue(story.contains("    1.45 s  player#1 lost ? to it, 16 left  [e4]"), story);
        assertEquals(2, ask("story", file, "--who", "zombie#812", "--level", "info", "--json").lines().count());
        assertEquals(2, ask("story", file, "--who", "zombie#81", "--json").lines().count());
        assertTrue(ask("story", file, "--who", "zombie#812", "--from", 40).contains("has 3 events, but none there"));
        assertTrue(refused("story", file, "--who", "zombie").contains("Did you mean: zombie#812 (2), zombie#81 (1)"));
        assertTrue(refused("story", file).contains("--who"));
    }

    @Test
    void aStoryIsToldInSentencesAndLongWalksInOne() throws Exception {
        Path file = moment(40, (r, p, t) -> {
            if (t == 5) r.event(new Event(Level.INFO, "entity", "spawn", "zombie#8").with("at", "(1.000,64.000,2.000)").with("why", "natural").with("light", 3));
            if (t == 6) r.event(new Event(Level.INFO, "ai", "target.found", "zombie#8").with("target", "player#1").with("dist", 7.25).with("why", "saw"));
            if (t == 7) r.event(new Event(Level.DEBUG, "ai", "path.found", "zombie#8").with("target", "player#1").with("why", "chase").with("path", "path#3").with("len", 2)
                    .with("nodes", "(1,64,2)(1,64,3)"));
            if (t > 7 && t < 12) r.event(new Event(Level.DEBUG, "ai", "path.node", "zombie#8").with("path", "path#3").with("node", "(1,64," + t + ")").with("left", 12 - t));
            if (t == 20) r.event(new Event(Level.INFO, "ai", "attack", "zombie#8").with("target", "player#1").with("dist", 1.5).with("landed", true));
            if (t == 30) r.event(new Event(Level.INFO, "damage", "death", "zombie#8").with("cause", "player_attack").with("by", "player#1"));
            if (t == 31) r.event(new Event(Level.INFO, "entity", "dances", "zombie#8").with("how", "well"));
        });
        assertEquals("""
                    0.20 s  appeared at (1.000,64.000,2.000): the game spawned it (light 3)  [e1]
                    0.25 s  saw player#1 7.3 blocks away and went for it  [e2]
                    0.30 s  found a way to player#1: path#3, 2 nodes (1,64,2)(1,64,3)  [e3]
                    0.35 s  walked to (1,64,11) on path#3, 4 in all until 0.50 s  [e4..e7]
                    0.95 s  hit player#1 from 1.5 blocks  [e8]
                    1.45 s  died: player_attack (by player#1)  [e9]
                    1.50 s  e10 t=31 INFO  entity  dances       zombie#8  how=well
                """.replaceAll("(?m)^ +", "").strip(), ask("story", file, "--who", "zombie#8").lines().skip(1).map(String::strip).collect(java.util.stream.Collectors.joining("\n")));
    }

    @Test
    void stateShowsOneTick() throws Exception {
        Path file = fight();
        String state = ask("state", file, "--tick", 30);
        assertTrue(state.contains("tick 30, 1.45 s from the start"), state);
        assertTrue(state.contains("  hp         16   was 20"), state);
        assertTrue(state.contains("frames: 3\n"), state);
        assertTrue(state.contains("events: 1\n  e4 "), state);
        assertTrue(ask("state", file, "--tick", 29).contains("events: nothing happened on this tick"));
        Map<String, Object> json = Json.object(ask("state", file, "--tick", 30, "--json"));
        assertEquals(16L, ((Map<?, ?>) json.get("player")).get("hp"));
        assertEquals(1, ((List<?>) json.get("events")).size());
        assertTrue(refused("state", file, "--tick", 61).contains("outside the recording, which covers 1..60"));
        assertTrue(refused("state", file).contains("--tick"));
    }

    @Test
    void noDataIsNotTheSameAsNothingHappened() throws Exception {
        Path file = fight();
        assertTrue(ask("events", file, "--from", 40).startsWith("no such events; the recording covers ticks 1..60"));
        assertTrue(ask("events", file, "--from", 100, "--to", 200).startsWith("no data: ticks 100..200 are outside"));
        assertTrue(ask("events", file, "--category", "sound").startsWith("not one event has category 'sound'"));
        assertTrue(ask("track", file, "--from", 100).startsWith("no data"));
        assertEquals("", ask("events", file, "--from", 40, "--json"));
        assertTrue(errors.contains("no such events"), errors);
    }

    /** Whatever Recording learns to hold must reach SQL by itself, so the shape is found and not listed. */
    @Test
    void tablesAreFoundInTheRecording() {
        Map<String, String> found = new TreeMap<>();
        for (Tables t : Tables.of(null)) found.put(t.name(), t.ddl());
        assertEquals(Set.of("frames", "drawn_frames", "player_ticks", "entity_ticks", "player_looks", "block_contents", "block_changes", "chunk_rows", "light_rows", "sky_ticks"), found.keySet());
        for (String field : PlayerTick.FIELDS) assertTrue(found.get("player_ticks").contains("\"" + field + "\" "), field);
        assertEquals("CREATE TABLE frames (tick BIGINT, \"frame\" INTEGER, \"ticks\" INTEGER, \"nanos\" BIGINT, \"partial\" REAL, "
                + "\"active\" BOOLEAN, \"screen\" VARCHAR)", found.get("frames"));
    }

    @Test
    void explainNamesTheOtherHitsAndLeavesOutFarSpawns() throws Exception {
        Path file = moment(100, (r, p, t) -> {
            p.hp = 20;
            if (t == 20) r.event(new Event(Level.INFO, "damage", "hit", "player#1").with("cause", "cactus").with("by", "none").with("dealt", 1));
            if (t == 50) r.event(new Event(Level.INFO, "damage", "hit", "pig#5").with("cause", "fall"));
            if (t < 58 || t > 60) return;
            long far = r.event(new Event(Level.INFO, "entity", "spawn", "sand#" + t).with("at", "(100.500,64.000,0.500)"));
            r.event(new Event(Level.INFO, "entity", "spawn", "item#" + t).with("at", "(3.500,0.000,0.500)"));
            if (t == 60) r.event(new Event(Level.INFO, "damage", "hit", "player#1").with("cause", "arrow").because(Link.Kind.LATER, far));
        });
        String explain = ask("explain", file);
        assertTrue(explain.contains("this is the last hit on the player; 1 earlier, see each with --event:\n  e1 t=20 cause=cactus by=none dealt=1\n"), explain);
        String near = explain.substring(explain.indexOf("events within"));
        assertFalse(near.contains("sand#58") || near.contains("sand#59"), near);
        assertTrue(near.contains("sand#60") && near.contains("item#58"), near); // the linked one stays
        assertTrue(near.contains("left out: 2 spawns more than 16 blocks"), near);
        assertTrue(ask("why", file).contains("1 earlier"));
        assertFalse(ask("why", file, "--event", 1).contains("earlier"));
        assertEquals(List.of(1L), Json.object(ask("why", file, "--json")).get("otherHits"));
    }

    @Test
    void reasonsAreSaidInWords() {
        assertTrue(Main.means("jump+damage").endsWith("not the jump key; the player was hurt"));
        assertTrue(Main.means("later").contains("not known"));
    }
}
