package blackbox.mod.viewer;

import blackbox.core.Actor;
import blackbox.core.Crowd;
import blackbox.core.EntityTick;
import blackbox.mod.mixin.DataTrackerAccess;
import blackbox.mod.viewer.mixin.CreeperViewAccess;
import blackbox.mod.viewer.mixin.EntityRegistryAccess;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.DataTrackerEntry;
import net.minecraft.entity.decoration.painting.PaintingEntity;
import net.minecraft.entity.decoration.painting.PaintingVariants;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.GhastEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.passive.SquidEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.entity.projectile.thrown.EggEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.entity.vehicle.MinecartEntity;
import net.minecraft.item.ItemStack;

import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Everybody of the recording but the player, as entities of the game that never tick: they are put where the
 * {@link Crowd} has them, and look as they looked. One that the game does not know, or fails to draw, becomes a box.
 */
final class Cast {
    static final class Member {
        final String who;
        Entity entity;
        /** The words it is dressed by. */
        private String look;
        private boolean dressed;

        Member(String who) {
            this.who = who;
        }
    }

    private static Map<String, Class<?>> classes;

    private final ReplayWorld world;
    private final Puppet me;
    /** Things that are not in this game, for the screen. */
    private final Set<String> missing;
    private final Set<String> strangers = new TreeSet<>();
    private final Map<Integer, Member> members = new HashMap<>();
    private final Map<Entity, Member> byEntity = new java.util.IdentityHashMap<>();

    Cast(ReplayWorld world, Puppet me, Set<String> missing) {
        this.world = world;
        this.me = me;
        this.missing = missing;
    }

    Collection<Member> members() {
        return members.values();
    }

    /** Kinds that are shown as boxes. */
    Set<String> strangers() {
        return strangers;
    }

    /** They stand as the crowd does now. */
    void follow(Crowd crowd, long tick) {
        for (Iterator<Map.Entry<Integer, Member>> all = members.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<Integer, Member> e = all.next();
            Actor a = crowd.find(e.getKey());
            if (a != null && a.who.equals(e.getValue().who)) continue;
            leave(e.getValue());
            all.remove();
        }
        me.fishHook = null;
        world.lightningTicksLeft = 0;
        for (Actor a : crowd.there()) {
            Member m = members.get(a.id);
            if (m == null) members.put(a.id, m = enter(a));
            try {
                pose(m, a, tick);
            } catch (RuntimeException | LinkageError e) {
                replace(m, e);
                pose(m, a, tick);
            }
        }
    }

    // ---- coming and going

    private Member enter(Actor a) {
        Member m = new Member(a.who);
        try {
            m.entity = create(a);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Viewer.LOG.warn("Shown as a box: {}", a.who, e);
        }
        if (m.entity == null) {
            m.entity = new Stranger(world);
            strangers.add(a.kind);
        }
        add(m, a.id);
        return m;
    }

    @SuppressWarnings("unchecked")
    private void add(Member m, int id) {
        m.entity.id = id; // the game compares by it, and it is the number in the name
        (m.entity instanceof LightningEntity ? world.globalEntities : world.entities).add(m.entity);
        byEntity.put(m.entity, m);
    }

    private void leave(Member m) {
        java.util.List<?> from = m.entity instanceof LightningEntity ? world.globalEntities : world.entities;
        for (int i = 0; i < from.size(); i++) if (from.get(i) == m.entity) {
            from.remove(i);
            break;
        }
        byEntity.remove(m.entity);
    }

    /** The game has failed to draw it. */
    boolean broken(Entity entity, Throwable why) {
        Member m = byEntity.get(entity);
        if (m == null || entity instanceof Stranger) return false;
        replace(m, why);
        return true;
    }

    private void replace(Member m, Throwable why) {
        String kind = m.who.substring(0, m.who.indexOf('#'));
        if (strangers.add(kind)) Viewer.LOG.warn("Cannot be drawn, shown as a box from here on: {}", m.who, why);
        Entity was = m.entity, now = new Stranger(world);
        int id = was.id;
        leave(m);
        m.entity = now;
        m.dressed = false;
        now.setPosition(was.x, was.y, was.z);
        now.prevX = now.lastTickX = was.lastTickX;
        now.prevY = now.lastTickY = was.lastTickY;
        now.prevZ = now.lastTickZ = was.lastTickZ;
        add(m, id);
    }

    private Entity create(Actor a) throws ReflectiveOperationException {
        if (strangers.contains(a.kind)) return null;
        switch (a.kind) {
            case "egg": return new EggEntity(world);
            case "fireball": return new FireballEntity(world);
            case "hook": return new FishingBobberEntity(world);
            case "lightning": {
                int difficulty = world.difficulty;
                world.difficulty = 0; // or it would try to set fire
                LightningEntity l = new LightningEntity(world, a.now.x, a.now.y, a.now.z);
                world.difficulty = difficulty;
                l.seed = a.id * 0x9E3779B97F4A7C15L; // its real shape is not recorded
                return l;
            }
            default:
        }
        if (classes == null) {
            classes = new HashMap<>();
            for (Map.Entry<?, ?> e : EntityRegistryAccess.blackbox$classes().entrySet()) classes.put(String.valueOf(e.getKey()).toLowerCase(Locale.ROOT), (Class<?>) e.getValue());
        }
        Class<?> c = classes.get(a.kind);
        return c == null ? null : (Entity) c.getConstructor(net.minecraft.world.World.class).newInstance(world);
    }

    // ---- where it is

    private void pose(Member m, Actor a, long tick) {
        Entity e = m.entity;
        EntityTick now = a.now, was = a.was;
        if (!m.dressed || !java.util.Objects.equals(m.look, now.look)) {
            dress(e, now, Stacks.words(now.look));
            m.look = now.look;
            m.dressed = true;
        }
        if (e instanceof PaintingEntity) return; // hangs where it was put
        if (Math.abs(now.x - was.x) + Math.abs(now.y - was.y) + Math.abs(now.z - was.z) > 8) was = now;
        e.setPosition(now.x, now.y, now.z);
        e.prevX = e.lastTickX = was.x;
        e.prevY = e.lastTickY = was.y;
        e.prevZ = e.lastTickZ = was.z;
        e.yaw = now.yaw;
        e.prevYaw = now.yaw - Track.wrap(now.yaw - a.was.yaw);
        e.pitch = now.pitch;
        e.prevPitch = now.pitch - Track.wrap(now.pitch - a.was.pitch);
        e.velocityX = now.vx;
        e.velocityY = now.vy;
        e.velocityZ = now.vz;
        e.onGround = now.ground;
        e.fireTicks = now.fire;
        e.age = a.age;
        flag(e, 2, now.riding);
        if (e instanceof LivingEntity) live((LivingEntity) e, a);
        else if (e instanceof ItemEntity) ((ItemEntity) e).itemAge = (int) (tick - now.born);
        else if (e instanceof TntEntity) ((TntEntity) e).fuse = now.fuse;
        else if (e instanceof ArrowEntity) ((ArrowEntity) e).shake = (int) a.wave;
        else if (e instanceof BoatEntity) {
            BoatEntity b = (BoatEntity) e;
            b.damageWobbleTicks = now.hurt;
            b.damageWobbleStrength = (int) a.wave;
            b.damageWobbleSide = a.side;
        } else if (e instanceof MinecartEntity) {
            MinecartEntity c = (MinecartEntity) e;
            c.damageWobbleTicks = now.hurt;
            c.damageWobbleStrength = (int) a.wave;
            c.damageWobbleSide = a.side;
        } else if (e instanceof FishingBobberEntity) {
            ((FishingBobberEntity) e).owner = me;
            me.fishHook = (FishingBobberEntity) e;
        } else if (e instanceof LightningEntity) world.lightningTicksLeft = 2; // the sky is bright
    }

    private static void live(LivingEntity e, Actor a) {
        EntityTick now = a.now, was = a.was;
        e.health = now.hp;
        e.bodyYaw = now.body;
        e.lastBodyYaw = now.body - Track.wrap(now.body - was.body);
        e.swingAnimationProgress = now.swing;
        e.lastSwingAnimationProgress = was.swing;
        e.hurtTime = now.hurt;
        e.deathTime = now.death;
        e.walkAnimationSpeed = a.legs;
        e.lastWalkAnimationSpeed = a.legsWas;
        e.walkAnimationProgress = a.step;
        if (e instanceof CreeperEntity) {
            ((CreeperViewAccess) e).blackbox$fuse(now.fuse);
            ((CreeperViewAccess) e).blackbox$lastFuse(was.fuse);
        } else if (e instanceof ChickenEntity) {
            ChickenEntity c = (ChickenEntity) e;
            c.flapProgress = a.wave;
            c.prevFlapProgress = a.waveWas;
            c.maxWingDeviation = a.spread;
            c.prevMaxWingDeviation = a.spreadWas;
        } else if (e instanceof SquidEntity) {
            SquidEntity s = (SquidEntity) e;
            s.tentacleAngle = a.wave;
            s.lastTentacleAngle = a.waveWas;
            s.tiltAngle = a.spread;
            s.lastTiltAngle = a.spreadWas;
        } else if (e instanceof SlimeEntity) {
            ((SlimeEntity) e).stretch = a.wave;
            ((SlimeEntity) e).lastStretch = a.waveWas;
        } else if (e instanceof GhastEntity) {
            ((GhastEntity) e).chargeTime = (int) a.wave;
            ((GhastEntity) e).lastChargeTime = (int) a.waveWas;
        } else if (e instanceof WolfEntity && now.hp > 0) set(e, 18, String.valueOf(now.hp)); // its tail
    }

    // ---- how it looks

    /** Every mark is set both ways: one steps back too. */
    private void dress(Entity e, EntityTick now, Map<String, String> look) {
        flag(e, 1, look.containsKey("sneaking"));
        for (Map.Entry<String, String> w : look.entrySet()) if (w.getKey().startsWith("data")) set(e, Stacks.number(w.getKey().substring(4), -1), w.getValue()); // of a mod
        if (e instanceof ItemEntity) {
            ItemEntity item = (ItemEntity) e;
            ItemStack stack = Stacks.read(look.get("item"), missing);
            item.stack = stack == null ? new ItemStack(Block.SPONGE) : stack;
            item.initialRotationAngle = now.id * 0.618034F % 1 * 6.2831855F; // the real one is not recorded
        } else if (e instanceof FallingBlockEntity) {
            ((FallingBlockEntity) e).blockId = Stacks.block(look.getOrDefault("block", "minecraft:sand"), missing);
        } else if (e instanceof MinecartEntity) {
            MinecartEntity cart = (MinecartEntity) e;
            String type = look.getOrDefault("cart", "");
            cart.type = type.equals("chest") ? 1 : type.equals("furnace") ? 2 : 0;
        } else if (e instanceof PaintingEntity) {
            PaintingEntity p = (PaintingEntity) e;
            p.variant = PaintingVariants.values()[0];
            for (PaintingVariants v : PaintingVariants.values()) if (v.id.equals(look.get("art"))) p.variant = v;
            String[] on = look.getOrDefault("on", "").split(",");
            if (on.length == 3) {
                p.attachmentX = Stacks.number(on[0], 0);
                p.attachmentY = Stacks.number(on[1], 0);
                p.attachmentZ = Stacks.number(on[2], 0);
            }
            p.setFacing(Stacks.number(look.get("facing"), 0) & 3);
            p.prevX = p.lastTickX = p.x;
            p.prevY = p.lastTickY = p.y;
            p.prevZ = p.lastTickZ = p.z;
        } else if (e instanceof SheepEntity) {
            ((SheepEntity) e).setColor(Stacks.number(look.get("colour"), 0) & 15);
            ((SheepEntity) e).setSheared(look.containsKey("sheared"));
        } else if (e instanceof SlimeEntity) {
            ((SlimeEntity) e).setSize(Math.max(1, Stacks.number(look.get("size"), 1)));
        } else if (e instanceof PigEntity) {
            ((PigEntity) e).setSaddled(look.containsKey("saddled"));
        } else if (e instanceof GhastEntity) {
            set(e, 16, look.containsKey("charging") ? "1" : "0");
        } else if (e instanceof CreeperEntity) {
            set(e, 17, look.containsKey("powered") ? "1" : "0");
        } else if (e instanceof WolfEntity) {
            WolfEntity w = (WolfEntity) e;
            w.setSitting(look.containsKey("sitting"));
            w.setAngry(look.containsKey("angry"));
            w.setTamed(look.containsKey("tame"));
        }
    }

    static void flag(Entity e, int bit, boolean on) {
        DataTracker data = e.getDataTracker();
        int was = data.getByte(0), now = on ? was | 1 << bit : was & ~(1 << bit);
        if (now != was) data.set(0, (byte) now);
    }

    /** A number or a word that the entity itself has begun to keep, in the kind it keeps it in. */
    private static void set(Entity e, int id, String value) {
        DataTracker data = e.getDataTracker();
        Object entry = ((DataTrackerAccess) data).blackbox$entries().get(id);
        if (entry == null) return;
        Object is = ((DataTrackerEntry) entry).get();
        try {
            Object now = is instanceof Byte ? (Object) Byte.valueOf(value) : is instanceof Short ? Short.valueOf(value) : is instanceof Integer ? Integer.valueOf(value)
                    : is instanceof Float ? Float.valueOf(value) : is instanceof String ? value : null;
            if (now != null && !now.equals(is)) data.set(id, now);
        } catch (NumberFormatException wrong) {
            // it keeps something else there than the mod of the recording did
        }
    }
}
