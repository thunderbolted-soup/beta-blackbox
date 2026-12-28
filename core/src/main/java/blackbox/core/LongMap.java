package blackbox.core;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * By place. The hash of a Long is its halves one on the other, and that is x ^ z of a chunk: a thousand chunks around a
 * player would share some sixty numbers. Here they do not, and a copy of all of them is a copy of two arrays. No null inside.
 */
final class LongMap<V> extends AbstractMap<Long, V> {
    private static final Object GONE = new Object();

    private long[] keys;
    /** Null where nothing ever was. */
    private Object[] values;
    /** Places that are not null: with those that are gone. */
    private int size, used;

    LongMap() {
        clear();
    }

    LongMap(LongMap<V> from) {
        keys = from.keys.clone();
        values = from.values.clone();
        size = from.size;
        used = from.used;
    }

    /** Where it is, or where it would go when it is not here: then as -1 - place. */
    private int find(long key) {
        int mask = keys.length - 1, at = (int) (key * 0x9E3779B97F4A7C15L >>> 32) & mask, free = -1;
        while (true) {
            Object v = values[at];
            if (v == null) return -1 - (free < 0 ? at : free);
            if (v == GONE) {
                if (free < 0) free = at;
            } else if (keys[at] == key) return at;
            at = at + 1 & mask;
        }
    }

    @SuppressWarnings("unchecked")
    private V value(int at) {
        return (V) values[at];
    }

    @Override
    public V get(Object key) {
        int at = find((Long) key);
        return at < 0 ? null : value(at);
    }

    @Override
    public boolean containsKey(Object key) {
        return find((Long) key) >= 0;
    }

    @Override
    public V put(Long key, V now) {
        if (now == null) throw new NullPointerException();
        int at = find(key);
        if (at >= 0) {
            V was = value(at);
            values[at] = now;
            return was;
        }
        at = -1 - at;
        if (values[at] == null) used++;
        keys[at] = key;
        values[at] = now;
        size++;
        if (used * 2 > keys.length) again(size * 4);
        return null;
    }

    private void again(int room) {
        long[] oldKeys = keys;
        Object[] old = values;
        int length = 16;
        while (length < room) length *= 2;
        keys = new long[length];
        values = new Object[length];
        for (int i = 0; i < old.length; i++) {
            if (old[i] == null || old[i] == GONE) continue;
            int at = -1 - find(oldKeys[i]);
            keys[at] = oldKeys[i];
            values[at] = old[i];
        }
        used = size;
    }

    @Override
    public V remove(Object key) {
        int at = find((Long) key);
        if (at < 0) return null;
        V was = value(at);
        values[at] = GONE;
        size--;
        return was;
    }

    @Override
    public void clear() {
        keys = new long[16];
        values = new Object[16];
        size = used = 0;
    }

    @Override
    public int size() {
        return size;
    }

    /** One may take things out on the way with the iterator, and put other values in with the entry. */
    @Override
    public Set<Map.Entry<Long, V>> entrySet() {
        return new AbstractSet<Map.Entry<Long, V>>() {
            @Override
            public int size() {
                return size;
            }

            @Override
            public Iterator<Map.Entry<Long, V>> iterator() {
                return new Iterator<Map.Entry<Long, V>>() {
                    private int next, last;

                    @Override
                    public boolean hasNext() {
                        while (next < values.length && (values[next] == null || values[next] == GONE)) next++;
                        return next < values.length;
                    }

                    @Override
                    public Map.Entry<Long, V> next() {
                        if (!hasNext()) throw new NoSuchElementException();
                        int at = last = next++;
                        return new SimpleEntry<Long, V>(keys[at], value(at)) {
                            @Override
                            public V setValue(V now) {
                                values[at] = now;
                                return super.setValue(now);
                            }
                        };
                    }

                    @Override
                    public void remove() {
                        values[last] = GONE;
                        size--;
                    }
                };
            }
        };
    }
}
