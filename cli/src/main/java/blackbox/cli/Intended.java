package blackbox.cli;

import java.nio.file.*;
import java.util.*;

/**
 * Differences that are meant to be, docs/expected.tsv: scenario, who.field, ticks, mod, why. A row speaks for the tick in
 * which the field first differs and for nothing else, so it cannot hide another fault in the same field of another place.
 */
final class Intended {
    static final class Row {
        final String scenario, what, mod, why;
        final long from, to;

        Row(String[] w) {
            scenario = w[0];
            what = w[1];
            String[] ticks = w[2].split("\\.\\.");
            from = Long.parseLong(ticks[0]);
            to = Long.parseLong(ticks[ticks.length - 1]);
            mod = w[3];
            why = w[4];
        }

        @Override
        public String toString() {
            return "t=" + from + (to == from ? "" : ".." + to) + " " + what + ", " + mod + ": " + why;
        }
    }

    private final List<Row> rows = new ArrayList<>();

    private Intended() {
    }

    /** The file of the project, or another one; "none" is an empty one. */
    static Intended read(String told) throws Exception {
        Intended all = new Intended();
        String root = System.getenv("BBX_ROOT");
        if (told == null && root == null || "none".equals(told)) return all;
        Path file = told == null ? Path.of(root, "docs", "expected.tsv") : Path.of(told);
        if (told == null && !Files.exists(file)) return all;
        if (!Files.exists(file)) throw new Main.Usage("no file " + told + "; --expected none compares without one");
        int n = 0;
        for (String line : Files.readAllLines(file)) {
            n++;
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] w = line.split("\t");
            if (w.length != 5 || !w[1].matches("[^.]+\\.[^.]+") || !w[2].matches("\\d+(\\.\\.\\d+)?")) {
                throw new Main.Usage(file + ", line " + n + ": it has to be scenario, who.field, tick or FROM..TO, mod, why, with tabs between");
            }
            all.rows.add(new Row(w));
        }
        return all;
    }

    /** Only the mods that the second game has and the first has not can be meant. */
    List<Row> of(Diff.Side a, Diff.Side b) {
        Set<String> more = new HashSet<>(mods(b));
        more.removeAll(mods(a));
        return rows.stream().filter(r -> r.scenario.equals(a.scenario.get("name")) && more.contains(r.mod)).toList();
    }

    private static Set<String> mods(Diff.Side s) {
        return s.r.passport != null && s.r.passport.get("mods") instanceof Map<?, ?> m ? new HashSet<>(m.keySet().stream().map(Object::toString).toList()) : Set.of();
    }

    static Row match(List<Row> rows, Diff.Found f) {
        for (Row r : rows) if (r.what.equals(f.kind()) && r.from <= f.at && f.at <= r.to) return r;
        return null;
    }
}
