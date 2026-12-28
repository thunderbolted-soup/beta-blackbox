package blackbox.mod;

import blackbox.core.Event;
import blackbox.core.Level;
import net.minecraft.entity.TntEntity;
import net.minecraft.world.explosion.Explosion;

public final class Explosions {
    private static long current;
    /** The TNT that explodes, or exploded last: the game itself forgets it at once. */
    private static TntEntity bomb;

    private Explosions() {
    }

    /** The explosion that is throwing entities around right now, or 0. */
    static long current() {
        return current;
    }

    public static Object begin(Explosion x) {
        Causes.Open[] open = {null};
        Blackbox.observe(() -> {
            open[0] = Causes.open(new Event(Level.INFO, "world", "explosion", x.source == null ? "world" : Who.entity(x.source))
                    .with("at", Who.at(x.x, x.y, x.z)).with("power", x.power));
            Mobs.explodes(open[0].event, x.source);
            current = open[0].event.id;
            bomb = x.source == null && Causes.current() instanceof TntEntity t ? t : null;
            bombed(open[0].event);
        });
        return open[0];
    }

    /** For the game nobody is behind it. We know which it was, and who lit it. */
    static void bombed(Event e) {
        if (bomb == null) return;
        e.with("exploded", Who.entity(bomb));
        if (Life.of(bomb).litBy != null) e.with("litBy", Life.of(bomb).litBy);
    }

    /** Who is behind TNT that is lit in this moment, or null: redstone, fire. */
    static String lighter() {
        String who = BlockChanges.actor();
        return !"explosion".equals(who) ? who : bomb == null ? null : Who.entity(bomb);
    }

    static void forget() {
        bomb = null;
        current = 0;
    }

    /** Returns the number of the event for {@link Causes#event}: blocks fall apart in a separate call. */
    public static long end(Object begun, Explosion x) {
        current = 0;
        long[] id = {0};
        if (begun != null) Blackbox.observe(() -> {
            Causes.Open open = (Causes.Open) begun;
            open.event.with("blocks", x.damagedBlocks.size());
            id[0] = Causes.close(open);
        });
        return id[0];
    }
}
