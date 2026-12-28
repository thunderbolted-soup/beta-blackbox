package blackbox.mod.viewer;

import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import blackbox.core.Recording;
import blackbox.mod.Words;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The events of a recording for whoever watches it: those of a tick, the ones about the player first, and what led to one of them. */
final class Happenings {
    private final Map<Long, List<Event>> byTick = new HashMap<>();
    private final Map<Long, Event> byId = new HashMap<>();

    Happenings(Recording recording) {
        for (Event e : recording.events) {
            byTick.computeIfAbsent(e.tick, t -> new ArrayList<>(4)).add(e);
            byId.put(e.id, e);
        }
        Comparator<Event> order = Comparator.comparingInt(Happenings::rank);
        for (List<Event> all : byTick.values()) all.sort(order); // it keeps the order of what is alike
    }

    private static int rank(Event e) {
        int loud = e.level.ordinal() <= Level.WARN.ordinal() ? 0 : 1;
        if (e.who.startsWith("player")) return e.category.equals("sound") || e.level.ordinal() > Level.INFO.ordinal() ? 3 : loud;
        for (Object v : e.fields.values()) if (v instanceof String s && s.startsWith("player#")) return 2;
        return e.level.ordinal() > Level.INFO.ordinal() ? 6 : e.category.equals("sound") || e.category.equals("render") ? 5 : 4;
    }

    List<Event> at(long tick) {
        return byTick.getOrDefault(tick, List.of());
    }

    /** A cause: the event, or null and why it is not known. */
    record Cause(Event event, String unknown) {
    }

    List<Cause> causes(Event e) {
        List<Cause> all = new ArrayList<>();
        for (Link l : e.links) {
            Event from = byId.get(l.event);
            Cause c = from != null ? new Cause(from, null) : new Cause(null, l.event < 0 ? Words.get("blackbox.view.cause.off", l.off()) : Words.get("blackbox.view.cause.lost"));
            if (!all.contains(c)) all.add(c);
        }
        return all;
    }

    /** In the language of the game when there are words for it, otherwise as it is in events.log. */
    static String tell(Event e) {
        String key = "blackbox.event." + e.category + "." + e.name, words = Words.get(key), by = by(e);
        if (by == null && words.contains("{by}")) { // a fall has nobody behind it
            String alone = Words.get(key + ".alone");
            if (!alone.equals(key + ".alone")) words = alone;
        }
        StringBuilder s = new StringBuilder(e.who).append(": ");
        if (words.equals(key)) {
            s.append(e.category).append('.').append(e.name);
            for (Map.Entry<String, Object> f : e.fields.entrySet()) if (!f.getKey().equals("stack")) s.append(' ').append(f.getKey()).append('=').append(value(f.getValue()));
            return s.toString();
        }
        for (int at = 0; at < words.length(); ) { // {cause} is the field of this name
            int from = words.indexOf('{', at), to = words.indexOf('}', from);
            if (from < 0 || to < 0) {
                s.append(words, at, words.length());
                break;
            }
            String field = words.substring(from + 1, to);
            Object v = field.equals("by") && by != null ? by : e.fields.get(field);
            s.append(words, at, from).append(v == null ? "?" : value(v));
            at = to + 1;
        }
        return s.toString();
    }

    /** Whose doing it was, or null: for the game nobody is behind TNT, but we know which it was and who lit it. */
    private static String by(Event e) {
        Object by = e.fields.get("by"), bomb = e.fields.get("exploded"), lit = e.fields.get("litBy");
        if (by != null && !by.equals("none")) return value(by);
        return bomb == null ? null : lit == null ? value(bomb) : Words.get("blackbox.view.lit", bomb, lit);
    }

    /** All that is known of it, but for the stack. */
    static List<String> details(Event e) {
        List<String> all = new ArrayList<>();
        for (Map.Entry<String, Object> f : e.fields.entrySet()) if (!f.getKey().equals("stack")) all.add(f.getKey() + ": " + value(f.getValue()));
        return all;
    }

    private static String value(Object v) {
        return v instanceof Double d ? String.format(Locale.ROOT, "%.2f", d) : String.valueOf(v);
    }
}
