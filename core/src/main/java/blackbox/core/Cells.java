package blackbox.core;

import java.util.Arrays;

/**
 * The blocks of a chunk in few bytes: 920 for a chunk of a flight where deflate needs 1470, and it takes about as long
 * (docs/adr/0018). A block is mostly the same as the one below it, west of it or north of it, and how sure that is depends
 * on whether those three agree and whether it was so in the layer below. The answers go through the usual binary
 * arithmetic coder, the one of LZMA.
 *
 * <pre>[sections]([y])[palette size][cells of the palette][answers]</pre>
 */
final class Cells {
    private static final int LAYER = 256, KINDS = 16, CONTEXTS = 128 * KINDS, HALF = 2048, SURE = 4096, SPEED = 4;

    /** Is it the one below; the one to the west; the one to the north: by what is around. */
    private final short[] same = new short[3 * CONTEXTS];
    /** Is a whole row what is below it: by whether the three rows before it were, and that same row in the layer below. */
    private final short[] rows = new short[32];
    /** Which one of the palette it is then, bit by bit, by the one below. */
    private final short[] which;
    private final int bits, places;

    private byte[] data;
    private int at, end;
    // writing
    private long low, waits = 1;
    private int held;
    // both
    private int range = -1;
    // reading
    private int code;

    private Cells(int colours, byte[] data, int at, int end) {
        bits = 32 - Integer.numberOfLeadingZeros(Math.max(1, colours - 1));
        places = bits <= 6 ? KINDS + 1 : 1;
        which = new short[places << bits];
        Arrays.fill(same, (short) HALF);
        Arrays.fill(which, (short) HALF);
        Arrays.fill(rows, (short) HALF);
        this.data = data;
        this.at = at;
        this.end = end;
    }

    static byte[] pack(Blocks blocks) {
        Buf head = new Buf(256);
        int count = 0;
        for (int y = blocks.lowest(); y < blocks.end(); y++) if (blocks.filled(y) != null) count++;
        int[] ids = new int[count * ChunkCopy.CELLS], ys = new int[count];
        int[] slots = new int[1 << 8], palette = new int[1 << 6];
        int colours = 0, s = 0;
        for (int y = blocks.lowest(); y < blocks.end(); y++) {
            int[] cells = blocks.filled(y);
            if (cells == null) continue;
            int last = -1, lastId = 0, base = s * ChunkCopy.CELLS;
            for (int n = 0; n < cells.length; n++) {
                int cell = cells[n];
                if (cell != last) {
                    if (colours * 2 >= slots.length) slots = more(slots.length * 2, palette, colours);
                    int slot = slot(slots, palette, cell);
                    if (slots[slot] == 0) {
                        if (colours == palette.length) palette = Arrays.copyOf(palette, colours * 2);
                        palette[colours] = cell;
                        slots[slot] = ++colours;
                    }
                    last = cell;
                    lastId = slots[slot] - 1;
                }
                ids[base + n] = lastId;
            }
            ys[s++] = y;
        }
        head.varint(count);
        for (int y : ys) head.zigzag(y);
        head.varint(colours);
        for (int n = 0; n < colours; n++) head.varint(palette[n]);
        Cells c = new Cells(colours, Arrays.copyOf(head.data, head.size + 2048), head.size, 0);
        if (colours > 1) {
            c.code(ids, ys, true);
            c.close();
        }
        return Arrays.copyOf(c.data, c.at);
    }

    static void unpack(byte[] packed, Blocks into) {
        into.clear();
        Buf.In in = new Buf.In(packed, 0, packed.length);
        int[] ys = new int[in.varint()];
        for (int i = 0; i < ys.length; i++) ys[i] = (int) in.zigzag();
        int[] palette = new int[in.varint()];
        for (int i = 0; i < palette.length; i++) palette[i] = in.varint();
        int[] ids = new int[ys.length * ChunkCopy.CELLS];
        if (palette.length > 1) {
            Cells c = new Cells(palette.length, packed, in.at + 1, packed.length); // the first byte is always zero
            for (int i = 0; i < 4; i++) c.code = c.code << 8 | c.next();
            c.code(ids, ys, false);
        }
        for (int s = 0; s < ys.length; s++) {
            int[] cells = into.section(ys[s]);
            for (int n = 0, from = s * ChunkCopy.CELLS; n < cells.length; n++) cells[n] = palette[ids[from + n]];
        }
    }

    private static int[] more(int size, int[] palette, int colours) {
        int[] slots = new int[size];
        for (int i = 0; i < colours; i++) slots[slot(slots, palette, palette[i])] = i + 1;
        return slots;
    }

    private static int slot(int[] slots, int[] palette, int cell) {
        int mask = slots.length - 1, s = (cell * 0x9E3779B9 >>> 12) & mask;
        while (slots[s] != 0 && palette[slots[s] - 1] != cell) s = s + 1 & mask;
        return s;
    }

    /** Goes through all the blocks in the same way for both: the numbers are read from ids, or put there. */
    private void code(int[] ids, int[] ys, boolean write) {
        int layer = 0; // a bit for every row of the layer below, then of this one
        for (int s = 0; s < ys.length; s++) {
            boolean ground = s > 0 && ys[s - 1] == ys[s] - 1;
            int recent = 0;
            for (int row = 0; row < LAYER; row++) {
                int from = s * ChunkCopy.CELLS + row * 16, z = row & 15;
                boolean under = row >= 16 || ground;
                if (under) {
                    int around = (recent & 7) << 1 | layer >> z & 1;
                    boolean all = write && asBelow(ids, from);
                    all = bit(rows, around | (z == 0 ? 16 : 0), all, write);
                    recent = recent << 1 | (all ? 1 : 0);
                    layer = layer & ~(1 << z) | (all ? 1 << z : 0);
                    if (all) {
                        if (!write) System.arraycopy(ids, from - LAYER, ids, from, 16);
                        continue;
                    }
                }
                row(ids, from, z, under, write);
            }
        }
    }

    private static boolean asBelow(int[] ids, int from) {
        for (int i = from; i < from + 16; i++) if (ids[i] != ids[i - LAYER]) return false;
        return true;
    }

    private void row(int[] ids, int from, int z, boolean under, boolean write) {
        for (int x = 0; x < 16; x++) {
            int i = from + x;
            int below = under ? ids[i - LAYER] : -1, west = x > 0 ? ids[i - 1] : -1, north = z > 0 ? ids[i - 16] : -1;
            int around = (below == west ? 1 : 0) | (below == north ? 2 : 0) | (west == north ? 4 : 0);
            if (under) {
                if ((x > 0 ? ids[i - LAYER - 1] : -1) == west) around |= 8;
                if ((z > 0 ? ids[i - LAYER - 16] : -1) == north) around |= 16;
                if ((x < 15 ? ids[i - LAYER + 1] : -1) == below) around |= 32;
                if ((z < 15 ? ids[i - LAYER + 16] : -1) == below) around |= 64;
            }
            around *= KINDS;
            int v = write ? ids[i] : -1;
            if (below >= 0 && bit(same, around + kind(below), v == below, write)) v = below;
            else if (west >= 0 && west != below && bit(same, CONTEXTS + around + kind(west), v == west, write)) v = west;
            else if (north >= 0 && north != below && north != west && bit(same, 2 * CONTEXTS + around + kind(north), v == north, write)) v = north;
            else {
                int node = 1, tree = (places == 1 ? 0 : Math.min(below + 1, KINDS)) << bits;
                for (int k = bits - 1; k >= 0; k--) node = node << 1 | (bit(which, tree + node, (v >> k & 1) == 0, write) ? 0 : 1);
                v = node - (1 << bits);
            }
            ids[i] = v;
        }
    }

    private static int kind(int id) {
        return Math.min(id + 1, KINDS - 1);
    }

    /** @param yes only when writing */
    private boolean bit(short[] chances, int i, boolean yes, boolean write) {
        int chance = chances[i], bound = (range >>> 12) * chance;
        if (!write) yes = Integer.compareUnsigned(code, bound) < 0;
        if (yes) {
            range = bound;
            chances[i] += SURE - chance >> SPEED;
        } else {
            if (write) low += bound & 0xFFFFFFFFL;
            else code -= bound;
            range -= bound;
            chances[i] -= chance >> SPEED;
        }
        while ((range & 0xFF000000) == 0) {
            range <<= 8;
            if (write) shift();
            else code = code << 8 | next();
        }
        return yes;
    }

    private int next() {
        return at < end ? data[at++] & 255 : 0;
    }

    private void shift() {
        if (low < 0xFF000000L || low > 0xFFFFFFFFL) {
            int c = held;
            do {
                if (at == data.length) data = Arrays.copyOf(data, at * 2);
                data[at++] = (byte) (c + (int) (low >>> 32));
                c = 255;
            } while (--waits != 0);
            held = (int) (low >>> 24) & 255;
        }
        waits++;
        low = (low & 0x00FFFFFF) << 8;
    }

    /** Zeros at the end need not be written: {@link #next} gives them. */
    private void close() {
        int from = at;
        for (int i = 0; i < 5; i++) shift();
        while (at > from && data[at - 1] == 0) at--;
    }
}
