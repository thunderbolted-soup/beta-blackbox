package blackbox.core;

import java.util.Locale;

/** Why an event happened: one edge of the causal graph, see docs/adr/0013. */
public final class Link {
    /** Order is part of the file format. */
    public enum Kind { CALL, LATER, STATE, INPUT }

    public final Kind kind;
    /** The number of the cause. Below zero: there was one, but its level was off, see {@link #off}. */
    public final long event;
    /** The value that was read, for STATE; otherwise null. */
    public final String field;

    public Link(Kind kind, long event, String field) {
        this.kind = kind;
        this.event = event;
        this.field = field;
    }

    private static final int STEP = 8; // more than there are levels

    /**
     * Stands for an event that was not made because nobody wanted its level. Goes wherever a number goes, and the chain
     * of causes then says why it ends there.
     */
    public static long off(Category category, Level level) {
        return -(category.ordinal() * STEP + level.ordinal() + 1);
    }

    /** "ai DEBUG" for what {@link #off} made, or null for the number of an event. */
    public String off() {
        if (event >= 0) return null;
        long n = -event - 1;
        Category[] all = Category.values();
        return (n / STEP < all.length ? all[(int) (n / STEP)].id : "?" + n / STEP) + " " + Level.values()[(int) (n % STEP) % Level.values().length];
    }

    @Override
    public String toString() {
        String e = event < 0 ? "off(" + off().replace(' ', ',') + ")" : "e" + event;
        return kind == Kind.CALL ? e : kind.name().toLowerCase(Locale.ROOT) + ":" + (field == null ? "" : field + ":") + e;
    }
}
