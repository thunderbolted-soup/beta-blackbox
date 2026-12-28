package blackbox.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Everybody but the player at any tick of a recording, for somebody who shows them. Goes forward tick by tick; copies of
 * the state are kept in memory, so going back begins at the nearest one and costs no more than that way. One thread at a
 * time. Later work may put its own frames behind the same three questions: {@link #to}, {@link #there}, {@link #find}.
 */
public final class Crowd {
    /** Copies: so many ticks apart, further when there are more of them than that. */
    private static final int EVERY = 100, MOST = 256;

    private static final class Frame {
        final long tick;
        final int next;
        final List<Actor> all;

        Frame(long tick, int next, Collection<Actor> all) {
            this.tick = tick;
            this.next = next;
            this.all = copy(all);
        }
    }

    /** Rows that say what is older than themselves: behind a lost piece everybody who is there is told of anew. */
    interface Late {
        /** The first tick at which this row was known. */
        long since(int row);
    }

    private final List<EntityTick> rows;
    private final Late late;
    private final boolean exact;
    private final long first;
    private long last;
    private int every = EVERY;
    private final List<Frame> frames = new ArrayList<>();
    private final Map<Integer, Actor> now = new HashMap<>();
    /** What is new in the tick being played, by number. */
    private final Map<Integer, EntityTick> news = new HashMap<>();
    private long tick;
    /** Rows before this one have been played. */
    private int next;

    public Crowd(Recording recording) {
        this(recording.entities, recording.exactEntities(), recording.firstTick());
        grow(recording.lastTick());
        to(first);
    }

    /** @param rows by tick, there may come more of them. Whoever makes it says with {@link #grow} how far they go. */
    Crowd(List<EntityTick> rows, boolean exact, long first) {
        this.rows = rows;
        late = rows instanceof Late ? (Late) rows : i -> Long.MIN_VALUE;
        this.exact = exact;
        this.first = last = first;
        begin();
        frames.add(new Frame(tick, next, now.values()));
    }

    /** All rows up to the end of this tick are there now. It has to stand at the end of what it knew, as it does before the first {@link #to}. */
    void grow(long to) {
        last = Math.max(last, to);
        while (tick < last) {
            play();
            if ((tick - first) % every != 0) continue;
            frames.add(new Frame(tick, next, now.values()));
            if (frames.size() <= MOST) continue;
            for (int i = frames.size() / 2; i > 0; i--) frames.remove(i * 2 - 1);
            every *= 2;
        }
    }

    private static List<Actor> copy(Collection<Actor> all) {
        List<Actor> copy = new ArrayList<>(all.size());
        for (Actor a : all) copy.add(a.copy());
        return copy;
    }

    /** Some were last written about long before the recording begins. */
    private void begin() {
        tick = first;
        for (; next < rows.size() && rows.get(next).tick <= first && late.since(next) <= first; next++) {
            EntityTick row = rows.get(next);
            if (row.gone) now.remove(row.id);
            else now.put(row.id, new Actor(row));
        }
        old();
    }

    /** Goes to the end of a tick; before the first and after the last there is nothing. */
    public void to(long wanted) {
        long target = Math.max(first, Math.min(last, wanted));
        Frame from = frames.get((int) Math.min(frames.size() - 1, (target - first) / every));
        if (target < tick || from.tick > tick) {
            tick = from.tick;
            next = from.next;
            now.clear();
            for (Actor a : from.all) now.put(a.id, a.copy());
        }
        while (tick < target) play();
    }

    private void play() {
        tick++;
        if (!news.isEmpty()) news.clear();
        boolean left = false;
        for (; next < rows.size() && rows.get(next).tick <= tick && late.since(next) <= tick; next++) {
            EntityTick row = rows.get(next);
            news.put(row.id, row);
            left |= row.gone;
        }
        for (Actor a : now.values()) a.tick(news.isEmpty() ? null : news.remove(a.id));
        if (!news.isEmpty()) for (EntityTick row : news.values()) now.put(row.id, new Actor(row));
        if (left) now.values().removeIf(a -> a.now.gone);
        old();
    }

    /** In old files nobody says that an entity is gone: everybody had a row once a second. */
    private void old() {
        if (!exact) now.values().removeIf(a -> a.now.tick <= tick - 20);
    }

    /** In no order. They are good until the next {@link #to}. */
    public Collection<Actor> there() {
        return now.values();
    }

    /** Null when nobody with this number is there. */
    public Actor find(int id) {
        return now.get(id);
    }
}
