package blackbox.cli;

import blackbox.core.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** For tests: what is in chests, furnaces and signs at a tick, against what testkit has asked from the game itself. */
final class Inside {
    private Inside() {
    }

    /** Words that the recording hides on purpose, as the mod does it. */
    private static String hidden(String value) {
        return value.startsWith("\"") && Privacy.hidesShown(value.substring(1, value.length() - 1)) != null ? "\"hidden\"" : value;
    }

    /** Null when there is no such list in the folder. */
    static Boolean same(Recording r, Path as, Page page) throws Exception {
        if (!Files.isDirectory(as)) return null;
        List<Path> files;
        try (var all = Files.list(as)) {
            files = all.filter(p -> p.toString().endsWith(".inside")).sorted().toList();
        }
        int compared = 0, wrong = 0, rows = 0, unknown = 0;
        Map<String, Integer> types = new TreeMap<>();
        for (Path file : files) {
            long tick = Long.parseLong(file.getFileName().toString().replaceAll("\\D", ""));
            if (tick < r.firstTick() || tick > r.lastTick()) continue;
            compared++;
            WorldLog.At at = r.world.at(tick);
            Set<String> there = new HashSet<>();
            for (BlockContent c : at.contents()) there.add(c.x + "," + c.y + "," + c.z);
            for (String line : Files.readAllLines(file)) { // x,y,z type holds then name=value of what the game would save
                String[] parts = line.split("\t", -1);
                int[] p = Arrays.stream(parts[0].split(",")).mapToInt(Integer::parseInt).toArray();
                BlockContent c = at.content(p[0], p[1], p[2]);
                there.remove(parts[0]);
                if (c == null && (at.block(p[0], p[1], p[2]) == null || r.chunks.stream().anyMatch(k -> k.x == p[0] >> 4 && k.z == p[2] >> 4 && k.what.equals("new") && k.tick > tick - 5 && k.tick <= tick))) {
                    unknown++; // too far away to be followed, or that has just begun
                    continue;
                }
                rows++;
                types.merge(parts[1], 1, Integer::sum);
                String problem = c == null ? "is not in the recording" : !c.type.equals(parts[1]) ? "is " + c.type : !c.holds.equals(parts[2]) ? "holds " + c.holds : null;
                for (int i = 3; i < parts.length && problem == null; i++) {
                    int eq = parts[i].indexOf('=');
                    String name = parts[i].substring(0, eq), value = hidden(parts[i].substring(eq + 1));
                    if ((" " + c.clocks + " ").matches(".* " + java.util.regex.Pattern.quote(name + "=" + value) + "([+-]\\d+)? .*")) continue;
                    if (c.nbt.contains("{" + name + ":" + value) || c.nbt.contains("," + name + ":" + value)) continue;
                    problem = "has " + c.nbt + " " + c.clocks;
                }
                if (problem != null && wrong++ < 6) page.row(("t=" + tick + " " + line.replace('\t', ' ') + ": the recorded one " + problem).replaceAll("(?<=.{200}).{20,}(?=.{200})", "..."));
            }
            for (String left : there) if (wrong++ < 6) page.row("t=" + tick + " " + left + " is recorded and not there");
        }
        if (compared == 0) return null;
        page.row((wrong == 0 ? "the same" : "NOT the same: " + wrong) + " inside blocks, " + rows + " at " + compared + " ticks, " + types + (unknown == 0 ? "" : ", not followed " + unknown));
        return wrong == 0;
    }
}
