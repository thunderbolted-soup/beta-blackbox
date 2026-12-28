package blackbox.core;

/** One block that changed. Null in was: the chunk was not followed before. */
public final class BlockChange {
    public long tick;
    public int x, y, z;
    public String was, now;
    /** player, explosion, scheduled_tick, random_tick, the kind of an entity, decorated, silent, other. */
    public String how;
    /** The event behind it, or null. */
    public Long event;
}
