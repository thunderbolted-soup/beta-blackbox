package blackbox.cli;

import static org.junit.jupiter.api.Assertions.*;

import blackbox.core.*;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class PlaceTest extends Asking {
    /** All stone up to 16, the chunk (0,-1) known from tick 3; one block of it goes at 5 because of a click, and at 8 dirt comes by itself. */
    Path recorded() throws Exception {
        return moment(12, (r, p, t) -> {
            if (t == 1) r.worldBegins(0, 12345L);
            if (t == 3) {
                ChunkCopy c = r.copy();
                c.begin(0, -1, ChunkCopy.Why.NEW);
                c.section(0, 0, new long[0], new byte[2048]);
                c.state(r.state("minecraft:stone 1"));
                r.chunk(c);
            }
            if (t == 5) {
                long click = r.event(new Event(Level.INFO, "interact", "break_done", "player#0"));
                assertTrue(r.block(4, 7, -3, 0, 0, r.name("player"), click));
            }
            if (t == 8) assertTrue(r.block(4, 7, -3, r.state("minecraft:wool 35"), 14, r.name("random_tick"), 0));
        });
    }

    @Test
    void placeIsToldWithItsHistory() throws Exception {
        Path f = recorded();
        String now = ask("block", f, "--at", "4,7,-3", "--tick", "6");
        assertTrue(now.startsWith("(4,7,-3) at the end of tick 6: air\n"), now);
        assertTrue(now.contains("t=5 stone -> air  player  <- e1 "), now);
        assertTrue(now.contains("t=8 air -> wool:14  random_tick   (later)"), now);
        assertTrue(ask("block", f, "--at", "4,7,-3", "--tick", "4").startsWith("(4,7,-3) at the end of tick 4: stone\n"));
        assertTrue(ask("block", f, "--at", "4,7,-3").contains("at the end of tick 12: wool:14"));
        assertTrue(ask("block", f, "--at", "4,7,-3", "--tick", "2").contains("tick 2: not known"));
        assertTrue(ask("block", f, "--at", "40,7,-3").contains("never followed"));
        assertTrue(ask("block", f, "--at", "5,7,-3").contains("it never changed"));
        assertTrue(ask("block", f, "--at", "4,7,-3", "--json").contains("\"block\":\"wool:14\""));
        assertTrue(refused("block", f).contains("--at"));
        assertTrue(refused("block", f, "--at", "1,2").contains("--at"));
        assertTrue(refused("block", f, "--at", "1,2,3", "--tick", "99").contains("covers 1..12"));
    }

    @Test
    void changesCanBeAskedInSql() throws Exception {
        String rows = ask("sql", recorded(), "SELECT b.tick, was, now, how, e.name FROM block_changes b LEFT JOIN events e ON e.id = b.event ORDER BY 1");
        assertTrue(rows.contains("break_done") && rows.contains("wool:14"), rows);
    }

    @Test
    void recordingWithoutTheWorldSaysSo() throws Exception {
        Path f = moment(3, (r, p, t) -> {});
        assertTrue(refused("block", f, "--at", "1,2,3").contains("no blocks in it"));
    }

    @Test
    void exportedMomentNeedsNothingBesideIt() throws Exception {
        Path f = recorded(), whole = dir.resolve("whole.bbx"), alone = dir.resolve("alone").resolve("a.bbx");
        assertTrue(ask("export", f, "--to", whole).startsWith(whole.toString()));
        assertTrue(refused("export", f, "--to", whole).contains("is there already"));
        Files.createDirectories(alone.getParent());
        Files.copy(f, alone);
        assertTrue(ask("block", whole, "--at", "4,7,-3").contains("at the end of tick 12: wool:14"));
        assertTrue(ask("check", whole).startsWith("ok"));
        String said = ask("check", alone);
        assertTrue(said.contains(".chunks is not beside this file"), said);
        assertTrue(ask("export", alone, "--to", dir.resolve("half.bbx")).contains("not whole: "));
        String listed = ask("list", dir);
        assertTrue(listed.contains("sharedKilobytes="), listed);
    }
}
