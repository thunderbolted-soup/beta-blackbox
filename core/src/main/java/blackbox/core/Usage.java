package blackbox.core;

/** What the recordings take on the disk. Counted by the writer, replaced as a whole. */
public final class Usage {
    /** Moments that go when space runs out, and those that never do: marked ones and demos. */
    public int moments, kept;
    public long momentBytes, keptBytes;
    /** The black box itself. */
    public long boxBytes;
    /** When its oldest piece began, in milliseconds played, or -1 when it is empty. */
    long from = -1;
    /** File name of the newest moment or demo, or null. */
    public String newest;
    public boolean newestKept;

    Usage copy() {
        Usage u = new Usage();
        u.moments = moments;
        u.kept = kept;
        u.momentBytes = momentBytes;
        u.keptBytes = keptBytes;
        u.boxBytes = boxBytes;
        u.from = from;
        u.newest = newest;
        u.newestKept = newestKept;
        return u;
    }
}
