package blackbox.mod;

import blackbox.core.Category;

import java.util.Arrays;

/**
 * What recording costs right now and which category costs most, over the last ten seconds. A hook is counted for the
 * category of the last event it wrote; one that wrote none only keeps track of causes.
 */
public final class Cost {
    private static final int TICKS = 200;

    private static final long[] NANOS = new long[Category.values().length], ALL = new long[NANOS.length], LAST = new long[NANOS.length];
    private static long allTicks;
    private static Category about;
    private static long all;
    private static int ticks;

    private static double shownAll = -1, shownMost;
    private static Category most;

    private Cost() {
    }

    static void about(String category) {
        about = Category.of(category);
    }

    /** Microseconds of one tick for every category, since the game started. */
    static String inAll() {
        long[] sum = new long[ALL.length];
        for (int i = 0; i < sum.length; i++) sum[i] = ALL[i] + NANOS[i];
        return micros(sum, allTicks + ticks) + "; in ten seconds near the end, " + String.format(java.util.Locale.ROOT, "%.1f in all: ", shownAll * 1000) + micros(LAST, TICKS);
    }

    private static String micros(long[] nanos, long ticks) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < nanos.length; i++) {
            double micros = nanos[i] / 1e3 / Math.max(1, ticks);
            if (micros >= 0.05) s.append(s.length() == 0 ? "" : ", ").append(Category.values()[i].id).append(String.format(java.util.Locale.ROOT, " %.1f", micros));
        }
        return s.toString();
    }

    /** The end of a hook. */
    static void add(long nanos) {
        NANOS[(about == null ? Category.CAUSE : about).ordinal()] += nanos;
        about = null;
    }

    /** For work at the end of a tick, which is no hook: from this moment until now it was for this category. */
    static long part(String category, long since) {
        long now = System.nanoTime();
        about(category);
        add(now - since);
        return now;
    }

    static void tick(long nanos) {
        all += nanos;
        if (++ticks < TICKS) return;
        int best = 0;
        for (int i = 1; i < NANOS.length; i++) if (NANOS[i] > NANOS[best]) best = i;
        most = Category.values()[best];
        shownMost = NANOS[best] / 1e6 / ticks;
        shownAll = all / 1e6 / ticks;
        for (int i = 0; i < NANOS.length; i++) ALL[i] += NANOS[i];
        System.arraycopy(NANOS, 0, LAST, 0, NANOS.length);
        allTicks += ticks;
        Arrays.fill(NANOS, 0);
        all = ticks = 0;
    }

    /** Milliseconds of the game thread in one tick, or -1 when it has not been counted yet. */
    public static double perTick() {
        return shownAll;
    }

    public static Category most() {
        return most;
    }

    public static double mostPerTick() {
        return shownMost;
    }
}
