package blackbox.core;

/** The light of a chunk is different from here on. Looked for once a second in what has been written to. */
public final class LightRow {
    public long tick;
    /** In chunks. */
    public int x, z;
    /** How many halves of sections are new: every section has the light of blocks and the light of the sky. */
    public int parts;
    /**
     * Who has written since the last look, joined by +: game, shineko, other_thread. loaded: the first time the chunk is
     * followed. unseen: nobody who could be seen. base: from before the recording.
     */
    public String writers;
}
