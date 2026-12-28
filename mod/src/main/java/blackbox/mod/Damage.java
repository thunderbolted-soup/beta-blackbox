package blackbox.mod;

import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import blackbox.mod.Causes.Field;
import blackbox.mod.mixin.EntityAccess;
import blackbox.mod.mixin.LivingEntityAccess;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.entity.projectile.thrown.EggEntity;
import net.minecraft.entity.projectile.thrown.SnowballEntity;
import net.minecraft.util.math.MathHelper;

/** Damage and health of living entities. */
public final class Damage {
    /** One call of damage() that has not returned yet. */
    public static final class Hit {
        private final Causes.Open strike, open;
        private final LivingEntity victim;
        private final int before, resistance, lastDamage, asked;
        private final Hit outer;
        /** What reached the common part of damage(), -1 when nothing did. */
        private int reached = -1;

        private Hit(Causes.Open strike, Causes.Open open, LivingEntity victim, int asked, Hit outer) {
            this.strike = strike;
            this.open = open;
            this.victim = victim;
            this.asked = asked;
            this.outer = outer;
            this.before = victim.health;
            this.resistance = victim.hearts;
            this.lastDamage = ((LivingEntityAccess) victim).blackbox$lastDamage();
        }
    }

    private static String cause;
    private static Hit current;
    /** The player's health as last seen, and the last thing that burned them. */
    private static int health;
    private static long burned;
    /** The last damage that anybody took. */
    private static long last;

    private Damage() {
    }

    /** Names the next call of damage(). The game itself passes no cause. */
    public static void cause(String name) {
        cause = name;
    }

    /** What the next damage was named, or "unknown". */
    static String named() {
        return cause == null ? "unknown" : cause;
    }

    static long last() {
        return last;
    }

    /** Who is being hurt right now, or null. */
    static LivingEntity victim() {
        return current == null ? null : current.victim;
    }

    /** The player has an armour and difficulty step before the common part, so one hit passes here twice. */
    public static Hit begin(LivingEntity victim, Entity by, int asked) {
        if (!Blackbox.live()) return null;
        if (current != null && current.victim == victim && current.reached < 0) {
            current.reached = asked;
            return null;
        }
        String known = cause;
        cause = null;
        Hit[] hit = {null};
        Blackbox.observe(() -> {
            Event e = new Event(Level.INFO, "damage", "hit", Who.entity(victim));
            String why = known != null ? known : guess(by);
            boolean me = Movement.isMe(victim);
            if (me) links(e, why);
            Causes.Open strike = why.equals("mob_attack") ? Mobs.strike(by, victim) : null; // the damage is inside it
            Causes.Open open = Causes.open(e);
            e.with("cause", why).with("by", Who.entity(by));
            Entity thing = Causes.current();
            if (projectile(thing) != null) e.with("projectile", Who.entity(thing));
            if (why.equals("suffocation")) e.with("block", inHead(victim));
            e.with("asked", asked);
            if (by == null && Explosions.current() != 0) Explosions.bombed(e);
            if (me) {
                if (Explosions.current() != 0) Movement.pushed(Explosions.current());
                e.with("armor", ((PlayerEntity) victim).inventory.getTotalArmorDurability());
            }
            hit[0] = current = new Hit(strike, open, victim, asked, current);
            if (!(victim instanceof PlayerEntity)) current.reached = asked;
        });
        return hit[0];
    }

    private static String guess(Entity by) {
        if (Explosions.current() != 0) return "explosion";
        String projectile = projectile(Causes.current());
        if (projectile != null) return projectile;
        return by instanceof PlayerEntity ? "player_attack" : by instanceof LivingEntity ? "mob_attack" : "unknown";
    }

    private static String projectile(Entity e) {
        return e instanceof ArrowEntity ? "arrow" : e instanceof FireballEntity ? "fireball" : e instanceof SnowballEntity ? "snowball"
                : e instanceof EggEntity ? "egg" : e instanceof FishingBobberEntity ? "hook" : null;
    }

    /** What the player's own state has to do with it. */
    private static void links(Event e, String why) {
        switch (why) {
            case "burning" -> Causes.read(e, Field.FIRE);
            case "drowning" -> Causes.read(e, Field.AIR);
            case "suffocation" -> Causes.read(e, Field.POSITION);
            case "fire", "lava", "cactus" -> e.because(Link.Kind.STATE, BlockChanges.lastTouched(Blackbox.game().player,
                    b -> b != null && (why.equals("cactus") ? b == Block.CACTUS : b == Block.FIRE || b.material == net.minecraft.block.material.Material.LAVA)), "block"); // who brought it here
            case "void" -> Causes.read(e, Causes.last(Field.POSITION) > Causes.last(Field.FALL) ? Field.POSITION : Field.FALL);
            default -> {
            }
        }
    }

    /** The block the game means in Entity.isInsideWall. */
    private static String inHead(LivingEntity e) {
        for (int i = 0; i < 8; i++) {
            int x = MathHelper.floor(e.x + ((i & 1) - 0.5F) * e.width * 0.9F);
            int y = MathHelper.floor(e.y + e.getEyeHeight() + ((i >> 1 & 1) - 0.5F) * 0.1F);
            int z = MathHelper.floor(e.z + ((i >> 2 & 1) - 0.5F) * e.width * 0.9F);
            if (e.world.shouldSuffocate(x, y, z)) return Who.block(e.world, x, y, z);
        }
        return "none";
    }

    public static void end(Hit hit, boolean accepted) {
        if (hit == null) return;
        current = hit.outer;
        Blackbox.observe(() -> {
            Event e = hit.open.event;
            LivingEntity victim = hit.victim;
            boolean me = Movement.isMe(victim), unknown = "unknown".equals(e.fields.get("cause"));
            if (hit.reached >= 0 && hit.reached != hit.asked) e.with("scaled", hit.reached); // by difficulty
            e.with("dealt", hit.before - victim.health).with("hpBefore", hit.before).with("hp", victim.health);
            if (!accepted) {
                e.level = Level.DEBUG;
                e.name = "rejected";
                e.with("why", refusal(hit));
            }
            if (me) e.with("fall", ((EntityAccess) victim).blackbox$fallDistance()).with("feetY", victim.boundingBox.minY);
            if (accepted && (me || unknown)) Blackbox.stack(e);
            e.vital = me && accepted; // it brings everything that led to it
            long id = Causes.close(hit.open);
            Mobs.struck(hit.strike, accepted);
            if (accepted) last = id;
            if (projectile(Causes.current()) != null) Spawns.hit(Causes.current(), victim, id);
            boolean died = hit.before > 0 && victim.health <= 0;
            if (died) {
                Event death = new Event(Level.INFO, "damage", "death", Who.entity(victim)).because(Link.Kind.CALL, id);
                if (me) Causes.read(death, Field.HEALTH);
                death.vital = me;
                death.with("cause", e.fields.get("cause")).with("by", e.fields.get("by"));
                for (String field : new String[]{"exploded", "litBy"}) if (e.fields.containsKey(field)) death.with(field, e.fields.get(field));
                Causes.write(death);
            }
            if (!me) return;
            if (burned == 0 && burns(e)) burned = id;
            health = victim.health;
            if (!accepted) return;
            Causes.wrote(Field.HEALTH, id);
            Blackbox.autosave(died ? "death" : "damage");
        });
    }

    private static boolean burns(Event e) {
        return "fire".equals(e.fields.get("cause")) || "lava".equals(e.fields.get("cause")) || "lightning".equals(e.fields.get("cause"));
    }

    private static String refusal(Hit hit) {
        if (hit.before <= 0) return "already_dead";
        if (hit.reached < 0) return hit.asked == 0 ? "nothing_asked" : hit.victim.world.difficulty == 0 ? "peaceful_or_mod" : "mod";
        if (hit.resistance > hit.victim.maxHealth / 2.0F && hit.reached <= hit.lastDamage) return "still_hurt";
        return "mod";
    }

    // ---- health that changes without damage()

    public static void healed(LivingEntity who, int amount, int before) {
        if (who.health == before) return;
        Blackbox.observe(() -> {
            long id = Causes.record(new Event(Level.INFO, "damage", "heal", Who.entity(who)).with("amount", amount)
                    .with("hpBefore", before).with("hp", who.health));
            if (!Movement.isMe(who)) return;
            health = who.health;
            Causes.wrote(Field.HEALTH, id);
        });
    }

    /** Another player object: nothing to compare with. */
    static void meet(LivingEntity me) {
        health = me.health;
        burned = 0;
    }

    /** Somebody wrote into the field. */
    static void compare(LivingEntity me, String when) {
        if (me.health == health) return;
        Causes.wrote(Field.HEALTH, Causes.record(new Event(Level.WARN, "damage", "unexplained", Who.entity(me))
                .with("when", when).with("hpBefore", health).with("hp", me.health)));
        health = me.health;
    }

    /** What set the player on fire this tick, or 0. */
    static long takeBurned() {
        long id = burned;
        burned = 0;
        return id;
    }
}
