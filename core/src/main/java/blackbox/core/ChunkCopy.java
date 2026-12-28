package blackbox.core;

import java.util.Arrays;

/**
 * The arrays of a chunk just as the game holds them, taken by the game thread. What they mean is worked out by the
 * writer. Copies are used again and again, so that nothing is allocated for them in the long run.
 */
public final class ChunkCopy {
    /** Written into the recording: why this copy was taken. The order is part of the format. */
    public enum Why { NEW, DECORATED, CHECK, SILENT, BASE }

    static final int CELLS = 4096;

    public int x, z;
    public Why why;
    long tick;

    int sections;
    int[] y = new int[8], bits = new int[8], blocksAt = new int[8], paletteAt = new int[8];
    long[] blocks = new long[8 * 256];
    byte[] meta = new byte[8 * CELLS / 2];
    int[] palette = new int[128];
    private int blocksUsed, paletteUsed;

    public void begin(int x, int z, Why why) {
        this.x = x;
        this.z = z;
        this.why = why;
        sections = blocksUsed = paletteUsed = 0;
    }

    /**
     * @param y      which section it is, counted from height zero
     * @param bits   of one number in blocks: 64 / bits whole numbers in a long, lowest first, x fastest, then z, then y.
     *               0: the whole section is the first state of the palette
     * @param blocks indexes in the palette that follows, or the states themselves if none follows
     * @param meta   half a byte each, low half first, z fastest, then y, then x
     */
    public void section(int y, int bits, long[] blocks, byte[] meta) {
        if (sections == this.y.length) {
            int more = sections * 2;
            this.y = Arrays.copyOf(this.y, more);
            this.bits = Arrays.copyOf(this.bits, more);
            blocksAt = Arrays.copyOf(blocksAt, more);
            paletteAt = Arrays.copyOf(paletteAt, more);
            this.meta = Arrays.copyOf(this.meta, more * CELLS / 2);
        }
        if (blocksUsed + blocks.length > this.blocks.length) {
            this.blocks = Arrays.copyOf(this.blocks, Math.max(this.blocks.length * 2, blocksUsed + blocks.length));
        }
        this.y[sections] = y;
        this.bits[sections] = bits;
        blocksAt[sections] = blocksUsed;
        paletteAt[sections] = paletteUsed;
        System.arraycopy(blocks, 0, this.blocks, blocksUsed, blocks.length);
        System.arraycopy(meta, 0, this.meta, sections * CELLS / 2, CELLS / 2);
        blocksUsed += blocks.length;
        sections++;
    }

    /** One more state in the palette of the last section, a number from {@link Recorder#state}. */
    public void state(int state) {
        if (paletteUsed == palette.length) palette = Arrays.copyOf(palette, paletteUsed * 2);
        palette[paletteUsed++] = state;
    }

    /** What waits for the writer, in bytes. */
    int size() {
        return 64 + blocksUsed * 8 + sections * CELLS / 2 + paletteUsed * 4;
    }

    /** Everything in it as cells of a chunk. */
    void read(Blocks into) {
        into.clear();
        for (int s = 0; s < sections; s++) {
            int[] cells = into.section(y[s]);
            int bits = this.bits[s], from = paletteAt[s], states = (s + 1 < sections ? paletteAt[s + 1] : paletteUsed) - from;
            if (bits == 0) Arrays.fill(cells, states == 0 ? 0 : palette[from] << 4);
            else {
                int inLong = 64 / bits, at = blocksAt[s];
                long mask = (1L << bits) - 1;
                for (int i = 0; i < CELLS; ) {
                    long word = blocks[at++];
                    for (int n = 0; n < inLong && i < CELLS; n++, word >>>= bits) {
                        int v = (int) (word & mask);
                        cells[i++] = (states == 0 ? v : palette[from + v]) << 4;
                    }
                }
            }
            int metaAt = s * CELLS / 2;
            for (int i = 0; i < CELLS / 2; i++) {
                int two = meta[metaAt + i];
                if (two == 0) continue;
                int x = i >> 7, y = i >> 3 & 15, z = i << 1 & 14; // two blocks that differ in the lowest bit of z
                cells[y << 8 | z << 4 | x] |= two & 15;
                cells[y << 8 | (z | 1) << 4 | x] |= two >> 4 & 15;
            }
        }
    }
}
