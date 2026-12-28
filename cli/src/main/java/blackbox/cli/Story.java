package blackbox.cli;

import blackbox.core.*;

import java.util.*;
import java.util.regex.Pattern;

/** bbx story: the life of one entity in sentences, from its own events and those of others that name it. */
final class Story {
    private Story() {
    }

    static int show(Recording r, Map<String, String> opt, Page page, boolean json) {
        String who = opt.get("who");
        if (who == null) throw new Main.Usage("story needs --who. Busiest here: " + busiest(r, ""));
        Level max = Main.level(opt);
        long from = Main.number(opt, "from", Long.MIN_VALUE), to = Main.number(opt, "to", Long.MAX_VALUE);
        Pattern name = Pattern.compile("(?<![\\w#])" + Pattern.quote(who) + "(?![\\w#])");
        List<Event> all = r.events.stream().filter(e -> concerns(e, who, name)).toList();
        if (all.isEmpty()) {
            String near = busiest(r, who);
            throw new Main.Usage("no event names '" + who + "'. " + (near.isEmpty() ? "Busiest here: " + busiest(r, "") : "Did you mean: " + near));
        }
        List<Event> found = all.stream().filter(e -> e.level.ordinal() <= max.ordinal() && e.tick >= from && e.tick <= to).toList();
        if (found.isEmpty()) return Main.nothing(r, opt, json, who + " has " + all.size() + " events, but none there");
        if (!json) {
            long own = found.stream().filter(e -> e.who.equals(who)).count();
            Main.out.println(who + ": " + found.size() + " events, ticks " + found.get(0).tick + ".." + found.get(found.size() - 1).tick
                    + "; " + own + " its own, " + (found.size() - own) + " of others that name it. Seconds count from tick " + r.firstTick()
                    + ". More about a line: bbx why FILE --event ID; all fields: --json");
            tell(r, found, who, page);
            return 0;
        }
        for (Event e : found) {
            page.row(() -> {
                Map<String, Object> m = Main.map(e);
                m.put("own", e.who.equals(who));
                return Mappings.readable(Json.write(m));
            });
        }
        return 0;
    }

    private static void tell(Recording r, List<Event> found, String who, Page page) {
        for (int i = 0; i < found.size(); i++) {
            Event e = found.get(i);
            String same = Telling.sameAs(e, who);
            int last = i;
            while (same != null && last + 1 < found.size() && same.equals(Telling.sameAs(found.get(last + 1), who))) last++;
            Event end = found.get(last);
            int more = last - i;
            i = last;
            page.row(() -> {
                String words = Telling.tell(end, who);
                String when = String.format(Locale.ROOT, "%8.2f s  ", (e.tick - r.firstTick()) / 20.0);
                if (words == null) return when + Mappings.readable(end.text());
                return when + Mappings.readable(words) + (more == 0 ? "" : String.format(Locale.ROOT, ", %d in all until %.2f s", more + 1, (end.tick - r.firstTick()) / 20.0))
                        + "  [e" + e.id + (more == 0 ? "" : "..e" + end.id) + "]";
            });
        }
    }

    private static boolean concerns(Event e, String who, Pattern name) {
        if (e.who.equals(who)) return true;
        for (Map.Entry<String, Object> f : e.fields.entrySet()) {
            if (f.getValue() instanceof String s && !f.getKey().equals("stack") && s.contains(who) && name.matcher(s).find()) return true;
        }
        return false;
    }

    private static String busiest(Recording r, String containing) {
        Map<String, Integer> count = new TreeMap<>();
        for (Event e : r.events) if (e.who.contains(containing)) count.merge(e.who, 1, Integer::sum);
        return String.join(", ", count.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(10)
                .map(e -> e.getKey() + " (" + e.getValue() + ")").toList());
    }
}
