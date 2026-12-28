package blackbox.core;

/** What others see of the player, where it differs from the tick before. The rest is in {@link PlayerTick}. */
public final class PlayerLook {
    public long tick;
    public String who;
    /** "hand=minecraft:stone*3 head=minecraft:iron_helmet:5*1 sleeping". Null when there is nothing in it. */
    public String look;
    /** As in {@link EntityTick}. */
    public float body, swing;
    public int hurt, death, vehicle;

    PlayerLook(EntityTick t) {
        tick = t.tick;
        who = t.who;
        look = t.look;
        body = t.body;
        swing = t.swing;
        hurt = t.hurt;
        death = t.death;
        vehicle = t.vehicle;
    }
}
