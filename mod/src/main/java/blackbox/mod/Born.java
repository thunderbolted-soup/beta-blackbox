package blackbox.mod;

/** Added to entities and to scheduled block ticks: the event that made them, or 0. Dies together with its owner. */
public interface Born {
    long blackbox$born();

    void blackbox$born(long event);
}
