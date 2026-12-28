package blackbox.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Something that happened on a tick. Values are Long, Double, Boolean or String. */
public final class Event {
    public long id, tick;
    public int frame;
    public Level level;
    public String category, name, who;
    public final Map<String, Object> fields = new LinkedHashMap<>();
    public final List<Link> links = new ArrayList<>(2);
    /** Never lost, and neither is what led to it: set for damage of the player. ERROR and WARN are so without it. */
    public boolean vital;
    /** Reading: it had links of kind STATE, but they were not recorded. */
    public boolean statesOff;

    // what the recorder did with it; an event must not change after it was recorded
    static final byte NOWHERE = 0, WITHOUT_STATES = 1, WHOLE = 2;
    byte onDisk;
    boolean kept;

    public Event(Level level, String category, String name, String who) {
        this.level = level;
        this.category = category;
        this.name = name;
        this.who = who;
    }

    public Event with(String key, Object value) {
        if (value instanceof Integer) value = ((Integer) value).longValue();
        if (value instanceof Float) value = ((Float) value).doubleValue();
        fields.put(key, value == null ? "none" : value);
        return this;
    }

    /** Number 0 means "not known" and adds nothing. What {@link Link#off} gives is a cause that was not recorded. */
    public Event because(Link.Kind kind, long event) {
        return because(kind, event, null);
    }

    public Event because(Link.Kind kind, long event, String field) {
        if (event != 0) links.add(new Link(kind, event, field));
        return this;
    }

    boolean hasStates() {
        for (int i = 0; i < links.size(); i++) if (links.get(i).kind == Link.Kind.STATE) return true;
        return false;
    }

    private void writeLinks(Buf b, Names names, boolean states, boolean others) {
        int count = 0;
        for (Link l : links) if (l.kind == Link.Kind.STATE ? states : others) count++;
        b.u8(count);
        for (Link l : links) {
            if (!(l.kind == Link.Kind.STATE ? states : others)) continue;
            b.u8(l.kind.ordinal());
            b.i64(l.event);
            if (l.kind == Link.Kind.STATE) b.i32(names.quick(l.field));
        }
    }

    /** The state links alone, for an event that was written without them. */
    void writeStates(Buf b, Names names, int type) {
        b.begin(type);
        b.i64(id);
        b.i64(tick);
        writeLinks(b, names, true, false);
        b.end();
    }

    static List<Link> readLinks(Buf.In in, List<String> names) {
        List<Link> links = new ArrayList<>();
        for (int n = in.u8(); n > 0; n--) {
            Link.Kind kind = Link.Kind.values()[in.u8()];
            long cause = in.i64();
            links.add(new Link(kind, cause, kind == Link.Kind.STATE ? name(names, in.i32()) : null));
        }
        return links;
    }

    void write(Buf b, Names names, int type, boolean states) {
        b.begin(type);
        b.i64(id);
        b.i64(tick);
        b.i32(frame);
        b.u8(level.ordinal() | (states ? 0 : Format.NO_STATES));
        b.i32(names.quick(category));
        b.i32(names.quick(name));
        b.str(who);
        writeLinks(b, names, states, true);
        b.u8(fields.size());
        for (Map.Entry<String, Object> f : fields.entrySet()) {
            b.i32(names.quick(f.getKey()));
            Object v = f.getValue();
            if (v instanceof Long) {
                b.u8(0);
                b.i64((Long) v);
            } else if (v instanceof Double) {
                b.u8(1);
                b.f64((Double) v);
            } else if (v instanceof Boolean) {
                b.u8(2);
                b.bool((Boolean) v);
            } else {
                b.u8(3);
                b.str(v.toString());
            }
        }
        b.end();
    }

    static Event read(Buf.In in, List<String> names) {
        long id = in.i64(), tick = in.i64();
        int frame = in.i32();
        int level = in.u8();
        Event e = new Event(Level.values()[level & 7], name(names, in.i32()), name(names, in.i32()), in.str());
        e.id = id;
        e.tick = tick;
        e.frame = frame;
        e.statesOff = (level & Format.NO_STATES) != 0;
        e.links.addAll(readLinks(in, names));
        for (int n = in.u8(); n > 0; n--) {
            String key = name(names, in.i32());
            int type = in.u8();
            Object v = type == 0 ? (Object) in.i64() : type == 1 ? (Object) in.f64() : type == 2 ? (Object) in.bool() : in.str();
            e.fields.put(key, v);
        }
        return e;
    }

    private static String name(List<String> names, int id) {
        return id >= 0 && id < names.size() ? names.get(id) : "?" + id;
    }

    /** The line of events.log. */
    public String text() {
        StringBuilder s = new StringBuilder(line());
        for (int i = 0; i < links.size(); i++) s.append(i == 0 ? "  <" : ",").append(links.get(i));
        if (statesOff) s.append(links.isEmpty() ? "  <" : ",").append("state:off");
        return s.toString();
    }

    /** The same without the links. */
    public String line() {
        StringBuilder s = new StringBuilder();
        s.append('e').append(id).append(" t=").append(tick).append(' ').append(pad(level.name(), 5)).append(' ')
                .append(pad(category, 7)).append(' ').append(pad(name, 12)).append(' ').append(who).append(' ');
        for (Map.Entry<String, Object> f : fields.entrySet()) {
            s.append(' ').append(f.getKey()).append('=').append(show(f.getValue()));
        }
        return s.toString();
    }

    public static String show(Object v) {
        if (v instanceof Double || v instanceof Float) {
            double d = ((Number) v).doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 1e9) return Long.toString((long) d);
            String text = Fixed.append(new StringBuilder(), d, 4).toString();
            return text.equals("0.0000") || text.equals("-0.0000") ? String.format(java.util.Locale.ROOT, "%.2e", d) : text;
        }
        return String.valueOf(v);
    }

    private static String pad(String s, int width) {
        StringBuilder b = new StringBuilder(s);
        while (b.length() < width) b.append(' ');
        return b.toString();
    }
}
