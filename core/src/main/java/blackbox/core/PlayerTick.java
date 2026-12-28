package blackbox.core;

/** The local player at the end of one tick. One instance is reused by the game thread. */
public final class PlayerTick {
    public long tick;
    public int frame;
    public double x, y, z, vx, vy, vz, feetY;
    /** Movement asked from Entity.move this tick, summed; what came out is the change of x, y, z. */
    public double askX, askY, askZ;
    public float yaw, pitch, fall, forward, sideways;
    public int hp, air, fire, slot, item, dimension;
    public boolean ground, wet, ladder, jump, sneak, hitWall, riding;

    void write(Buf b) {
        b.begin(Format.PLAYER);
        b.i64(tick);
        b.i32(frame);
        for (double d : new double[]{x, y, z, vx, vy, vz, feetY, askX, askY, askZ}) b.f64(d);
        for (float f : new float[]{yaw, pitch, fall, forward, sideways}) b.f32(f);
        for (int i : new int[]{hp, air, fire, slot, item, dimension}) b.i32(i);
        b.u8((ground ? 1 : 0) | (wet ? 2 : 0) | (ladder ? 4 : 0) | (jump ? 8 : 0) | (sneak ? 16 : 0)
                | (hitWall ? 32 : 0) | (riding ? 64 : 0));
        b.end();
    }

    static PlayerTick read(Buf.In in) {
        PlayerTick p = new PlayerTick();
        p.tick = in.i64();
        p.frame = in.i32();
        p.x = in.f64();
        p.y = in.f64();
        p.z = in.f64();
        p.vx = in.f64();
        p.vy = in.f64();
        p.vz = in.f64();
        p.feetY = in.f64();
        p.askX = in.f64();
        p.askY = in.f64();
        p.askZ = in.f64();
        p.yaw = in.f32();
        p.pitch = in.f32();
        p.fall = in.f32();
        p.forward = in.f32();
        p.sideways = in.f32();
        p.hp = in.i32();
        p.air = in.i32();
        p.fire = in.i32();
        p.slot = in.i32();
        p.item = in.i32();
        p.dimension = in.i32();
        int flags = in.u8();
        p.ground = (flags & 1) != 0;
        p.wet = (flags & 2) != 0;
        p.ladder = (flags & 4) != 0;
        p.jump = (flags & 8) != 0;
        p.sneak = (flags & 16) != 0;
        p.hitWall = (flags & 32) != 0;
        p.riding = (flags & 64) != 0;
        return p;
    }

    public static final String[] FIELDS = {"x", "y", "z", "vx", "vy", "vz", "feetY", "askX", "askY", "askZ", "yaw", "pitch",
            "fall", "forward", "sideways", "hp", "air", "fire", "slot", "item", "dimension", "ground", "wet", "ladder",
            "jump", "sneak", "hitWall", "riding", "frame"};

    /** Value by name, or null when there is no such field. */
    public Object get(String field) {
        switch (field) {
            case "x": return x;
            case "y": return y;
            case "z": return z;
            case "vx": return vx;
            case "vy": return vy;
            case "vz": return vz;
            case "feetY": return feetY;
            case "askX": return askX;
            case "askY": return askY;
            case "askZ": return askZ;
            case "yaw": return yaw;
            case "pitch": return pitch;
            case "fall": return fall;
            case "forward": return forward;
            case "sideways": return sideways;
            case "hp": return hp;
            case "air": return air;
            case "fire": return fire;
            case "slot": return slot;
            case "item": return item;
            case "dimension": return dimension;
            case "ground": return ground;
            case "wet": return wet;
            case "ladder": return ladder;
            case "jump": return jump;
            case "sneak": return sneak;
            case "hitWall": return hitWall;
            case "riding": return riding;
            case "frame": return frame;
            default: return null;
        }
    }
}
