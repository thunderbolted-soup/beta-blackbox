package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.EntityTick;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Recorder;
import blackbox.mod.mixin.EntityAccess;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MobEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.world.World;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Walks over all entities once, at the end of the tick. */
final class Herd {
    private static final int COUNT_EVERY = 20;
    /** Blocks from the player: as far as the chunks that are followed. The game itself forgets nobody until the world is left. */
    private static final double NEAR = 20 * 16;
    private static final EntityTick ROW = new EntityTick(), LOOK = new EntityTick();
    private static World met;

    private Herd() {
    }

    /** The world is closed: do not hold it. */
    static void forget() {
        met = null;
        Mobs.endTick();
    }

    static void endTick(World world) {
        List<?> all = world.entities;
        boolean first = met != world;
        met = world;
        Recorder r = Blackbox.recorder();
        boolean rows = r.beginEntities();
        Entity me = Blackbox.game().player;
        for (int i = 0; i < all.size(); i++) {
            Entity e = (Entity) all.get(i);
            if (e.dead || e instanceof PlayerEntity) continue;
            Life life = Life.of(e);
            boolean stranger = !life.known;
            if (stranger) Spawns.found(e, first);
            if (e instanceof MobEntity) Mobs.compare((MobEntity) e, life, stranger);
            else if (e instanceof ArrowEntity) Spawns.arrow((ArrowEntity) e, life);
            if (rows && Math.abs(e.x - me.x) <= NEAR && Math.abs(e.z - me.z) <= NEAR) row(r, e, life);
        }
        if (rows) {
            for (int i = 0; i < world.globalEntities.size(); i++) {
                Entity lightning = (Entity) world.globalEntities.get(i);
                if (!lightning.dead) row(r, lightning, Life.of(lightning));
            }
            look(r, me, Life.of(me));
            r.endEntities();
        }
        if (r.tick() % COUNT_EVERY == 0 && Blackbox.wants(Category.ENTITY, Level.DEBUG)) count(all);
        Mobs.endTick();
    }

    /** Of the player only what is not in their own row of the tick. */
    private static void look(Recorder r, Entity me, Life life) {
        if (life.kind < 0) life.kind = r.name(Who.kind(me));
        Looks.fill(LOOK, me, life);
        LOOK.id = me.id;
        r.entity(life, life.kind, LOOK);
    }

    private static void row(Recorder r, Entity e, Life life) {
        if (life.kind < 0) life.kind = r.name(Who.kind(e));
        Looks.fill(ROW, e, life);
        ROW.id = e.id;
        ROW.x = e.x;
        ROW.y = e.y;
        ROW.z = e.z;
        ROW.vx = (float) e.velocityX;
        ROW.vy = (float) e.velocityY;
        ROW.vz = (float) e.velocityZ;
        ROW.yaw = e.yaw;
        ROW.pitch = e.pitch;
        ROW.fall = ((EntityAccess) e).blackbox$fallDistance();
        ROW.hp = e instanceof LivingEntity ? Math.max(0, ((LivingEntity) e).health) : -1;
        ROW.fire = e.fireTicks;
        ROW.ground = e.onGround;
        ROW.wet = ((EntityAccess) e).blackbox$inWater();
        ROW.riding = e.vehicle != null;
        r.entity(life, life.kind, ROW);
    }

    /** How many there are of each kind, and how many the spawner lets in: it stops when there are more. */
    private static void count(List<?> all) {
        Map<String, Integer> kinds = new TreeMap<>();
        for (Object e : all) if (!(e instanceof PlayerEntity)) kinds.merge(Who.kind((Entity) e), 1, Integer::sum);
        Event e = new Event(Level.DEBUG, "entity", "count", "world").with("all", all.size());
        for (SpawnGroup g : SpawnGroup.values()) e.with(g.name().toLowerCase(Locale.ROOT), Spawns.limit(g));
        StringBuilder s = new StringBuilder();
        kinds.forEach((kind, n) -> s.append(s.length() == 0 ? "" : " ").append(kind).append(':').append(n));
        Causes.record(e.with("kinds", s.length() == 0 ? "none" : s));
    }
}
