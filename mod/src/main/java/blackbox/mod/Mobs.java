package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MobEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.HitResult;

/** What mobs want and what they do about it. */
public final class Mobs {
    /** The last look of anybody at anybody: by it "saw" is told from "came near". */
    private static Entity seer, seen;
    private static boolean saw;

    private Mobs() {
    }

    private static Event event(Level level, String name, Entity who) {
        return new Event(level, "ai", name, Who.entity(who));
    }

    static void endTick() {
        seer = seen = null;
    }

    // ---- the target

    /** Right after the field was written. */
    public static void target(LivingEntity mob, Entity now, String why) {
        Life life = Life.of(mob);
        Entity was = life.target;
        if (now == was) return;
        life.target = now;
        life.targetBy = 0;
        boolean corpse = now == null ? life.corpse : !now.isAlive();
        life.corpse = corpse;
        if (corpse && !Blackbox.wants(Category.AI, Level.DEBUG, mob)) return;
        Blackbox.observe(() -> {
            String how = why == null ? seer == mob && seen == now && saw ? "saw" : "near" : why;
            Event e = event(corpse ? Level.DEBUG : Level.INFO, now == null ? "target.lost" : was == null ? "target.found" : "target.changed", mob);
            if (now != null) e.with("target", Who.entity(now)).with("dist", now.getDistance(mob));
            if (was != null) e.with("was", Who.entity(was));
            e.with("why", how);
            // the hit is over by now, the game writes the field after it
            if (how.equals("hurt_by") || how.equals("pack")) e.because(Link.Kind.CALL, Damage.last());
            life.targetBy = Causes.record(e);
        });
    }

    /** MobEntity.setTarget: a wolf that hunts, or its owner is hurt or hits somebody. */
    public static void ordered(MobEntity mob, Entity now) {
        target(mob, now, now == null ? "ordered" : Causes.current() == mob ? "prey" : mob instanceof WolfEntity && ((WolfEntity) mob).isTamed() ? "for_owner" : "ordered");
    }

    /** What it did because of what it wanted. */
    private static Event reads(Event e, Life life, Entity target) {
        if (life.target == target && target != null) {
            e.because(Link.Kind.STATE, life.targetBy, "target");
            if (life.chased == target.id) e.because(Link.Kind.STATE, life.chaseBy, "path");
        }
        return e;
    }

    // ---- looking

    /** The answer the game got when it asked whether one sees the other; wall is where the look ended, or null. */
    public static void looked(LivingEntity who, Entity at, HitResult wall) {
        if (who instanceof PlayerEntity || !Blackbox.live()) return;
        seer = who;
        seen = at;
        saw = wall == null;
        Life life = Life.of(who);
        byte now = (byte) (saw ? 1 : 2);
        if (life.sees == now && life.seenId == at.id || !Blackbox.wants(Category.AI, Level.DEBUG, who)) return;
        life.sees = now;
        life.seenId = at.id;
        Blackbox.observe(() -> {
            Event e = event(Level.DEBUG, "sight", who).with("target", Who.entity(at)).with("sees", wall == null).with("dist", at.getDistance(who));
            if (wall != null) e.with("by", Who.block(who.world, wall.blockX, wall.blockY, wall.blockZ));
            Causes.record(e);
        });
    }

    // ---- hitting and shooting

    /** Around the damage a mob does with its own hands. Null when it is not a mob. */
    static Causes.Open strike(Entity by, LivingEntity victim) {
        if (!(by instanceof LivingEntity) || by instanceof PlayerEntity) return null;
        return Causes.open(reads(event(Level.INFO, "attack", by).with("target", Who.entity(victim)).with("dist", victim.getDistance(by)), Life.of(by), victim));
    }

    static void struck(Causes.Open strike, boolean accepted) {
        if (strike == null) return;
        if (!accepted) strike.event.level = Level.DEBUG; // a slime tries every tick
        strike.event.with("landed", accepted);
        Causes.close(strike);
    }

    /** Before the projectile of a mob appears. Returns 0 when nobody but the player shot. */
    static long shot(LivingEntity by, Entity projectile) {
        if (by == null || by instanceof PlayerEntity) return 0;
        Life life = Life.of(by);
        Event e = event(Level.INFO, "shoot", by).with("with", Who.entity(projectile));
        if (life.target != null) e.with("target", Who.entity(life.target)).with("dist", life.target.getDistance(by));
        return Causes.record(reads(e, life, life.target));
    }

    /** A spider or a wolf jumps at its target. */
    public static void leaped(LivingEntity mob) {
        if (!Blackbox.wants(Category.AI, Level.DEBUG, mob)) return;
        Life life = Life.of(mob);
        if (life.target != null) Blackbox.observe(() -> Causes.record(reads(event(Level.DEBUG, "leap", mob).with("target", Who.entity(life.target))
                .with("dist", life.target.getDistance(mob)), life, life.target)));
    }

    // ---- the creeper

    public static void fuse(CreeperEntity creeper, int before, int now) {
        if (before > 0 == now > 0) return;
        Life life = Life.of(creeper);
        Entity target = creeper.getTarget();
        Blackbox.observe(() -> {
            if (now > 0) {
                Event e = event(Level.INFO, "fuse.start", creeper).with("target", Who.entity(target));
                if (target != null) e.with("dist", target.getDistance(creeper));
                life.fuseBy = Causes.record(reads(e, life, target));
                return;
            }
            float dist = target == null ? 0 : target.getDistance(creeper);
            Causes.record(event(Level.INFO, "fuse.stop", creeper).with("target", Who.entity(target)).with("dist", dist)
                    .with("why", target == null ? "no_target" : dist >= 7 ? "too_far" : "cannot_see").because(Link.Kind.STATE, life.fuseBy, "fuse"));
            life.fuseBy = 0;
        });
    }

    static void explodes(Event explosion, Entity source) {
        if (source instanceof CreeperEntity) explosion.because(Link.Kind.STATE, Life.of(source).fuseBy, "fuse");
    }

    // ---- once a tick: somebody else may write these fields too

    static void compare(MobEntity mob, Life life, boolean first) {
        if (mob.getTarget() != life.target) target(mob, mob.getTarget(), first ? "already" : "unknown");
        Paths.compare(mob, life);
    }
}
