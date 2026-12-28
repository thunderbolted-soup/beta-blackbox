package blackbox.cli;

import blackbox.core.*;

import java.lang.reflect.*;
import java.util.*;

/**
 * Per-tick tables, found by looking at {@link Recording}: every public list of a record class is a table and every public
 * field of the class is a column. A slice that adds such a list needs no change here.
 */
record Tables(String name, Class<?> type, List<Field> columns, List<?> rows) {

    /** Null gives the shape without rows. */
    static List<Tables> of(Recording r) {
        List<Tables> found = new ArrayList<>();
        for (Field f : Recording.class.getFields()) {
            if (Modifier.isStatic(f.getModifiers()) || !List.class.isAssignableFrom(f.getType())) continue;
            if (!(((ParameterizedType) f.getGenericType()).getActualTypeArguments()[0] instanceof Class<?> type)) continue;
            if (type == Event.class || type == String.class) continue;
            List<Field> columns = Arrays.stream(type.getFields()).filter(c -> !Modifier.isStatic(c.getModifiers())).toList();
            try {
                found.add(new Tables(name(type), type, columns, r == null ? List.of() : (List<?>) f.get(r)));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        return found;
    }

    /** PlayerTick: player_ticks. Frames are not ticks, whatever their class is called. */
    private static String name(Class<?> type) {
        if (type == FrameTick.class) return "frames";
        return type.getSimpleName().replaceAll("(?<=[a-z0-9])(?=[A-Z])", "_").toLowerCase(Locale.ROOT) + "s";
    }

    static Object value(Object row, Field column) {
        try {
            return column.get(row);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What a row says about its tick; a row that only knows its frame gets the last tick finished when it was drawn. */
    Long tick(Recording r, Object row) {
        for (Field c : columns) {
            if (c.getName().equals("tick")) return ((Number) value(row, c)).longValue();
        }
        for (Field c : columns) {
            if (c.getName().equals("frame")) return tickOfFrame(r, ((Number) value(row, c)).longValue());
        }
        return null;
    }

    static Long tickOfFrame(Recording r, long frame) {
        int low = 0, high = r.players.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (r.players.get(mid).frame <= frame) low = mid + 1;
            else high = mid;
        }
        return low == 0 ? null : r.players.get(low - 1).tick;
    }

    Map<String, Object> map(Recording r, Object row) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tick", tick(r, row));
        for (Field c : columns) m.putIfAbsent(c.getName(), value(row, c));
        return m;
    }

    static String sqlType(Field c) {
        Class<?> t = c.getType();
        if (t == double.class || t == Double.class) return "DOUBLE";
        if (t == float.class || t == Float.class) return "REAL";
        if (t == long.class || t == Long.class) return "BIGINT";
        if (t == int.class || t == Integer.class || t == short.class || t == byte.class) return "INTEGER";
        if (t == boolean.class || t == Boolean.class) return "BOOLEAN";
        return Map.class.isAssignableFrom(t) || Iterable.class.isAssignableFrom(t) ? "JSON" : "VARCHAR";
    }

    String ddl() {
        StringBuilder s = new StringBuilder("CREATE TABLE ").append(name).append(" (tick BIGINT");
        for (Field c : columns) {
            if (!c.getName().equals("tick")) s.append(", \"").append(c.getName()).append("\" ").append(sqlType(c));
        }
        return s.append(')').toString();
    }
}
