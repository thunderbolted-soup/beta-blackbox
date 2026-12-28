package blackbox.core;

import java.util.Arrays;

/** Halves of sections of one chunk just as the game holds them, taken by the game thread; used again and again. */
public final class LightCopy {
    /** The bits of who has written, as the game thread knows it; see {@link Light#BY}. */
    public static final int GAME = 1, SHINEKO = 2, OTHER = 4, LOADED = Light.LOADED;

    public int x, z;
    int by;
    long tick;
    int count;
    int[] slots = new int[16];
    byte[] data = new byte[16 * Light.BYTES];

    /** @param by 0: nobody has written, the copy is there to see whether that is true */
    public void begin(int x, int z, int by) {
        this.x = x;
        this.z = z;
        this.by = by;
        count = 0;
    }

    /**
     * @param y    which section it is, counted from height zero
     * @param sky  the light of the sky, not of blocks
     * @param half a byte each, low half first, z fastest, then y, then x
     */
    public void half(int y, boolean sky, byte[] half) {
        if (count == slots.length) {
            slots = Arrays.copyOf(slots, count * 2);
            data = Arrays.copyOf(data, data.length * 2);
        }
        slots[count] = Light.slot(y, sky ? 1 : 0);
        System.arraycopy(half, 0, data, count++ * Light.BYTES, Light.BYTES);
    }

    int size() {
        return 64 + count * Light.BYTES;
    }
}
