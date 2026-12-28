package blackbox.cli;

import static org.junit.jupiter.api.Assertions.*;

import blackbox.core.*;
import java.nio.file.*;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DiffTest extends Asking {
    private int made;

    /** A run of thirty ticks in which the player falls; the scenario begins at tick 5 + late. */
    private Path run(String scenario, int late, Script more) throws Exception {
        return run(scenario, late, 30, more);
    }

    private Path run(String scenario, int late, int ticks, Script more) throws Exception {
        Path home = dir;
        dir = Files.createDirectories(home.resolve("run" + ++made));
        try {
            Path m = moment(ticks + late, (r, p, t) -> {
                int at = t - late;
                if (at == 5) {
                    r.event(new Event(Level.INFO, "system", "scenario", "scenario").with("name", scenario).with("seed", 1).with("print", 7).with("inStep", true));
                    r.event(new Event(Level.INFO, "system", "step", "scenario").with("what", "place 0 9 0").with("at", 5));
                }
                p.y = 100 - at * 0.1;
                p.vy = -0.1;
                more.tick(r, p, at);
            });
            Path whole = home.resolve("r" + made + ".bbx");
            ask("export", m, "--to", whole);
            return whole;
        } finally {
            dir = home;
        }
    }

    private static final Script NOTHING = (r, p, t) -> { };

    @Test
    void theSameThoughOneBeganLater() throws Exception {
        String said = ask("diff", run("fall", 0, NOTHING), run("fall", 3, NOTHING));
        assertTrue(said.contains("THE SAME, bit by bit"), said);
        assertTrue(said.contains("ticks 5..30"), said);
    }

    @Test
    void theSmallestDifferenceHasItsTickAndField() throws Exception {
        String said = ask("diff", run("fall", 0, NOTHING), run("fall", 2, (r, p, t) -> {
            if (t >= 12) p.vy = Math.nextUp(p.vy);
        }));
        assertTrue(said.contains("FIRST DIFFERENCE at tick 12 of the scenario (r1 t=12, r2 t=14)"), said);
        assertTrue(said.contains("player.vy: r1 -0.1, r2 -0.09999999999999999"), said);
        assertTrue(said.contains("19 times"), said);
    }

    @Test
    void damageThatOnlyOneHas() throws Exception {
        String said = ask("diff", run("fall", 0, NOTHING), run("fall", 0, (r, p, t) -> {
            if (t == 20) r.event(new Event(Level.INFO, "damage", "hit", "player#5").with("cause", "fall").with("by", "none").with("dealt", 3));
        }));
        assertTrue(said.contains("FIRST DIFFERENCE at tick 20"), said);
        assertTrue(said.contains("damage.hit: r1 nothing, r2 player cause=fall by=none dealt=3"), said);
    }

    private static Script against(String boxes, String by, double x) {
        return (r, p, t) -> {
            if (t == 12) {
                r.event(new Event(Level.INFO, "move", "boxes", "player#0").with("count", 2).with("boxes", "stone@(1,99,0) " + boxes));
                r.event(new Event(Level.INFO, "move", "step", "player#0").with("by", by));
            }
            if (t >= 12) p.x = x;
        };
    }

    @Test
    void whatStoodInTheWayOnEachSide() throws Exception {
        String said = ask("diff", run("fall", 0, against("fence@(2,100,0)[0,0,0..1,1.5000,1]", "y:stone@(1,99,0) x:fence@(2,100,0)", 1)),
                run("fall", 0, against("fence@(2,100,0)[0.3750,0,0.3750..0.6250,1.5000,0.6250]", "y:stone@(1,99,0)", 1.2)));
        assertTrue(said.contains("the player was stopped in r1 by y:stone@(1,99,0) x:fence@(2,100,0)\n"), said);
        assertTrue(said.contains("the player was stopped in r2 by y:stone@(1,99,0)\n"), said);
        assertTrue(said.contains("boxes around him only in r1: fence@(2,100,0)[0,0,0..1,1.5000,1]\n"), said);
    }

    @Test
    void whatOneGameDoesNotRepeatIsNotADifference() throws Exception {
        Script turns = (r, p, t) -> p.yaw = t > 10 ? made : 0;
        Path a = run("fall", 0, turns), a2 = run("fall", 0, turns), b = run("fall", 0, turns);
        String said = ask("diff", a + "+" + a2, b + "+" + b);
        assertTrue(said.contains("THE SAME, bit by bit"), said);
        assertTrue(said.contains("so it says nothing about the two:\n  t=11 player.yaw"), said);
    }

    /** A stone section at the player, with one block of another kind at (1,97,2) if told. */
    private static Script land(String other) {
        return (r, p, t) -> {
            if (t != 8) return;
            r.worldBegins(0, 1L);
            ChunkCopy c = r.copy();
            c.begin(0, 0, ChunkCopy.Why.NEW);
            long[] ids = new long[64];
            if (other != null) ids[(1 << 8 | 2 << 4 | 1) >> 6] |= 1L << ((1 << 8 | 2 << 4 | 1) & 63);
            c.section(6, other == null ? 0 : 1, other == null ? new long[0] : ids, new byte[2048]);
            c.state(r.state("minecraft:stone 1"));
            if (other != null) c.state(r.state(other));
            r.chunk(c);
        };
    }

    @Test
    void landThatIsOtherWhenBothFirstKnowIt() throws Exception {
        String said = ask("diff", run("fall", 0, land(null)), run("fall", 0, land("minecraft:gold_block 41")));
        assertTrue(said.contains("chunk/0,0.land: r1 stone at (1,97,2), r2 gold_block at (1,97,2)"), said);
        assertFalse(said.contains("THE SAME, bit by bit"), said);
        said = ask("diff", run("fall", 0, land(null)), run("fall", 0, land("minecraft:flowing_lava 10")));
        assertTrue(said.contains("THE SAME, bit by bit"), said);
    }

    @Test
    void whatTheDiskLostIsNotADifference() throws Exception {
        Script gap = (r, p, t) -> {
            if (t >= 12 && t <= 14) p.vy = -0.2;
            if (t == 15) r.event(new Event(Level.WARN, "system", "gap", "recorder").with("from", 12).with("to", 14).with("ticks", 3).with("detail", 7));
        };
        String said = ask("diff", run("fall", 0, NOTHING), run("fall", 0, gap));
        assertTrue(said.contains("THE SAME, bit by bit"), said);
        assertTrue(said.contains("NOTE: r2: the disk was too slow at ticks 12..14"), said);
    }

    @Test
    void refusedDamageIsComparedWhereBothSurelyHaveIt() throws Exception {
        Script refused = (r, p, t) -> {
            if (t == 20 || t == 1290) r.event(new Event(Level.INFO, "damage", "rejected", "player#5").with("cause", "suffocation").with("dealt", 0));
        };
        String said = ask("diff", run("fall", 0, 1300, NOTHING), run("fall", 0, 1300, refused));
        assertTrue(said.contains("FIRST DIFFERENCE at tick 1290") && !said.contains("t=20 damage.rejected"), said);
    }

    @Test
    void otherScenariosAreNotCompared() throws Exception {
        assertTrue(refused("diff", run("fall", 0, NOTHING), run("walk", 0, NOTHING)).contains("not comparable: scenario fall in r1, walk in r2"));
        Path plain = moment(5, (r, p, t) -> { });
        assertTrue(refused("diff", plain, plain).contains("is not a run of a scenario"));
    }

    /** A recording that says which mods it ran with. */
    private Path modded(Script more) throws Exception {
        mods = Map.of("halite", "1.0", "unitweaks", "0.31");
        try {
            return run("fall", 0, more);
        } finally {
            mods = Map.of("halite", "1.0");
        }
    }

    private Path expected(String... rows) throws Exception {
        return Files.writeString(dir.resolve("expected.tsv"), "# scenario, who.field, ticks, mod, why\n" + String.join("\n", rows) + "\n");
    }

    @Test
    void whatIsIntendedHasItsOwnPlace() throws Exception {
        Path a = run("fall", 0, NOTHING), b = modded((r, p, t) -> {
            if (t >= 12) p.yaw = 90;
        });
        Path file = expected("fall\tplayer.yaw\t12\tunitweaks\tthe camera is mended", "fall\tplayer.pitch\t12\tunitweaks\tnever so", "walk\tplayer.x\t12\tunitweaks\telsewhere");
        String said = ask("diff", a, b, "--expected", file);
        assertTrue(said.contains("NOTHING BUT WHAT IS INTENDED"), said);
        assertTrue(said.contains("t=12 player.yaw: r1 0.0, r2 90.0, difference 90. unitweaks: the camera is mended"), said);
        assertTrue(said.contains("did not happen; either the mod has changed or the row is wrong:\n  t=12 player.pitch, unitweaks: never so"), said);
        assertFalse(said.contains("elsewhere"), said);
        assertTrue(ask("diff", a, b, "--expected", "none").contains("FIRST DIFFERENCE at tick 12"));
        assertTrue(ask("diff", a, run("fall", 0, (r, p, t) -> p.yaw = t >= 12 ? 90 : 0), "--expected", file).contains("FIRST DIFFERENCE at tick 12"), "the mod is not there, so it did not do it");
    }

    @Test
    void anIntendedDifferenceDoesNotHideOthers() throws Exception {
        Path a = run("fall", 0, NOTHING), b = modded((r, p, t) -> {
            if (t >= 12) p.yaw = 90;
            if (t >= 10) p.air = 7;
            if (t >= 15) p.fire = 3;
        });
        String said = ask("diff", a, b, "--expected", expected("fall\tplayer.yaw\t10..14\tunitweaks\tthe camera is mended"));
        assertTrue(said.contains("FIRST DIFFERENCE at tick 10") && said.contains("player.air"), said);
        assertTrue(said.contains("cannot be judged; to know, divide the scenario:\n  t=15 player.fire"), said);
        said = ask("diff", a, b, "--expected", expected("fall\tplayer.yaw\t13\tunitweaks\tat another tick"));
        assertTrue(said.contains("t=12 player.yaw (player)") && said.contains("t=13 player.yaw, unitweaks: at another tick"), said);
        assertTrue(refused("diff", a, b, "--expected", expected("fall player.yaw")).contains("line 2"));
    }
}
