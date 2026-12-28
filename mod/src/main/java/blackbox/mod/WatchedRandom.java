package blackbox.mod;

import java.util.Random;

/** The same numbers as the plain one would give, but it notices who asks. */
public final class WatchedRandom extends Random {
    /** World.random, the one that no other thread may touch. The agent of docs/adr/0040 knows it by this class. */
    public static final String WORLD = "world";

    private final String of;
    private final Random plain;

    public WatchedRandom(String of) {
        this(of, null);
    }

    private WatchedRandom(String of, Random plain) {
        this.of = of;
        this.plain = plain;
    }

    /** Stands before one that is there already and takes the numbers from it: whoever has given it a seed still leads it. */
    public static Random before(Random plain, String of) {
        return new WatchedRandom(of, plain);
    }

    @Override
    protected int next(int bits) {
        if (of == WORLD) Guard.random();
        int value = plain == null ? super.next(bits) : plain.nextInt() >>> 32 - bits; // the upper bits of the same number
        Mechanics.drawn(of, value);
        return value;
    }

    @Override
    public synchronized void setSeed(long seed) {
        super.setSeed(seed); // forgets the second half of a Gaussian pair too
        if (plain != null) plain.setSeed(seed);
    }
}
