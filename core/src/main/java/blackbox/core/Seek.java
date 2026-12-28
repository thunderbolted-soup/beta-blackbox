package blackbox.core;

/**
 * Everything a recording has, at any of its ticks: the world, who was in it, the hour, the player. Goes there and back;
 * a tick is the same from wherever one comes to it. The viewer and bbx both stand on this. One thread at a time.
 */
public final class Seek {
    private final Recording recording;
    private final boolean watched;
    private Replay world;
    private Crowd crowd;
    private long tick, worldAt = Long.MIN_VALUE, crowdAt = Long.MIN_VALUE;

    private Seek(Recording recording, boolean watched) {
        this.recording = recording;
        this.watched = watched;
        tick = recording.firstTick();
    }

    /** Of a {@link Reel}: both are ready. */
    Seek(Recording recording, Replay world, Crowd crowd) {
        this(recording, true);
        this.world = world;
        this.crowd = crowd;
    }

    /** For questions: what nobody asks for is not worked out. Light changes when the recording says so. */
    public static Seek toAsk(Recording recording) {
        return new Seek(recording, false);
    }

    /** For eyes: all is made ready, and light changes with the block that changed it. */
    public static Seek toWatch(Recording recording) {
        Seek s = new Seek(recording, true);
        s.world();
        s.entities();
        return s;
    }

    /** Goes to the end of a tick. */
    public Seek at(long tick) {
        this.tick = tick;
        return this;
    }

    public long tick() {
        return tick;
    }

    /** Blocks, what is in them, light, dimension and seed. */
    public Replay world() {
        if (world == null) world = watched ? Replay.toWatch(recording) : new Replay(recording);
        if (worldAt != tick) world.to(tick);
        worldAt = tick;
        return world;
    }

    /** Everybody but the player. */
    public Crowd entities() {
        if (crowd == null) crowd = new Crowd(recording);
        if (crowdAt != tick) crowd.to(tick);
        crowdAt = tick;
        return crowd;
    }

    /** The hour and the weather, or null when they are not known. */
    public SkyTick sky() {
        return recording.skyAt(tick);
    }

    /** Null when this tick was lost. */
    public PlayerTick player() {
        int at = recording.rowAt(tick);
        return at < recording.players.size() && recording.players.get(at).tick == tick ? recording.players.get(at) : null;
    }

    /** What others see of the player, or null when it is not known. */
    public PlayerLook look() {
        return recording.lookAt(tick);
    }
}
