package blackbox.cli;

import blackbox.core.*;

import java.util.*;

/** Walks the causal graph of a recording: back to the causes or forward to the consequences. */
final class Graph {
    private final Recording recording;
    private final Map<Long, Event> events = new HashMap<>();
    private final Map<Long, List<Link>> back = new HashMap<>(), forward = new HashMap<>();
    private final long first;
    private final List<long[]> gaps = new ArrayList<>(); // numbers lost to a slow disk: first, last, tick, tick

    Graph(Recording r) {
        recording = r;
        first = r.firstEvent();
        for (Event e : r.events) {
            if (e.name.equals("gap") && e.fields.get("first") instanceof String a && e.fields.get("last") instanceof String b) {
                gaps.add(new long[]{Long.parseLong(a.substring(1)), Long.parseLong(b.substring(1)), (Long) e.fields.get("from"), (Long) e.fields.get("to")});
            }
        }
        for (Event e : r.events) {
            events.put(e.id, e);
            back.put(e.id, e.links);
        }
        // the file only points back
        for (Event e : r.events) {
            for (Link l : e.links) if (l.event > 0) forward.computeIfAbsent(l.event, k -> new ArrayList<>()).add(new Link(l.kind, e.id, l.field));
        }
    }

    /** One line per event, children indented under their parent. An event met again is named but not opened twice. */
    List<String> tree(Event root, boolean causes) {
        List<String> lines = new ArrayList<>();
        lines.add(brief(root));
        branch(root, causes, "", lines, new HashSet<>(Set.of(root.id)));
        return lines;
    }

    private void branch(Event e, boolean causes, String indent, List<String> lines, Set<Long> met) {
        List<Link> next = (causes ? back : forward).getOrDefault(e.id, List.of());
        boolean more = causes && e.statesOff && !next.isEmpty(); // some causes are known, others were left out
        if (next.isEmpty()) {
            if (causes) lines.add(indent + "└─ " + end(e));
            else if (indent.isEmpty()) lines.add("└─ nothing recorded came of it");
            return;
        }
        for (int i = 0; i < next.size(); i++) {
            Link l = next.get(i);
            boolean last = i == next.size() - 1 && !more;
            if (l.event < 0) {
                lines.add(indent + (last ? "└─ " : "├─ ") + "[" + label(l) + "] " + missing(l.event));
                continue;
            }
            Event to = events.get(l.event);
            boolean again = !met.add(l.event);
            lines.add(indent + (last ? "└─ " : "├─ ") + "[" + label(l) + "] " + (to == null ? "e" + l.event + ": " + missing(l.event)
                    : again ? "e" + l.event + " " + to.category + "." + to.name + ", shown above" : brief(to)));
            if (to != null && !again) branch(to, causes, indent + (last ? "   " : "│  "), lines, met);
        }
        if (more) lines.add(indent + "└─ " + STATES_OFF);
    }

    /** The event, all that led to it and all that came of it. */
    Set<Long> linked(Event root) {
        Set<Long> all = new HashSet<>(Set.of(root.id));
        for (Map<Long, List<Link>> way : List.of(back, forward)) {
            Set<Long> met = new HashSet<>();
            Deque<Long> next = new ArrayDeque<>(List.of(root.id));
            while (!next.isEmpty()) {
                for (Link l : way.getOrDefault(next.pop(), List.of())) if (met.add(l.event)) next.push(l.event);
            }
            all.addAll(met);
        }
        return all;
    }

    /** The same tree for programs. */
    Map<String, Object> json(Event root, boolean causes) {
        return json(root, causes, new HashSet<>(Set.of(root.id)));
    }

    private Map<String, Object> json(Event e, boolean causes, Set<Long> met) {
        Map<String, Object> m = Main.map(e);
        List<Link> next = (causes ? back : forward).getOrDefault(e.id, List.of());
        if (causes && (next.isEmpty() || e.statesOff)) m.put("end", end(e));
        List<Object> children = new ArrayList<>();
        for (Link l : next) {
            Map<String, Object> child = new LinkedHashMap<>();
            child.put("link", label(l));
            Event to = events.get(l.event);
            if (to == null) {
                if (l.event > 0) child.put("id", l.event);
                child.put("missing", missing(l.event));
            } else if (!met.add(l.event)) {
                child.put("id", l.event);
                child.put("again", true);
            } else child.putAll(json(to, causes, met));
            children.add(child);
        }
        m.put(causes ? "causes" : "effects", children);
        return m;
    }

    private static String label(Link l) {
        return l.kind.name().toLowerCase(Locale.ROOT) + (l.field == null ? "" : ": " + l.field);
    }

    private static final String STATES_OFF = "what it read, and who had written that, was not recorded: links of kind state are DEBUG of the category 'cause'";

    private static final Set<String> PRESSES = Set.of("key", "mouse", "wheel", "click");

    private static String end(Event e) {
        if (e.statesOff) return STATES_OFF;
        if ("code".equals(e.fields.get("how"))) return "done by code, nobody pressed it";
        return e.category.equals("input") && PRESSES.contains(e.name) ? "the player pressed it" : "nothing recorded led here";
    }

    private String missing(long id) {
        if (id < 0) return "not recorded, its level was off: " + new Link(Link.Kind.CALL, id, null).off();
        for (long[] g : gaps) {
            if (id >= g[0] && id <= g[1]) return "lost between ticks " + g[2] + " and " + g[3] + ", when the disk was too slow";
        }
        if (id < first) return "older than this recording, which starts at tick " + recording.firstTick();
        if (recording.levels == null) return "not in this recording, it was lost";
        return "left out by its level: the disk took " + recording.levels.get("disk") + "; more detail is kept in memory for a minute and is only in saved moments";
    }

    static String brief(Event e) {
        return e.line().replaceFirst(" stack=.*", "").replaceAll(" +", " ");
    }
}
