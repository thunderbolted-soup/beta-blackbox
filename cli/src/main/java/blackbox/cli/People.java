package blackbox.cli;

import blackbox.core.*;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** For tests: who is in the recording at a tick, against the list that testkit has asked from the game itself. */
final class People {
    private static final Set<String> KINDS = new TreeSet<>();
    private static int compared, wrong, rows;

    private People() {
    }

    /** Null when there is no such list in the folder. */
    static Boolean same(Recording r, Path as, Page page) throws Exception {
        List<Path> files = new ArrayList<>(List.of(as));
        if (Files.isDirectory(as)) try (var all = Files.list(as)) {
            files = all.filter(p -> p.toString().endsWith(".entities")).sorted().toList();
        }
        KINDS.clear();
        compared = wrong = rows = 0;
        for (Path file : files) {
            if (!file.toString().endsWith(".entities")) continue;
            long tick = Long.parseLong(file.getFileName().toString().replaceAll("\\D", ""));
            if (tick >= r.firstTick() && tick <= r.lastTick()) one(r, file, tick, page);
        }
        if (compared == 0) return null;
        page.row((wrong == 0 ? "the same" : "NOT the same: " + wrong + " entities") + ", " + rows + " entities at " + compared + " ticks, kinds " + KINDS.size() + ": " + String.join(" ", KINDS));
        return wrong == 0;
    }

    private static void one(Recording r, Path file, long tick, Page page) throws Exception {
        Map<Integer, EntityTick> there = r.entitiesAt(tick);
        PlayerLook me = r.lookAt(tick);
        compared++;
        for (String line : Files.readAllLines(file)) {
            String[] parts = line.split("\t");
            int id = Integer.parseInt(parts[0]);
            Object row = parts[1].equals("player") ? me : there.remove(id);
            rows++;
            String who = row == null ? parts[1] + "#" + id : row instanceof EntityTick e ? e.who : me.who, problem = row == null ? "is not in the recording" : null;
            if (row != null) {
                KINDS.add(who.substring(0, who.indexOf('#')));
                if (!who.endsWith("#" + id) || !parts[1].isEmpty() && !who.startsWith(parts[1] + "#")) problem = "is a " + parts[1];
                String look = row instanceof EntityTick e ? e.look : me.look;
                List<String> looks = look == null ? new ArrayList<>() : new ArrayList<>(List.of(look.split(" ")));
                looks.removeIf(l -> l.startsWith("by=") || l.equals("stuck") || l.startsWith("owner=") || l.equals("charging") || l.startsWith("data")); // the game does not tell these
                for (int i = 2; i < parts.length && problem == null; i++) {
                    if (parts[i].startsWith("look:")) {
                        if (!looks.remove(parts[i].substring(5))) problem = "looks like " + parts[i].substring(5) + ", recorded " + look;
                        continue;
                    }
                    int eq = parts[i].indexOf('=');
                    Field f = row.getClass().getField(parts[i].substring(0, eq));
                    if (!String.valueOf(f.get(row)).equals(parts[i].substring(eq + 1))) problem = parts[i] + ", recorded " + f.get(row);
                }
                if (problem == null && !looks.isEmpty()) problem = "does not look like " + looks;
            }
            if (problem != null) tell(page, tick, who, problem);
        }
        for (EntityTick left : there.values()) tell(page, tick, left.who, "is recorded and not there");
    }

    private static void tell(Page page, long tick, String who, String problem) {
        if (wrong++ < 20) page.row("t=" + tick + " " + who + " " + problem);
    }
}
