package blackbox.core;

/**
 * One entity at the end of one tick, the player excepted: of the player there is {@link PlayerLook}. There is a row when
 * something has changed since the last one, and a last row when it is gone. No row means that nothing changed.
 */
public final class EntityTick {
    public long tick;
    public int id;
    /** zombie#812, the same name as in the events. */
    public String who;
    /** As the game has them, to the bit. For most y is the feet, for items, arrows, TNT and falling blocks it is not. */
    public double x, y, z;
    /** Rounded to float. */
    public float vx, vy, vz;
    public float yaw, pitch, fall;
    /** -1 for what has no health, as an arrow. */
    public int hp, fire;
    public boolean ground, wet, riding;
    /** Where the body is turned: yaw is the head. */
    public float body;
    /** How far the arm is in its swing, 0 to 1. */
    public float swing;
    /** Ticks: red from a hit, for boats and minecarts the wobble; falling over dead. */
    public int hurt, death;
    /** The creeper: how far it has swollen, it explodes at 30. TNT: ticks left. */
    public int fuse;
    /** Things on the ground: the tick at which their age was 0. They are gone at 6000. */
    public long born;
    /** The number of the entity it rides on, or -1. */
    public int vehicle = -1;
    /** What else is seen of it: "item=minecraft:stone*3", "size=4". Null when there is nothing to say, or in an old file. */
    public String look;
    /** The last row: it died, or went out of reach, and is not there at the end of this tick. The rest is how it was. */
    public boolean gone;
    int kind;

    void copy(EntityTick from) {
        tick = from.tick;
        id = from.id;
        who = from.who;
        x = from.x;
        y = from.y;
        z = from.z;
        vx = from.vx;
        vy = from.vy;
        vz = from.vz;
        yaw = from.yaw;
        pitch = from.pitch;
        fall = from.fall;
        hp = from.hp;
        fire = from.fire;
        ground = from.ground;
        wet = from.wet;
        riding = from.riding;
        body = from.body;
        swing = from.swing;
        hurt = from.hurt;
        death = from.death;
        fuse = from.fuse;
        born = from.born;
        vehicle = from.vehicle;
        look = from.look;
        kind = from.kind;
    }

    private int flags() {
        return (ground ? 1 : 0) | (wet ? 2 : 0) | (riding ? 4 : 0);
    }

    private void flags(int flags) {
        ground = (flags & 1) != 0;
        wet = (flags & 2) != 0;
        riding = (flags & 4) != 0;
    }

    // ---- bytes: number, mask of what is here, then only that. A row that is not whole says how old its base is.

    /** Everything that is not nothing is here. */
    static final int WHOLE = 1 << 12;
    /**
     * What follows from the way it has gone since the row before, and is left out then: speed is the way times what the
     * ground or the air leaves of it, or what the air leaves of a fall. A quarter of all bytes of a crowd.
     */
    private static final int SLID = 1 << 13, GLIDED = 1 << 14, FELL = 1 << 15, DEEPER = 1 << 16;
    private static final double GROUND = 0.6F * 0.91F, AIR = 0.91F, FALLING = 0.98F;
    private static final int BODY = 1 << 17, SWING = 1 << 18, HURT = 1 << 19, FUSE = 1 << 20, BORN = 1 << 21, VEHICLE = 1 << 22, LOOK = 1 << 23;
    private static final EntityTick NOTHING = new EntityTick();

    /** What differs from the base, bit by bit, so that even the last digit of a double counts. */
    public int mask(EntityTick base) {
        return (bits(x) != bits(base.x) ? 1 : 0) | (bits(y) != bits(base.y) ? 2 : 0) | (bits(z) != bits(base.z) ? 4 : 0)
                | (bits(vx) != bits(base.vx) ? 8 : 0) | (bits(vy) != bits(base.vy) ? 16 : 0) | (bits(vz) != bits(base.vz) ? 32 : 0)
                | (bits(yaw) != bits(base.yaw) ? 64 : 0) | (bits(pitch) != bits(base.pitch) ? 128 : 0) | (bits(fall) != bits(base.fall) ? 256 : 0)
                | (hp != base.hp ? 512 : 0) | (fire != base.fire ? 1024 : 0) | (flags() != base.flags() ? 2048 : 0)
                | (bits(body) != bits(base.body) ? BODY : 0) | (bits(swing) != bits(base.swing) ? SWING : 0) | (hurt != base.hurt || death != base.death ? HURT : 0)
                | (fuse != base.fuse ? FUSE : 0) | (born != base.born ? BORN : 0) | (vehicle != base.vehicle ? VEHICLE : 0)
                | (look == base.look || look != null && look.equals(base.look) ? 0 : LOOK);
    }

    private static long bits(double d) {
        return Double.doubleToRawLongBits(d);
    }

    private static int bits(float f) {
        return Float.floatToRawIntBits(f);
    }

    void writeWhole(Buf b, int kind) {
        write(b, kind, 0, 0, 0, 0, mask(NOTHING) | WHOLE);
    }

    /** The rest is of the row before, for one that is not whole. */
    private void write(Buf b, int kind, double x0, double y0, double z0, long tick0, int mask) {
        b.varint(id);
        b.varint(mask);
        b.varint((mask & WHOLE) != 0 ? kind : (int) (tick - tick0));
        if ((mask & 1) != 0) b.xor(bits(x) ^ bits(x0));
        if ((mask & 2) != 0) b.xor(bits(y) ^ bits(y0));
        if ((mask & 4) != 0) b.xor(bits(z) ^ bits(z0));
        if ((mask & 8) != 0) b.f32(vx);
        if ((mask & 16) != 0) b.f32(vy);
        if ((mask & 32) != 0) b.f32(vz);
        if ((mask & 64) != 0) b.f32(yaw);
        if ((mask & 128) != 0) b.f32(pitch);
        if ((mask & 256) != 0) b.f32(fall);
        if ((mask & 512) != 0) b.varint(hp + 1);
        if ((mask & 1024) != 0) b.i32(fire);
        if ((mask & 2048) != 0) b.u8(flags());
        if ((mask & BODY) != 0) b.f32(body);
        if ((mask & SWING) != 0) b.f32(swing);
        if ((mask & HURT) != 0) {
            b.zigzag(hurt);
            b.zigzag(death);
        }
        if ((mask & FUSE) != 0) b.zigzag(fuse);
        if ((mask & BORN) != 0) b.zigzag(born);
        if ((mask & VEHICLE) != 0) b.varint(vehicle + 1);
        if ((mask & LOOK) != 0) b.str(look == null ? "" : look);
    }

    /**
     * One row. Null when its base is not here: then it was read, but means nothing.
     *
     * @param names may be null, then nobody gets a name
     */
    static EntityTick read(Buf.In in, long tick, java.util.List<String> names, java.util.Map<Integer, EntityTick> last) {
        int id = in.varint(), mask = in.varint();
        EntityTick row = new EntityTick(), from = NOTHING;
        boolean known = true;
        if ((mask & WHOLE) != 0) {
            row.kind = in.varint();
            if (names != null) row.who = (row.kind < names.size() ? names.get(row.kind) : "?" + row.kind) + "#" + id;
        } else {
            long base = tick - in.varint();
            EntityTick before = last.get(id);
            known = before != null && before.tick == base;
            if (known) row.copy(from = before);
        }
        row.id = id;
        row.tick = tick;
        if ((mask & 1) != 0) row.x = Double.longBitsToDouble(bits(row.x) ^ in.xor());
        if ((mask & 2) != 0) row.y = Double.longBitsToDouble(bits(row.y) ^ in.xor());
        if ((mask & 4) != 0) row.z = Double.longBitsToDouble(bits(row.z) ^ in.xor());
        if ((mask & 8) != 0) row.vx = in.f32();
        if ((mask & 16) != 0) row.vy = in.f32();
        if ((mask & 32) != 0) row.vz = in.f32();
        if ((mask & 64) != 0) row.yaw = in.f32();
        if ((mask & 128) != 0) row.pitch = in.f32();
        if ((mask & 256) != 0) row.fall = in.f32();
        if ((mask & 512) != 0) row.hp = in.varint() - 1;
        if ((mask & 1024) != 0) row.fire = in.i32();
        if ((mask & 2048) != 0) row.flags(in.u8());
        if ((mask & (SLID | GLIDED)) != 0) {
            row.vx = (float) ((row.x - from.x) * ((mask & SLID) != 0 ? GROUND : AIR));
            row.vz = (float) ((row.z - from.z) * ((mask & SLID) != 0 ? GROUND : AIR));
        }
        if ((mask & FELL) != 0) row.vy = (float) ((row.y - from.y) * FALLING);
        if ((mask & DEEPER) != 0) row.fall = (float) (from.fall - (row.y - from.y));
        if ((mask & BODY) != 0) row.body = in.f32();
        if ((mask & SWING) != 0) row.swing = in.f32();
        if ((mask & HURT) != 0) {
            row.hurt = (int) in.zigzag();
            row.death = (int) in.zigzag();
        }
        if ((mask & FUSE) != 0) row.fuse = (int) in.zigzag();
        if ((mask & BORN) != 0) row.born = in.zigzag();
        if ((mask & VEHICLE) != 0) row.vehicle = in.varint() - 1;
        if ((mask & LOOK) != 0) {
            String look = in.str();
            row.look = look.isEmpty() ? null : look;
        }
        return known ? row : null;
    }

    /** Lives on the entity itself: where in {@link Lasts} there is what was last written about it. */
    public static class Track {
        int slot;
        /** Rows written since then can be read without the ones before; see {@link Recorder#entity}. */
        int epoch = -1;
        /** The tick at which it was last there, and whether it is in the list of those that are. */
        long seen;
        boolean listed;
    }

    /**
     * What was last written about everybody, side by side: hundreds of them are compared in every tick, and most of the
     * price is waiting for the memory.
     */
    static final class Lasts {
        private static final int INTS = 16;
        private double[] places = new double[3 * 64];
        private int[] ints = new int[INTS * 64];
        private long[] born = new long[64];
        long[] tick = new long[64];
        int[] id = new int[64];
        private String[] look = new String[64];

        void room(int slots) {
            if (slots <= tick.length) return;
            int more = tick.length * 2;
            places = java.util.Arrays.copyOf(places, 3 * more);
            ints = java.util.Arrays.copyOf(ints, INTS * more);
            born = java.util.Arrays.copyOf(born, more);
            tick = java.util.Arrays.copyOf(tick, more);
            id = java.util.Arrays.copyOf(id, more);
            look = java.util.Arrays.copyOf(look, more);
        }

        /** What differs from the last row, the same as {@link EntityTick#mask}. */
        int mask(EntityTick e, int slot) {
            double[] p = places;
            int[] n = ints;
            int a = slot * 3, i = slot * INTS;
            String was = look[slot];
            int mask = (bits(e.x) != bits(p[a]) ? 1 : 0) | (bits(e.y) != bits(p[a + 1]) ? 2 : 0) | (bits(e.z) != bits(p[a + 2]) ? 4 : 0)
                    | (bits(e.vx) != n[i] ? 8 : 0) | (bits(e.vy) != n[i + 1] ? 16 : 0) | (bits(e.vz) != n[i + 2] ? 32 : 0)
                    | (bits(e.yaw) != n[i + 3] ? 64 : 0) | (bits(e.pitch) != n[i + 4] ? 128 : 0) | (bits(e.fall) != n[i + 5] ? 256 : 0)
                    | (e.hp != n[i + 6] ? 512 : 0) | (e.fire != n[i + 7] ? 1024 : 0) | (e.flags() != n[i + 8] ? 2048 : 0)
                    | (bits(e.body) != n[i + 9] ? BODY : 0) | (bits(e.swing) != n[i + 10] ? SWING : 0) | (e.hurt != n[i + 11] || e.death != n[i + 12] ? HURT : 0)
                    | (e.fuse != n[i + 13] ? FUSE : 0) | (e.born != born[slot] ? BORN : 0) | (e.vehicle != n[i + 14] ? VEHICLE : 0)
                    | (e.look == was || e.look != null && e.look.equals(was) ? 0 : LOOK);
            if ((mask & (1 | 4)) != 0 && (mask & (8 | 32)) != 0) {
                double dx = e.x - p[a], dz = e.z - p[a + 2];
                if (bits((float) (dx * GROUND)) == bits(e.vx) && bits((float) (dz * GROUND)) == bits(e.vz)) mask = mask & ~(8 | 32) | SLID;
                else if (bits((float) (dx * AIR)) == bits(e.vx) && bits((float) (dz * AIR)) == bits(e.vz)) mask = mask & ~(8 | 32) | GLIDED;
            }
            if ((mask & 2) != 0) {
                double dy = e.y - p[a + 1];
                if ((mask & 16) != 0 && bits((float) (dy * FALLING)) == bits(e.vy)) mask = mask & ~16 | FELL;
                if ((mask & 256) != 0 && bits((float) (Float.intBitsToFloat(n[i + 5]) - dy)) == bits(e.fall)) mask = mask & ~256 | DEEPER;
            }
            return mask;
        }

        void put(EntityTick e, int slot) {
            double[] p = places;
            int[] n = ints;
            int a = slot * 3, i = slot * INTS;
            p[a] = e.x;
            p[a + 1] = e.y;
            p[a + 2] = e.z;
            n[i] = bits(e.vx);
            n[i + 1] = bits(e.vy);
            n[i + 2] = bits(e.vz);
            n[i + 3] = bits(e.yaw);
            n[i + 4] = bits(e.pitch);
            n[i + 5] = bits(e.fall);
            n[i + 6] = e.hp;
            n[i + 7] = e.fire;
            n[i + 8] = e.flags();
            n[i + 9] = bits(e.body);
            n[i + 10] = bits(e.swing);
            n[i + 11] = e.hurt;
            n[i + 12] = e.death;
            n[i + 13] = e.fuse;
            n[i + 14] = e.vehicle;
            born[slot] = e.born;
            look[slot] = e.look;
            tick[slot] = e.tick;
            id[slot] = e.id;
        }

        void write(Buf b, EntityTick e, int kind, int slot, int mask) {
            int a = slot * 3;
            e.write(b, kind, places[a], places[a + 1], places[a + 2], tick[slot], mask);
        }

        /** The last one takes the place of one that is gone. */
        void move(int from, int to) {
            System.arraycopy(places, from * 3, places, to * 3, 3);
            System.arraycopy(ints, from * INTS, ints, to * INTS, INTS);
            born[to] = born[from];
            tick[to] = tick[from];
            id[to] = id[from];
            look[to] = look[from];
        }

        void forget(int slot) {
            look[slot] = null;
        }
    }
}
