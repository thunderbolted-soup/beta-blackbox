package blackbox.core;

/** One rendered frame: how much game time it covered. */
public final class FrameTick {
    public int frame, ticks;
    public long nanos;
    public float partial;
    public boolean active;
    public String screen;
}
