package blackbox.mod;

/** On every chunk: whether the recording follows it. */
public interface Followed {
    int blackbox$place();

    /** Where it is in the list of {@link Chunks}, or -1: not followed. */
    void blackbox$place(int place);

    /** Grows every time that some chunk begins to be followed. */
    long blackbox$since();

    void blackbox$since(long since);

    /** Who has written light and where, since somebody looked; see {@link Lights}. */
    byte[] blackbox$marks();
}
