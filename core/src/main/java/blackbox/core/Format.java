package blackbox.core;

/** Numbers shared by the writer and the reader of .bbx. See docs/adr/0004-format.md. */
final class Format {
    static final int MAGIC = 0x42425831; // BBX1
    /** 8: chunks, light and what the writer finds different take less room. 7: light, hour, weather and seed. 2: events carry causal links. 3: levels; links left out are marked, causes and links may come later. 4: rows of entities. 5: the world. 6: what entities look like, and their end. */
    static final int VERSION = 8;
    /**
     * LINKS: the state links of an event written without them. LATE: an event that turned out to matter after all.
     * ENTITIES: one tick of {@link EntityTick}. GONE: numbers of those that are not there any more. EVERYBODY: all that
     * are there, whole, each behind how long ago it last changed; nobody else is.
     */
    static final int NAMES = 1, FRAME = 2, PLAYER = 3, EVENT = 4, LINKS = 5, LATE = 6, ENTITIES = 7, GONE = 14, EVERYBODY = 15;
    /** Of the world too: what is in a chest or on a sign, {@link Tile}. */
    static final int TILE = 16;
    /** Of the world too: {@link Light} of a chunk, only the halves of sections that are different; and {@link SkyTick}. */
    static final int LIGHT = 17, SKY = 18;
    /**
     * Of the world too. DIFFERENT: blocks of one chunk that the writer has found different from what it knew, by column:
     * [tick][x][z][how][count][how far each is from the one before][what it is now]. PACKED: a BODY with the way it is
     * packed behind its size.
     */
    static final int DIFFERENT = 19, PACKED = 20;
    /**
     * The world, docs/adr/0016: these are played in the order they were written. BODY: what a chunk is made of, under its
     * fingerprint. CHUNK: from this tick on the chunk is this body. BLOCKS: what changed in a tick. FORGET: the chunk is
     * not followed any more. WORLD: another world, or a new beginning; nothing is known of it yet but its seed. BASE: first in the file
     * that holds the world as it was before the oldest segment, with the number of that segment.
     */
    static final int BODY = 8, CHUNK = 9, BLOCKS = 10, FORGET = 11, WORLD = 12, BASE = 13;
    /** {@link DrawnFrame}. Not of the world, whatever its number is; an older reader passes it by. */
    static final int DRAWN = 21;
    /** Added to the type between the two threads only: not for the disk, but for the last minute in memory. */
    static final int MEMORY = 0x40;
    /** Added to the level of an event whose state links are not with it. */
    static final int NO_STATES = 0x80;

    private Format() {
    }
}
