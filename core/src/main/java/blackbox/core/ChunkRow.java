package blackbox.core;

/** The recording began to follow a chunk, copied it again, or let go of it. x and z count chunks. */
public final class ChunkRow {
    public long tick;
    public int x, z;
    /** base: known from before the first segment. new, decorated, silent: copied, and why. forgotten. */
    public String what;
}
