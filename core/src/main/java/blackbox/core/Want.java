package blackbox.core;

/**
 * What somebody wants of a recording. All of an hour does not fit into memory: it has twenty million rows of entities and a
 * hundred million changed blocks. Events, the player and the sky are always read whole.
 */
public final class Want {
    public static final Want ALL = new Want(true, true, true, Long.MIN_VALUE, Long.MAX_VALUE, null);

    /** Frames; rows of entities and of blocks; the world. */
    final boolean frames, rows, world;
    /** Rows of these ticks only, and nothing of the world after them. */
    final long from, to;
    /** Changes of this block only, or null. */
    final int[] place;

    private Want(boolean frames, boolean rows, boolean world, long from, long to, int[] place) {
        this.frames = frames;
        this.rows = rows;
        this.world = world;
        this.from = from;
        this.to = to;
        this.place = place;
    }

    /** What happened, without entities, blocks and the world. */
    public static Want events(boolean frames) {
        return new Want(frames, false, false, Long.MIN_VALUE, Long.MAX_VALUE, null);
    }

    /** Everything of these ticks, and what has been so since before them. */
    public static Want ticks(long from, long to) {
        return new Want(true, true, true, from, to, null);
    }

    /** The world and what became of one block. */
    public static Want place(int x, int y, int z) {
        return new Want(false, false, true, Long.MIN_VALUE, Long.MAX_VALUE, new int[]{x, y, z});
    }

    /** Only how many rows there are. */
    public static Want count() {
        return new Want(false, false, true, Long.MIN_VALUE, Long.MAX_VALUE, null);
    }

    boolean tick(long tick) {
        return tick >= from && tick <= to;
    }

    boolean change(long tick, int x, int y, int z) {
        return place != null ? place[0] == x && place[1] == y && place[2] == z : rows && tick(tick);
    }
}
