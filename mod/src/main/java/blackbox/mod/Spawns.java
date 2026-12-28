package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import blackbox.mod.mixin.ArrowEntityAccess;
import blackbox.mod.mixin.EggEntityAccess;
import blackbox.mod.mixin.ItemEntityAccess;
import blackbox.mod.mixin.LivingLifeAccess;
import blackbox.mod.mixin.SpawnerAccess;
import blackbox.mod.mixin.SnowballEntityAccess;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.Monster;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.decoration.painting.PaintingEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.entity.projectile.thrown.EggEntity;
import net.minecraft.entity.projectile.thrown.SnowballEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.entity.vehicle.MinecartEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.World;

import java.util.List;
import java.util.Locale;

/** How entities come into the world and leave it, and why. */
public final class Spawns {
    /** Set around the game's own calls that the stack does not tell apart. */
    private static String spawner;
    private static boolean nightmare;
    private static Entity despawning, converting;
    private static int count;
    private static String last;

    private Spawns() {
    }

    // ---- coming

    /** The block whose scheduled tick is running, or null. */
    private static Block ticking;

    public static void ticking(Block block) {
        ticking = block;
    }

    /**
     * New land lets hundreds of its blocks fall at once. The one that ticks is the one that falls, so nobody has to look
     * at the stack. When nothing led to it either, the event is worth making only for TRACE: where the block was, when it
     * was gone and what stands there now is in the rows of entities and blocks.
     */
    private static void fell(FallingBlockEntity entity) {
        String mod = Origin.mod(ticking.getClass());
        long by = Causes.now(); // or a block that fell like this one and landed beside it
        if (by != 0 && by != Link.off(Category.ENTITY, Level.TRACE)) came(entity, mod == null ? come(entity, "fell") : come(entity, "fell").with("mod", mod));
        else came(entity, Causes.record(Category.ENTITY, Level.TRACE, entity, () -> {
            Event e = come(entity, "fell");
            e.level = Level.TRACE;
            return mod == null ? e : e.with("mod", mod);
        }), true);
    }

    /** From now on what this entity does leads back to whoever made it. */
    public static void spawned(Entity entity) {
        if (ticking != null && entity instanceof FallingBlockEntity && Causes.current() == null) {
            Blackbox.observe(() -> fell((FallingBlockEntity) entity));
            return;
        }
        Blackbox.observe(() -> {
            Class<?> by = Origin.asker();
            LivingEntity owner = owner(entity);
            long shot = Mobs.shot(owner, entity);
            String why = owner != null ? entity instanceof ArrowEntity || entity instanceof FireballEntity ? "shot" : "thrown" : nightmare ? "nightmare" : Origin.spawn(entity, by);
            Event e = come(entity, why).because(Link.Kind.CALL, shot);
            if (owner != null) e.with("by", Who.entity(owner));
            if (why.equals("loot")) e.with("by", Who.entity(Damage.victim()));
            if (why.equals("lit") && Explosions.lighter() != null) e.with("by", Life.of(entity).litBy = Explosions.lighter());
            if (why.equals("spawner") && spawner != null) e.with("spawner", spawner);
            if (why.equals("natural")) e.with("light", light(entity.world, entity.x, entity.y, entity.z));
            String mod = Origin.mod(by);
            if (mod != null) e.with("mod", mod);
            if (why.equals("unknown") || why.equals("mod")) Blackbox.stack(e);
            came(entity, e);
        });
    }

    /** A chunk was loaded with these in it. */
    public static void loaded(List<?> entities) {
        if (!entities.isEmpty()) Blackbox.observe(() -> {
            for (Object o : entities) if (!Life.of((Entity) o).known || Life.of((Entity) o).gone) came((Entity) o, come((Entity) o, "loaded"));
        });
    }

    /** It is in the world, and we did not see it come: it was there before the recording, or somebody went around the game. */
    static void found(Entity entity, boolean first) {
        came(entity, come(entity, first ? "already_here" : "unseen"));
    }

    private static Event come(Entity entity, String why) {
        Event e = new Event(Level.INFO, "entity", "spawn", Who.entity(entity)).with("at", Who.at(entity.x, entity.y, entity.z)).with("why", why);
        if (entity instanceof ItemEntity) e.with("item", Who.item(((ItemEntity) entity).stack));
        if (entity instanceof FallingBlockEntity) e.with("block", Who.block(((FallingBlockEntity) entity).blockId));
        if (entity instanceof TntEntity) e.with("fuse", ((TntEntity) entity).fuse);
        if (entity instanceof SlimeEntity) e.with("size", ((SlimeEntity) entity).getSize());
        if (entity instanceof LivingEntity) e.with("hp", ((LivingEntity) entity).health);
        return e;
    }

    private static void came(Entity entity, Event e) {
        came(entity, Causes.record(e), false);
    }

    private static void came(Entity entity, long event, boolean idle) {
        Life life = Life.of(entity);
        life.known = true;
        life.gone = false;
        life.since = Blackbox.recorder().tick();
        life.idle = idle;
        ((Born) entity).blackbox$born(event);
        count++;
        last = Who.entity(entity);
    }

    /** How many have come so far, and the name of the last one. */
    static int count() {
        return count;
    }

    static String last() {
        return last;
    }

    static LivingEntity owner(Entity e) {
        return e instanceof ArrowEntity ? ((ArrowEntity) e).owner : e instanceof FireballEntity ? ((FireballEntity) e).owner
                : e instanceof FishingBobberEntity ? ((FishingBobberEntity) e).owner : e instanceof EggEntity ? ((EggEntityAccess) e).blackbox$owner()
                : e instanceof SnowballEntity ? ((SnowballEntityAccess) e).blackbox$owner() : null;
    }

    public static void spawner(int x, int y, int z) {
        spawner = "(" + x + "," + y + "," + z + ")";
    }

    public static void nightmare(boolean on) {
        nightmare = on;
    }

    /** Looks at the neighbours too, so only where they are all loaded. */
    private static Object light(World world, double x, double y, double z) {
        int bx = MathHelper.floor(x), by = MathHelper.floor(y), bz = MathHelper.floor(z);
        return world.isRegionLoaded(bx - 1, by - 1, bz - 1, bx + 1, by + 1, bz + 1) ? (Object) world.getLightLevel(bx, by, bz) : "unknown";
    }

    // ---- flying

    /** The way of a thrown thing ends at a block. */
    public static void flew(Entity thrown, HitResult hit) {
        if (hit != null) Blackbox.observe(() -> Life.of(thrown).block = Who.block(thrown.world, hit.blockX, hit.blockY, hit.blockZ));
    }

    /** The projectile that is being calculated has hurt somebody, or tried to. */
    static void hit(Entity projectile, LivingEntity victim, long event) {
        Life life = Life.of(projectile);
        life.hit = Who.entity(victim);
        life.hitBy = event;
    }

    /** Once a tick. */
    static void arrow(ArrowEntity arrow, Life life) {
        ArrowEntityAccess a = (ArrowEntityAccess) arrow;
        if (life.stuck == a.blackbox$inGround()) return;
        life.stuck = !life.stuck;
        if (!life.stuck) return;
        life.hit = null;
        life.block = Who.block(arrow.world, a.blackbox$blockX(), a.blackbox$blockY(), a.blackbox$blockZ());
        Causes.record(new Event(Level.INFO, "entity", "stuck", Who.entity(arrow)).with("in", life.block)
                .with("at", Who.at(arrow.x, arrow.y, arrow.z)).because(Link.Kind.LATER, ((Born) arrow).blackbox$born()));
    }

    // ---- leaving

    public static void despawning(LivingEntity e) {
        despawning = e;
    }

    static void converting(Entity e) {
        converting = e;
    }

    /** Entity.markDead. This is where the game decides, the entity goes from the lists later. */
    public static void dying(Entity entity) {
        if (entity.dead || !Blackbox.live()) return;
        Life life = Life.of(entity);
        if (!life.known || life.gone || entity instanceof FallingBlockEntity) return; // what has become of the block is seen later
        life.gone = true;
        Blackbox.observe(() -> {
            Event e = leave(entity);
            String why = why(entity, life, e);
            e.fields.put("why", why);
            if (why.equals("hit")) e.because(Link.Kind.CALL, life.hitBy).with("hit", life.hit != null ? life.hit : life.block);
            if (why.equals("unknown") || why.equals("mod")) Blackbox.stack(e);
            Causes.record(e);
        });
    }

    private static Event leave(Entity entity) {
        return new Event(Level.INFO, "entity", "gone", Who.entity(entity)).with("at", Who.at(entity.x, entity.y, entity.z)).with("why", "unknown")
                .with("lived", Blackbox.recorder().tick() - Life.of(entity).since);
    }

    private static String why(Entity entity, Life life, Event e) {
        Entity current = Causes.current();
        boolean byPlayer = current instanceof PlayerEntity;
        if (entity instanceof LivingEntity) {
            if (((LivingEntity) entity).health <= 0) return "died";
            if (entity == despawning) return despawn((LivingEntity) entity, e);
            if (entity == converting) return "converted";
            if (entity instanceof Monster && entity.world.difficulty == 0) return "peaceful";
            if (entity instanceof CreeperEntity && Life.of(entity).fuseBy != 0 && Origin.asker() == CreeperEntity.class) return "exploded";
        } else if (entity instanceof ItemEntity) {
            ItemEntity item = (ItemEntity) entity;
            e.with("item", Who.item(item.stack));
            if (item.stack.count <= 0) {
                e.with("by", Who.entity(current));
                return "picked_up";
            }
            if (item.itemAge >= 6000) return "too_old";
            if (((ItemEntityAccess) item).blackbox$health() <= 0) {
                e.with("cause", Explosions.current() != 0 ? "explosion" : Damage.named());
                return "destroyed";
            }
        } else if (entity instanceof ArrowEntity) {
            if (((ArrowEntityAccess) entity).blackbox$inGround()) {
                if (byPlayer) e.with("by", Who.entity(current));
                return byPlayer ? "picked_up" : "stuck_too_long";
            }
            if (life.hit != null) return "hit";
        } else if (entity instanceof FishingBobberEntity) {
            return "reeled_in";
        } else if (owner(entity) != null || life.hit != null || life.block != null) {
            if (life.hit != null || life.block != null) return "hit";
        } else if (entity instanceof TntEntity) {
            if (((TntEntity) entity).fuse <= 0) return "exploded";
        } else if (entity instanceof LightningEntity) {
            return "burnt_out";
        }
        String mod = Origin.mod(Origin.asker(entity));
        if (mod != null) {
            e.with("mod", mod);
            return "mod";
        }
        Class<?> by = Origin.asker();
        boolean breaks = entity instanceof BoatEntity || entity instanceof MinecartEntity || entity instanceof PaintingEntity;
        return breaks && by != null && by.isInstance(entity) ? "broken" : "unknown";
    }

    /** The same numbers as in LivingEntity.tryDespawn. */
    private static String despawn(LivingEntity entity, Event e) {
        PlayerEntity player = Blackbox.game().player;
        double dx = player.x - entity.x, dy = player.y - entity.y, dz = player.z - entity.z, dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        e.with("dist", dist).with("waited", ((LivingLifeAccess) entity).blackbox$despawnCounter());
        return dist > 128 ? "too_far" : "bored";
    }

    /** It goes from the lists of the world: a chunk was unloaded, or somebody went around markDead. */
    public static void removed(Entity entity) {
        if (!Blackbox.live()) return;
        Life life = Life.of(entity);
        if (!life.known || life.gone) return;
        life.gone = true;
        if (life.idle && landed(entity) && !Blackbox.wants(Category.ENTITY, Level.TRACE, entity)) return;
        Blackbox.observe(() -> {
            Event e = leave(entity).because(Link.Kind.LATER, ((Born) entity).blackbox$born());
            if (!entity.dead) e.fields.put("why", "unloaded");
            else if (entity instanceof FallingBlockEntity) {
                boolean landed = landed(entity);
                e.fields.put("why", landed ? "landed" : "fell_apart");
                e.with("block", landed ? Who.block(entity.world, MathHelper.floor(entity.x), MathHelper.floor(entity.y), MathHelper.floor(entity.z)) : Who.block(((FallingBlockEntity) entity).blockId));
                if (life.idle && landed) e.level = Level.TRACE;
            }
            Causes.record(e);
        });
    }

    /** Only for a falling block that is gone. */
    private static boolean landed(Entity entity) {
        int x = MathHelper.floor(entity.x), y = MathHelper.floor(entity.y), z = MathHelper.floor(entity.z);
        return entity.dead && entity.world.isPosLoaded(x, y, z) && entity.world.getBlockId(x, y, z) == ((FallingBlockEntity) entity).blockId;
    }

    // ---- the natural spawner: how many there may be, and why nobody came

    private static final int[] FOUND = new int[SpawnGroup.values().length], MOST = new int[SpawnGroup.values().length];
    private static int counted;

    public static void counted(int entities) {
        counted = entities;
    }

    /** The game compares the two right after this. A mod may have changed the limit, so it is taken here. */
    public static void capacity(SpawnGroup group, int capacity) {
        if (!Blackbox.live()) return;
        FOUND[group.ordinal()] = counted;
        MOST[group.ordinal()] = capacity * SpawnerAccess.blackbox$chunks().size() / 256;
        if (counted > MOST[group.ordinal()] && Blackbox.recorder().tick() % 20 == 0 && Blackbox.wants(Category.ENTITY, Level.TRACE)) {
            Blackbox.observe(() -> Causes.record(nobody(group, "limit").with("there", FOUND[group.ordinal()]).with("limit", MOST[group.ordinal()])));
        }
    }

    static String limit(SpawnGroup group) {
        return FOUND[group.ordinal()] + "/" + MOST[group.ordinal()];
    }

    private static Event nobody(SpawnGroup group, String why) {
        return new Event(Level.TRACE, "entity", "no_spawn", group == null ? "world" : group.name().toLowerCase(Locale.ROOT)).with("why", why);
    }

    public static void badPlace(SpawnGroup group, World world, int x, int y, int z) {
        if (nightmare || !Blackbox.wants(Category.ENTITY, Level.TRACE, x, y, z)) return;
        Blackbox.observe(() -> Causes.record(nobody(group, "place").with("block", Who.block(world, x, y, z)).with("under", Who.block(world, x, y - 1, z))));
    }

    /** Within 24 blocks of a player or of the world's spawn point nobody appears. */
    public static void tooNear(World world, double x, double y, double z, PlayerEntity player) {
        if (!Blackbox.wants(Category.ENTITY, Level.TRACE, x, y, z)) return;
        Blackbox.observe(() -> {
            Vec3i point = world.getSpawnPos();
            double dx = x - point.x, dy = y - point.y, dz = z - point.z;
            if (player != null) Causes.record(nobody(null, "near_player").with("at", Who.at(x, y, z)).with("player", Who.entity(player)));
            else if (dx * dx + dy * dy + dz * dz < 576) Causes.record(nobody(null, "near_spawn_point").with("at", Who.at(x, y, z)));
        });
    }

    /** The mob itself refused: light, grass under it, somebody in the way, or it threw its dice. */
    public static void refused(LivingEntity mob) {
        if (!Blackbox.wants(Category.ENTITY, Level.TRACE, mob.x, mob.y, mob.z)) return;
        Blackbox.observe(() -> Causes.record(nobody(null, "mob_refused").with("mob", Who.kind(mob)).with("at", Who.at(mob.x, mob.y, mob.z))
                .with("light", light(mob.world, mob.x, mob.y, mob.z))));
    }
}
