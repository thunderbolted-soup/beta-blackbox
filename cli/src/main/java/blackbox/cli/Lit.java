package blackbox.cli;

import blackbox.core.*;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** For tests: light, hour and weather against what testkit has asked from the game. */
final class Lit {
    private Lit() {
    }

    private static List<Path> files(Path as, String end) throws Exception {
        try (var all = Files.list(as)) {
            return all.filter(p -> p.toString().endsWith(end)).sorted().toList();
        }
    }

    private static long tick(Path file) {
        return Long.parseLong(file.getFileName().toString().replaceAll("\\D", ""));
    }

    /** Null when there is nothing of the kind in the folder. */
    static Boolean same(Recording r, Path as, Page page) throws Exception {
        if (!Files.isDirectory(as)) return null;
        Boolean light = light(r, as, page), sky = sky(r, as, page);
        return light == null ? sky : sky == null ? light : (Boolean) (light && sky);
    }

    /** Where it has changed in the last second the recording may be behind; anywhere else it must be the same. */
    private static Boolean light(Recording r, Path as, Page page) throws Exception {
        int ticks = 0;
        long wrong = 0, places = 0, behind = 0, unknown = 0, late = 0, back = 0;
        for (Path file : files(as, ".light")) {
            long tick = tick(file);
            if (tick < r.firstTick() || tick > r.lastTick()) continue;
            ticks++;
            long wrongHere = 0;
            WorldLog.At at = r.world.at(tick);
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file)), 1 << 16))) {
                byte[] cells = new byte[4096];
                for (int n = in.readInt(); n > 0; n--) {
                    int x = in.readInt(), z = in.readInt(), y = in.readInt();
                    boolean sky = in.readInt() == 1;
                    in.readFully(cells);
                    byte[] half = at.lightOf(x, z, y, sky);
                    if (half == null) {
                        unknown++;
                        continue;
                    }
                    for (int i = 0; i < 4096; i++) {
                        int recorded = half[i >> 1] >> (i & 1) * 4 & 15, real = cells[i] & 15;
                        places++;
                        if ((cells[i] & 16) != 0) late++;
                        if (recorded == real) continue;
                        if ((cells[i] & 16) != 0) behind++;
                        else if ((cells[i] & 32) != 0) back++;
                        else if (wrongHere++ < 1) page.row("t=" + tick + " (" + (x << 4 | i >> 8) + "," + (y << 4 | i >> 4 & 15) + "," + (z << 4 | i & 15) + ") light of " + (sky ? "the sky " : "blocks ") + real + ", recorded " + recorded);
                    }
                }
            }
            wrong += wrongHere;
            if (wrongHere > 1) page.row("  and " + (wrongHere - 1) + " more places at this tick");
        }
        if (ticks == 0) return null;
        page.row((wrong == 0 ? "the same" : "NOT the same: " + wrong + " places of") + " light, " + places + " places at " + ticks + " ticks; changed in the last second " + late + ", of them the recording is behind in " + behind + ", and in " + back + " that changed and changed back within a tick"
                + (unknown == 0 ? "" : "; not followed " + unknown + " halves of sections"));
        return wrong == 0;
    }

    private static Boolean sky(Recording r, Path as, Page page) throws Exception {
        int ticks = 0, wrong = 0, unknown = 0;
        for (Path file : files(as, ".sky")) {
            long tick = tick(file);
            if (tick < r.firstTick() || tick > r.lastTick()) continue;
            ticks++;
            SkyTick s = r.skyAt(tick);
            WorldLog.At at = r.world.at(tick);
            String real = Files.readString(file), recorded = s == null ? "nothing" : "time=" + s.time + " rain=" + s.rain + " storm=" + s.thunder * s.rain + " darkness=" + s.darkness + " flash=" + s.flash + " difficulty=" + s.difficulty
                    + " seed=" + at.seed() + " dimension=" + at.dimension();
            if (s == null) unknown++; // another world has just begun, or nobody wanted it
            else if (!real.equals(recorded) && wrong++ < 5) page.row("t=" + tick + " " + real + ", recorded " + recorded);
        }
        if (ticks == 0) return null;
        page.row((wrong == 0 ? "the same" : "NOT the same: " + wrong + " ticks of") + " hour and weather at " + ticks + " ticks" + (unknown == 0 ? "" : ", not known at " + unknown));
        return wrong == 0;
    }
}
