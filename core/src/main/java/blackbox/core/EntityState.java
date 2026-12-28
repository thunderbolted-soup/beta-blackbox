package blackbox.core;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Everybody who is there, made by playing the records in order. The writer has one to begin every segment with. */
final class EntityState {
    private Map<Integer, EntityTick> now = new LinkedHashMap<>();
    private long tick = -1;
    /** False in files older than version 6: there nobody says that an entity is gone, its rows only end. */
    boolean exact;

    EntityState copy() {
        EntityState c = new EntityState();
        c.now.putAll(now);
        c.tick = tick;
        c.exact = exact;
        return c;
    }

    /** @param rows gets every row that says something new, may be null, as names may */
    void play(int type, Buf.In in, List<String> names, Consumer<EntityTick> rows) {
        in.i64(); // no event
        tick = in.i64();
        if (type == Format.GONE) {
            exact = true;
            while (in.at < in.end) gone(now.remove(in.varint()), rows);
            return;
        }
        if (type == Format.ENTITIES) {
            while (in.at < in.end) {
                int id = new Buf.In(in.data, in.at, in.end).varint();
                EntityTick row = EntityTick.read(in, tick, names, now);
                if (row == null) now.remove(id); // better unknown than wrong
                else {
                    now.put(id, row);
                    if (rows != null) rows.accept(row);
                }
            }
            return;
        }
        exact = true;
        Map<Integer, EntityTick> all = new LinkedHashMap<>();
        while (in.at < in.end) {
            long since = tick - in.varint();
            EntityTick row = EntityTick.read(in, since, names, now), before = now.remove(row.id);
            all.put(row.id, row);
            if (rows != null && (before == null || before.tick != row.tick)) rows.accept(row);
        }
        for (EntityTick left : now.values()) gone(left, rows);
        now = all;
    }

    private void gone(EntityTick was, Consumer<EntityTick> rows) {
        if (was == null || rows == null) return;
        EntityTick row = new EntityTick();
        row.copy(was);
        row.tick = tick;
        row.gone = true;
        rows.accept(row);
    }

    /** Everybody whole, for the beginning of a segment. */
    void write(Buf b) {
        if (tick < 0) return;
        b.begin(Format.EVERYBODY);
        b.i64(0);
        b.i64(tick);
        for (EntityTick e : now.values()) {
            b.varint((int) (tick - e.tick));
            e.writeWhole(b, e.kind);
        }
        b.end();
    }
}
