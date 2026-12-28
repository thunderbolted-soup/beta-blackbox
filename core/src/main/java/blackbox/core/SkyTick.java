package blackbox.core;

/** The hour and the weather. There is a row when they do not go on as the row before says; {@link Recording#skyAt} knows every tick. */
public final class SkyTick {
    public long tick;
    /** The world's time, 24000 to a day, and how much it grows in a tick. */
    public long time;
    public int step;
    /** 0 to 1: how much of the rain and of the storm there is. The game shows the storm times the rain. */
    public float rain, thunder;
    /** How much darker the night and the clouds make the light of the sky, 0 to 11. */
    public int darkness;
    /** Ticks left of a flash that lights up the sky. */
    public int flash;
    public int difficulty;

    /** From this tick on there is another world, and this is not true any more. */
    long until = Long.MAX_VALUE;

    boolean goesOnTo(SkyTick now) {
        return now.time == time + step * (now.tick - tick) && now.rain == rain && now.thunder == thunder && now.darkness == darkness
                && now.flash == flash && now.difficulty == difficulty;
    }

    SkyTick at(long tick) {
        SkyTick s = new SkyTick();
        s.tick = tick;
        s.time = time + step * (tick - this.tick);
        s.step = step;
        s.rain = rain;
        s.thunder = thunder;
        s.darkness = darkness;
        s.flash = flash;
        s.difficulty = difficulty;
        return s;
    }

    void write(Buf b) {
        b.begin(Format.SKY);
        b.i64(tick);
        b.zigzag(time);
        b.zigzag(step);
        b.f32(rain);
        b.f32(thunder);
        b.zigzag(darkness);
        b.zigzag(flash);
        b.zigzag(difficulty);
        b.end();
    }

    /** From behind the tick. */
    static SkyTick read(Buf.In in, long tick) {
        SkyTick s = new SkyTick();
        s.tick = tick;
        s.time = in.zigzag();
        s.step = (int) in.zigzag();
        s.rain = in.f32();
        s.thunder = in.f32();
        s.darkness = (int) in.zigzag();
        s.flash = (int) in.zigzag();
        s.difficulty = (int) in.zigzag();
        return s;
    }
}
