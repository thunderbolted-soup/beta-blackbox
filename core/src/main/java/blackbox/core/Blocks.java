package blackbox.core;

import java.util.Arrays;

/**
 * The blocks of one chunk, one number each: the state shifted by four, and the metadata. State 0 is air, others are the
 * number of their name plus one. A section that is not here is all air.
 */
final class Blocks {
    private static final int EVEN = 64;

    /** By the section's y, counted from {@link #EVEN} below zero so that worlds may go down. */
    private int[][] sections = new int[EVEN + 32][];
    private int[][] spare = new int[32][];
    private int spares;

    void clear() {
        for (int i = 0; i < sections.length; i++) {
            if (sections[i] == null) continue;
            if (spares < spare.length) spare[spares++] = sections[i];
            sections[i] = null;
        }
    }

    /** Its cells, x fastest, then z, then y. Made of air when it was not here. */
    int[] section(int y) {
        int at = y + EVEN;
        if (at >= sections.length) sections = Arrays.copyOf(sections, at + 16);
        int[] cells = sections[at];
        if (cells == null) {
            if (spares > 0) Arrays.fill(cells = spare[--spares], 0);
            else cells = new int[ChunkCopy.CELLS];
            sections[at] = cells;
        }
        return cells;
    }

    boolean has(int y) {
        int at = y + EVEN;
        return at >= 0 && at < sections.length && sections[at] != null;
    }

    /** The sections there can be: from this y on, up to {@link #end}. */
    int lowest() {
        return -EVEN;
    }

    int end() {
        return sections.length - EVEN;
    }

    /** Null when it is all air. */
    int[] filled(int y) {
        int[] cells = sections[y + EVEN];
        return cells == null || air(cells) ? null : cells;
    }

    /** @param place as {@link #place} gives it */
    int get(int place) {
        int at = (place >> 12) + EVEN;
        return at < 0 || at >= sections.length || sections[at] == null ? 0 : sections[at][place & 4095];
    }

    void set(int place, int cell) {
        section(place >> 12)[place & 4095] = cell;
    }

    /** Where a block is in its chunk. x and z may be those of the world. */
    static int place(int x, int y, int z) {
        return y << 8 | (z & 15) << 4 | x & 15;
    }

    static long key(int chunkX, int chunkZ) {
        return (long) chunkX << 32 | chunkZ & 0xFFFFFFFFL;
    }

    interface Difference {
        void at(int place, int was, int now);
    }

    /** How many blocks differ. */
    int compare(Blocks now, Difference tell) {
        int found = 0;
        for (int i = 0; i < Math.max(sections.length, now.sections.length); i++) {
            int[] a = i < sections.length ? sections[i] : null, b = i < now.sections.length ? now.sections[i] : null;
            if (a == b || a != null && Arrays.equals(a, b)) continue;
            for (int n = 0; n < ChunkCopy.CELLS; n++) {
                int was = a == null ? 0 : a[n], is = b == null ? 0 : b[n];
                if (was == is) continue;
                found++;
                if (tell != null) tell.at(i - EVEN << 12 | n, was, is);
            }
        }
        return found;
    }

    /**
     * The same blocks always give the same bytes: [sections]([y][palette size][cells of the palette][index of every block]).
     * Air above the last section is not mentioned.
     */
    void write(Buf b) {
        int count = 0;
        for (int[] s : sections) if (s != null && !air(s)) count++;
        b.varint(count);
        for (int i = 0; i < sections.length; i++) {
            int[] cells = sections[i];
            if (cells == null || air(cells)) continue;
            b.zigzag(i - EVEN);
            palette(cells);
            b.varint(colours);
            for (int n = 0; n < colours; n++) b.varint(palette[n]);
            if (colours == 1) continue;
            byte[] one = new byte[ChunkCopy.CELLS];
            for (int n = 0; n < one.length; n++) one[n] = (byte) index[n];
            b.bytes(one, 0, one.length);
            if (colours <= 256) continue;
            for (int n = 0; n < one.length; n++) one[n] = (byte) (index[n] >> 8);
            b.bytes(one, 0, one.length);
        }
    }

    void read(Buf.In in) {
        clear();
        for (int count = in.varint(); count > 0; count--) {
            int[] cells = section((int) in.zigzag());
            int colours = in.varint();
            int[] palette = new int[colours];
            for (int n = 0; n < colours; n++) palette[n] = in.varint();
            if (colours == 1) {
                Arrays.fill(cells, palette[0]);
                continue;
            }
            int low = in.at, high = colours > 256 ? low + ChunkCopy.CELLS : -1;
            for (int n = 0; n < cells.length; n++) {
                cells[n] = palette[in.data[low + n] & 255 | (high < 0 ? 0 : (in.data[high + n] & 255) << 8)];
            }
            in.at += high < 0 ? ChunkCopy.CELLS : 2 * ChunkCopy.CELLS;
        }
    }

    private static boolean air(int[] cells) {
        for (int c : cells) if (c != 0) return false;
        return true;
    }

    // the palette of the section being written: a small table with open addressing, in the order the cells come
    private final int[] palette = new int[ChunkCopy.CELLS], index = new int[ChunkCopy.CELLS];
    private int[] slots = new int[ChunkCopy.CELLS * 4];
    private int colours;

    private void palette(int[] cells) {
        Arrays.fill(slots, 0);
        colours = 0;
        int last = -1, lastIndex = 0;
        for (int n = 0; n < cells.length; n++) {
            int cell = cells[n];
            if (cell != last) {
                int s = slot(cell);
                if (slots[s] == 0) {
                    palette[colours] = cell;
                    slots[s] = ++colours;
                }
                last = cell;
                lastIndex = slots[s] - 1;
            }
            index[n] = lastIndex;
        }
    }

    private int slot(int cell) {
        int mask = slots.length - 1, s = (cell * 0x9E3779B9 >>> 16) & mask;
        while (slots[s] != 0 && palette[slots[s] - 1] != cell) s = s + 1 & mask;
        return s;
    }
}
