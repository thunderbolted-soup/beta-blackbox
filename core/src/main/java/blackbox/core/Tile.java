package blackbox.core;

import java.util.List;

/**
 * What a chest, a furnace or a sign has in it, from one tick on. Never changes. A furnace counts down in every tick, so
 * beside a number there is how much it changes a tick, and nothing is written while it goes on like that.
 */
final class Tile {
    static final int GONE = 0, WHOLE = 1, CLOCKS = 2;

    final long tick;
    final int x, y, z, type;
    final String holds, nbt;
    final int[] names;
    final long[] values;
    final byte[] steps;

    Tile(long tick, int x, int y, int z, int type, String holds, String nbt, int[] names, long[] values, byte[] steps) {
        this.tick = tick;
        this.x = x;
        this.y = y;
        this.z = z;
        this.type = type;
        this.holds = holds;
        this.nbt = nbt;
        this.names = names;
        this.values = values;
        this.steps = steps;
    }

    static long key(int x, int y, int z) {
        return (long) x << 38 | (z & 0x3FFFFFFL) << 12 | y & 0xFFF;
    }

    long key() {
        return key(x, y, z);
    }

    /** The same as it is at a later tick. */
    Tile at(long tick) {
        long[] now = values.clone();
        for (int i = 0; i < now.length; i++) now[i] += steps[i] * (tick - this.tick);
        return new Tile(tick, x, y, z, type, holds, nbt, names, now, steps);
    }

    void write(Buf b, int what) {
        b.begin(Format.TILE);
        b.i64(tick);
        b.zigzag(x);
        b.zigzag(y);
        b.zigzag(z);
        b.u8(what);
        if (what == WHOLE) {
            b.varint(type);
            b.str(holds);
            b.str(nbt);
        }
        if (what != GONE) {
            b.u8(names.length);
            for (int i = 0; i < names.length; i++) {
                b.varint(names[i]);
                b.zigzag(values[i]);
                b.zigzag(steps[i]);
            }
        }
        b.end();
    }

    /** From behind the tick. Changes the map of all that are there and gives back the one it is about, null when it is not known. */
    static Tile play(Buf.In in, long tick, java.util.Map<Long, Tile> all) {
        int x = (int) in.zigzag(), y = (int) in.zigzag(), z = (int) in.zigzag(), what = in.u8();
        Tile was = all.get(key(x, y, z));
        if (what == GONE) return all.remove(key(x, y, z));
        int type = what == WHOLE ? in.varint() : was == null ? 0 : was.type;
        String holds = what == WHOLE ? in.str() : was == null ? "" : was.holds, nbt = what == WHOLE ? in.str() : was == null ? "" : was.nbt;
        int n = in.u8();
        int[] names = new int[n];
        long[] values = new long[n];
        byte[] steps = new byte[n];
        for (int i = 0; i < n; i++) {
            names[i] = in.varint();
            values[i] = in.zigzag();
            steps[i] = (byte) in.zigzag();
        }
        if (what == CLOCKS && was == null) return null;
        Tile now = new Tile(tick, x, y, z, type, holds, nbt, names, values, steps);
        all.put(now.key(), now);
        return now;
    }

    /** "BurnTime=1599-1 CookTime=3+1": the number at that tick and what is added in every tick after it. */
    String clocks(List<String> table) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            s.append(i == 0 ? "" : " ").append(names[i] < table.size() ? table.get(names[i]) : "?" + names[i]).append('=').append(values[i]);
            if (steps[i] != 0) s.append(steps[i] > 0 ? "+" : "").append(steps[i]);
        }
        return s.toString();
    }
}
