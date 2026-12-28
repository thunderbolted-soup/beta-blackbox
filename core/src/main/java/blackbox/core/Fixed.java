package blackbox.core;

import java.util.Locale;

/** Numbers with so many digits after the point, as "%.3f" makes them, but thirty times faster: every event has a few. */
public final class Fixed {
    private static final long[] POWER = {1, 10, 100, 1_000, 10_000};

    private Fixed() {
    }

    /** At most four digits. */
    public static StringBuilder append(StringBuilder s, double v, int digits) {
        double all = Math.abs(v) * POWER[digits];
        if (!(all < 1e15)) return s.append(String.format(Locale.ROOT, "%." + digits + "f", v)); // also what is no number
        long n = (long) (all + 0.5), whole = n / POWER[digits], rest = n % POWER[digits];
        if (v < 0 || v == 0 && 1 / v < 0) s.append('-');
        s.append(whole);
        if (digits == 0) return s;
        s.append('.');
        for (int d = digits - 1; d > 0 && rest < POWER[d]; d--) s.append('0');
        return s.append(rest);
    }
}
