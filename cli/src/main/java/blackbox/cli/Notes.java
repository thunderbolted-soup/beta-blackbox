package blackbox.cli;

import blackbox.core.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Observations worth saying in words. Facts from the rows only, no guesses about the cause. */
final class Notes {
    private static final int THREAD_TICKS = 200; // repeats are told this often

    private Notes() {
    }

    static String state(PlayerTick p) {
        List<String> s = new ArrayList<>();
        s.add(p.ground ? "ground" : "air");
        if (p.wet) s.add("wet");
        if (p.ladder) s.add("ladder");
        if (p.jump) s.add("jump");
        if (p.sneak) s.add("sneak");
        if (p.hitWall) s.add("wall");
        if (p.riding) s.add("riding");
        if (p.fire > 0) s.add("burning");
        return String.join(",", s);
    }

    static List<String> around(Recording r, Event e, int at) {
        List<String> notes = new ArrayList<>();
        if (r.players.isEmpty() || at == 0) {
            notes.add("no player rows before this event: it is at the very start of the recording");
            return notes;
        }
        int last = Math.min(at, r.players.size() - 1);
        int start = last - 1;
        while (start > 0 && r.players.get(start).fall > 0) start--;
        PlayerTick from = r.players.get(start), hit = r.players.get(last), before = r.players.get(last - 1);
        if (before.fall > 0) {
            String open = start == 0 && from.fall > 0 ? " (or earlier, the recording starts there)" : "";
            notes.add(String.format(Locale.ROOT, "fall distance grew from tick %d%s to %d and reached %.2f; the feet went from y=%.3f to y=%.3f",
                    from.tick, open, before.tick, before.fall, from.feetY, hit.feetY));
            double top = from.feetY;
            for (int i = start; i <= last; i++) top = Math.max(top, r.players.get(i).feetY);
            double dropped = top - hit.feetY;
            if (before.fall > dropped + 1.5) {
                notes.add(String.format(Locale.ROOT, "ODD: fall distance %.2f is more than the %.2f blocks really dropped since then", before.fall, dropped));
            }
        }
        for (int i = Math.max(1, last - 40); i <= last; i++) {
            PlayerTick a = r.players.get(i - 1), b = r.players.get(i);
            if (b.ground && b.fall > 0) notes.add("ODD: tick " + b.tick + " is on the ground with fall distance " + b.fall);
            double moved = Math.sqrt(sq(b.x - a.x) + sq(b.z - a.z)), asked = Math.sqrt(sq(b.askX) + sq(b.askZ));
            if (!b.riding && moved > asked + 0.1) {
                notes.add(String.format(Locale.ROOT, "ODD: tick %d moved %.3f blocks sideways, but only %.3f was asked for", b.tick, moved, asked));
            }
        }
        for (Event other : r.events) {
            if (other.name.equals("thread_violation") && other.tick <= e.tick && other.tick > e.tick - THREAD_TICKS) {
                notes.add("ODD: " + other.who + " touched " + other.fields.get("what") + " of the game at tick " + other.tick + ", see e" + other.id);
            } else if (other.name.equals("thread_repeat") && other.tick >= e.tick && other.tick < e.tick + THREAD_TICKS) {
                notes.add("ODD: " + other.who + " went on touching " + other.fields.get("what") + " of the game around then, see " + other.fields.get("first"));
            }
        }
        for (FrameTick f : r.frames) {
            if (f.ticks > 1 && f.frame <= hit.frame && f.frame > r.players.get(Math.max(0, last - 40)).frame) notes.add("frame " + f.frame + " ran " + f.ticks + " ticks at once");
        }
        return notes;
    }

    private static double sq(double d) {
        return d * d;
    }
}
