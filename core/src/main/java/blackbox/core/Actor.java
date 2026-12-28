package blackbox.core;

/**
 * Somebody of a recording at the end of a tick, for whoever draws them: the row that holds there and the one of the tick
 * before, and what the game works out from the movement and the recording does not have: steps, wings, wobbling. It is
 * worked out tick by tick by the rules of the game, so a tick looks the same from wherever one comes to it.
 */
public final class Actor implements Cloneable {
    private static final int CHICKEN = 1, SQUID = 2, SLIME = 3, GHAST = 4, ARROW = 5, SHAKEN = 6;

    public final int id;
    /** zombie#812, and zombie. */
    public final String who, kind;
    /** The same one when nothing has changed in this tick. */
    public EntityTick was, now;
    /** In ticks, from when the recording first has them. */
    public int age;
    /** How wide the steps are, 0 to 1, in this tick and the one before, and how far one has walked. */
    public float legs, legsWas, step;
    /** The wings of a chicken, the arms of a squid, a slime that is flat or tall, a ghast before it shoots, an arrow that has just hit, how strongly a boat wobbles. */
    public float wave, waveWas;
    /** How far the wings are out; how a squid lies. */
    public float spread, spreadWas;
    /** To which side a boat wobbles, 1 or -1. */
    public int side = 1;
    private float speed;
    private final int sort;

    Actor(EntityTick first) {
        id = first.id;
        who = first.who;
        kind = who.substring(0, who.indexOf('#') < 0 ? who.length() : who.indexOf('#'));
        was = now = first;
        sort = kind.equals("chicken") ? CHICKEN : kind.equals("squid") ? SQUID : kind.equals("slime") ? SLIME : kind.equals("ghast") ? GHAST
                : kind.equals("arrow") ? ARROW : kind.equals("boat") || kind.equals("minecart") ? SHAKEN : 0;
        if (sort == CHICKEN) speed = 1;
        if (sort == SQUID) speed = (id * 0.618034F % 1) * 6.28F; // they do not all row together
    }

    Actor copy() {
        try {
            return (Actor) clone();
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }

    /** One tick further. @param row what is new in it, or null */
    void tick(EntityTick row) {
        was = now;
        if (row != null) now = row;
        age++;
        if (now.hp >= 0) walk();
        waveWas = wave;
        spreadWas = spread;
        switch (sort) {
            case CHICKEN:
                spread = Math.max(0, Math.min(1, spread + (now.ground ? -0.3F : 1.2F)));
                speed = (now.ground ? speed : Math.max(1, speed)) * 0.9F;
                wave += speed * 2;
                break;
            case SQUID:
                squid();
                break;
            case SLIME:
                if (now.ground && !was.ground) wave = -0.5F;
                if (!now.ground && was.ground && now.vy > 0) wave = 1;
                wave *= 0.6F;
                break;
            case GHAST: // it glows while it counts from 11 to 20
                boolean glows = has(now, "charging");
                if (glows) wave = has(was, "charging") ? Math.min(20, wave + 1) : 11;
                else wave = wave > 0 && wave < 19 ? wave - 1 : 0;
                break;
            case ARROW:
                wave = has(now, "stuck") && !has(was, "stuck") ? 7 : Math.max(0, wave - 1);
                break;
            case SHAKEN: // a hit of one heart adds this much, of a stronger one more: that is not recorded
                wave = Math.max(0, wave - 1);
                if (now.hurt > was.hurt) {
                    wave += 10;
                    side = -side;
                }
                break;
            default:
        }
    }

    private void walk() {
        legsWas = legs;
        if (now == was && legs < 0.001F) {
            legs = 0;
            return;
        }
        double dx = now.x - was.x, dz = now.z - was.z, far = now.riding ? 0 : Math.sqrt(dx * dx + dz * dz);
        if (far > 4) far = 0; // put somewhere else, not walked there
        if (now.hurt > was.hurt && now.hurt < 10) legs = 1.5F; // hit before it moved
        legs += ((float) Math.min(1, far * 4) - legs) * 0.4F;
        step += legs;
        if (now.hurt == 10 && was.hurt < 10) legs = 1.5F; // and after
    }

    private void squid() {
        speed += 0.13F;
        if (speed > 6.2831855F) speed -= 6.2831855F;
        double flat = Math.sqrt(now.vx * now.vx + now.vz * now.vz);
        if (now.wet) {
            float part = speed / 3.1415927F;
            wave = part < 1 ? (float) (Math.sin(part * part * Math.PI) * Math.PI * 0.25) : 0;
            spread += ((float) -Math.toDegrees(Math.atan2(flat, now.vy)) - spread) * 0.1F;
        } else {
            wave = (float) (Math.abs(Math.sin(speed)) * Math.PI * 0.25);
            spread += (-90 - spread) * 0.02F;
        }
    }

    private static boolean has(EntityTick row, String word) {
        return row.look != null && row.look.contains(word);
    }
}
