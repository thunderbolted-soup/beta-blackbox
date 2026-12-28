package testkit;

import blackbox.core.Category;
import blackbox.core.Level;
import blackbox.core.Levels;
import net.minecraft.block.Block;
import net.minecraft.block.entity.DispenserBlockEntity;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.mob.*;
import net.minecraft.entity.passive.*;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import testkit.mixin.EntityRandom;
import testkit.mixin.LivingEntityFields;

import java.util.ArrayList;
import java.util.List;

import static testkit.CauseScenarios.*;
import static testkit.LevelScenarios.levels;
import static testkit.Scenario.*;

/**
 * Mobs: hunt (a zombie finds the player, comes, hits and is killed), walls (one that cannot see, one that
 * cannot come, one that comes only near), peace (nobody is after anybody), origins (every way to appear and to go),
 * states (wolf, sheep, pig, creeper, pigman, cow), shooters (creeper, ghast, spider), twin (the same with recording on and off).
 */
final class MobScenarios {
    private static final List<LivingEntity> MOBS = new ArrayList<>();
    private static Entity one, two;
    private static long hash = 17;

    private MobScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        switch (name) {
            case "hunt" -> hunt(mc, p, t);
            case "walls" -> walls(mc, p, t);
            case "peace" -> {
                mc.options.difficulty = 2;
                if (t == 30) {
                    for (int i = 0; i < 8; i++) spawn(mc, i % 2 == 0 ? new PigEntity(mc.world) : new ChickenEntity(mc.world), X - 6 + i * 1.8, Z + 4);
                    spawn(mc, new WolfEntity(mc.world), X + 0.5, Z - 5);
                    spawn(mc, new PigZombieEntity(mc.world), X + 5.5, Z - 5);
                }
                if (t == 400) save("key");
                if (t == 420) mc.scheduleStop();
            }
            case "origins" -> origins(mc, p, t);
            case "states" -> states(mc, p, t);
            case "shooters" -> shooters(mc, p, t);
            case "twin" -> twin(mc, p, t);
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void night(Minecraft mc, int t) {
        mc.options.difficulty = 2;
        if (t == 7) mc.world.setTime(18000);
    }

    private static void face(ClientPlayerEntity p, Entity at) {
        double dx = at.x - p.x, dz = at.z - p.z, dy = at.boundingBox.minY + at.height / 2 - p.y;
        look(p, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
    }

    /** To the last bit, to compare with what was recorded. */
    private static void where(Entity e) {
        say("at " + recorder("tick") + " " + e.id + " " + Double.toHexString(e.x) + " " + Double.toHexString(e.y) + " " + Double.toHexString(e.z));
    }

    // ---- hunting

    private static void hunt(Minecraft mc, ClientPlayerEntity p, int t) {
        night(mc, t);
        if (t == 30) for (int y = Y + 1; y < Y + 3; y++) for (int z = Z - 1; z <= Z; z++) for (int x = X - 1; x <= X + 1; x++) { // a niche, or the hits push the player over the edge
            if (x != X || z != Z) mc.world.setBlock(x, y, z, Block.STONE.id);
        }
        if (t == 40) {
            one = spawn(mc, new ZombieEntity(mc.world), X + 0.5, Z + 8.5);
            say("zombie#" + one.id);
        }
        if (t > 40 && !one.dead) where(one); // before this tick: what the last one left
        if (p.health < 8) p.heal(20);
        if (t >= 500 && t % 12 == 0 && !one.dead && ((LivingEntity) one).health > 0) {
            hold(p, new ItemStack(Item.DIAMOND_SWORD));
            face(p, one);
        }
        if (t >= 500 && t % 12 == 2 && !one.dead) click(mc, 0);
        if (t == 640) say("zombie dead=" + one.dead);
        if (t == 650) save("key");
        if (t == 660) mc.scheduleStop();
    }

    /** A cell around this block: walls of two blocks, or a block and a slab that one can look over but not step on. */
    private static void cell(Minecraft mc, int x, int z, int upper) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            mc.world.setBlock(x + dx, Y + 1, z + dz, upper == 0 ? 0 : Block.STONE.id);
            mc.world.setBlock(x + dx, Y + 2, z + dz, upper);
        }
    }

    private static void walls(Minecraft mc, ClientPlayerEntity p, int t) {
        night(mc, t);
        if (p.health < 8) p.heal(20);
        if (t == 20) cell(mc, X, Z + 6, Block.STONE.id);
        if (t == 30) {
            one = spawn(mc, new ZombieEntity(mc.world), X + 0.5, Z + 6.5);
            say("t=" + recorder("tick") + " behind a wall zombie#" + one.id);
        }
        if (t == 130) {
            say("t=" + recorder("tick") + " wall open");
            cell(mc, X, Z + 6, 0);
        }
        if (t == 230) {
            one.markDead();
            cell(mc, X, Z + 6, Block.SLAB.id);
        }
        if (t == 240) {
            one = spawn(mc, new ZombieEntity(mc.world), X + 0.5, Z + 6.5);
            say("t=" + recorder("tick") + " sees but is locked in zombie#" + one.id);
        }
        if (t == 340) {
            one.markDead();
            cell(mc, X, Z + 6, 0);
            cell(mc, X, Z, Block.SLAB.id);
            place(p, Y + 1);
        }
        if (t == 350) {
            one = spawn(mc, new ZombieEntity(mc.world), X + 0.5, Z + 8.5);
            say("t=" + recorder("tick") + " the player is locked in zombie#" + one.id);
        }
        if (t == 450) save("key");
        if (t == 460) mc.scheduleStop();
    }

    // ---- coming and going

    private static void origins(Minecraft mc, ClientPlayerEntity p, int t) {
        if (t < 900) night(mc, t); // then peaceful
        if (p.health < 12) p.heal(20);
        double x = X + 0.5, z = Z + 0.5;
        if (t % 20 == 0) say("step " + t + " t=" + recorder("tick"));
        switch (t) {
            case 20 -> {
                mc.world.setBlock(X + 6, Y + 1, Z + 6, Block.SPAWNER.id);
                MobSpawnerBlockEntity s = (MobSpawnerBlockEntity) mc.world.getBlockEntity(X + 6, Y + 1, Z + 6);
                s.setSpawnedEntityId("PigZombie");
                s.spawnDelay = 1;
            }
            case 60 -> mc.world.setBlock(X + 6, Y + 1, Z + 6, 0);
            case 64 -> { // a boat on dry land
                hold(p, new ItemStack(Item.BOAT));
                look(p, 180, 45);
                click(mc, 1);
            }
            case 70 -> {
                for (Object e : mc.world.entities.toArray()) if (e instanceof BoatEntity) for (int i = 0; i < 5; i++) ((BoatEntity) e).damage(p, 10);
            }
            case 80, 100 -> { // killed to exactly zero, and below it
                SlimeEntity slime = spawn(mc, new SlimeEntity(mc.world), x + 4, z - 5);
                slime.setSize(2);
                slime.damage(p, t == 80 ? 4 : 9);
            }
            case 140 -> {
                for (LivingEntity s : all(mc, SlimeEntity.class)) s.markDead();
                spawn(mc, new PigEntity(mc.world), x - 5, z - 5);
                mc.world.spawnGlobalEntity(new LightningEntity(mc.world, x - 5, Y + 1, z - 5));
            }
            case 160, 163, 166, 169, 172, 175, 178, 181, 184, 187, 190, 193, 196, 199, 202, 205, 208, 211, 214, 217 -> {
                hold(p, new ItemStack(Item.EGG, 16));
                look(p, 90, 20);
                click(mc, 1);
            }
            case 240 -> {
                for (LivingEntity s : all(mc, ChickenEntity.class)) s.markDead();
                ChickenEntity chicken = spawn(mc, new ChickenEntity(mc.world), x + 3, z + 5);
                chicken.eggLayTime = 3;
            }
            case 260 -> { // too old, into lava, to the player
                ItemEntity old = item(mc, x + 7, z);
                old.itemAge = 5990;
                mc.world.setBlock(X - 7, Y, Z, Block.LAVA.id);
                item(mc, X - 7 + 0.5, z);
                item(mc, x, z).pickupDelay = 5;
            }
            case 300 -> { // lands, falls on a torch
                spawnAt(mc, new FallingBlockEntity(mc.world, x + 3, Y + 4, z - 3, Block.SAND.id));
                mc.world.setBlock(X + 5, Y + 1, Z - 3, Block.TORCH.id);
                spawnAt(mc, new FallingBlockEntity(mc.world, x + 5, Y + 4, z - 3, Block.SAND.id));
                mc.world.setBlock(X - 3, Y + 4, Z - 3, Block.SAND.id);
            }
            case 340 -> {
                TntEntity tnt = new TntEntity(mc.world, x - 9, Y + 1.5, z - 9);
                tnt.fuse = 5;
                spawnAt(mc, tnt);
            }
            case 380 -> {
                PigEntity pig = spawn(mc, new PigEntity(mc.world), x, z + 6);
                pig.yaw = 0;
                arrow(mc, p, x, z + 3); // at the pig
                arrow(mc, p, x + 4, z + 8); // over the edge or into the floor
                mc.world.setBlock(X - 5, Y + 1, Z + 9, Block.STONE.id);
                arrow(mc, null, x - 5, z + 6);
            }
            case 420 -> {
                mc.world.setBlock(X + 3, Y + 1, Z + 3, Block.DISPENSER.id);
                ((DispenserBlockEntity) mc.world.getBlockEntity(X + 3, Y + 1, Z + 3)).setStack(0, new ItemStack(Item.ARROW, 1));
                ((DispenserBlockEntity) mc.world.getBlockEntity(X + 3, Y + 1, Z + 3)).setStack(1, new ItemStack(Item.BONE, 1));
                mc.world.setBlock(X + 4, Y + 1, Z + 3, Block.LEVER.id);
                mc.world.setBlockMeta(X + 4, Y + 1, Z + 3, 13); // on the floor and pulled; a torch would turn to the dispenser and not power it
            }
            case 430, 435 -> { // its own block tick waits behind the thousands of a new world
                say("dispenser powered=" + mc.world.isPowered(X + 3, Y + 1, Z + 3));
                Block.DISPENSER.onTick(mc.world, X + 3, Y + 1, Z + 3, mc.world.random);
            }
            case 440 -> { // the next chunk goes and comes back with a pig in it
                say("pig to unload #" + spawn(mc, new PigEntity(mc.world), 17.5, z - 8).id);
                mc.world.getChunkFromPos(17, Z - 8).unload();
            }
            case 445 -> { // the way a chunk comes from the disk: the pig is put into it, then the chunk into the world
                PigEntity pig = new PigEntity(mc.world);
                pig.setPositionAndAnglesKeepPrevAngles(17.5, Y + 1.01, z - 8, 0, 0);
                mc.world.getChunkFromPos(17, Z - 8).addEntity(pig);
                mc.world.getChunkFromPos(17, Z - 8).load();
                say("pig loaded #" + pig.id);
            }
            case 460 -> {
                hold(p, new ItemStack(Block.WOOL, 3));
                p.dropSelectedItem();
                for (LivingEntity s : all(mc, PigEntity.class)) if (s.y > Y) s.damage(p, 50);
            }
            case 480 -> { // forty blocks away, where a mob gets bored
                for (int bx = 0; bx < 10; bx++) for (int bz = 0; bz < 10; bz++) mc.world.setBlock(X + 45 + bx, Y, Z + bz, Block.STONE.id);
                for (int i = 0; i < 60; i++) {
                    ZombieEntity zombie = spawn(mc, new ZombieEntity(mc.world), X + 46 + i % 8, Z + 1 + i / 8);
                    ((LivingEntityFields) zombie).testkit$waited(700);
                }
                ZombieEntity high = new ZombieEntity(mc.world);
                high.setPositionAndAnglesKeepPrevAngles(x, Y + 160, z, 0, 0); // further than 128
                spawnAt(mc, high);
            }
            case 890 -> say("monsters left " + all(mc, MonsterEntity.class).size());
            case 940 -> {
                platform(mc, 2);
                p.setPosition(X + 900.5, Y + 30, Z + 0.5); // chunks behind are unloaded
            }
            case 1000 -> save("key");
            case 1010 -> mc.scheduleStop();
            default -> {
            }
        }
    }

    private static void spawnAt(Minecraft mc, Entity e) {
        if (!mc.world.spawnEntity(e)) say("FAILED spawn " + e);
    }

    private static ItemEntity item(Minecraft mc, double x, double z) {
        ItemEntity e = new ItemEntity(mc.world, x, Y + 1.3, z, new ItemStack(Item.BONE, 1));
        e.velocityX = e.velocityZ = 0;
        spawnAt(mc, e);
        return e;
    }

    private static void arrow(Minecraft mc, LivingEntity owner, double x, double z) {
        ArrowEntity a = new ArrowEntity(mc.world, x, Y + 1.6, z);
        a.owner = owner;
        a.velocityZ = 0.9;
        spawnAt(mc, a);
    }

    private static <T extends LivingEntity> List<T> all(Minecraft mc, Class<T> kind) {
        List<T> found = new ArrayList<>();
        for (Object e : mc.world.entities) if (kind.isInstance(e)) found.add(kind.cast(e));
        return found;
    }

    // ---- becoming

    private static void use(ClientPlayerEntity p, Entity on, ItemStack with) {
        hold(p, with);
        face(p, on);
        p.interact(on);
    }

    private static void states(Minecraft mc, ClientPlayerEntity p, int t) {
        night(mc, t);
        if (p.health < 12) p.heal(20);
        double x = X + 0.5, z = Z + 0.5;
        if (t == 20) {
            one = spawn(mc, new WolfEntity(mc.world), x + 2, z);
            say("wolf#" + one.id);
        }
        if (t >= 30 && t < 200 && t % 5 == 0 && !((WolfEntity) one).isTamed()) use(p, one, new ItemStack(Item.BONE, 8));
        if (t == 210 || t == 220) use(p, one, null); // up and down again
        if (t == 225) use(p, one, null);
        if (t == 230) {
            two = spawn(mc, new SheepEntity(mc.world), x - 2, z);
            use(p, two, new ItemStack(Item.DYE, 4, 1));
            use(p, two, new ItemStack(Item.SHEARS));
            ((SheepEntity) two).setSheared(false); // what a mod with growing wool does
        }
        if (t == 250) {
            two = spawn(mc, new PigEntity(mc.world), x - 2, z + 2);
            use(p, two, new ItemStack(Item.SADDLE));
            two = spawn(mc, new CowEntity(mc.world), x - 2, z - 2);
            use(p, two, new ItemStack(Item.BUCKET));
            use(p, two, null); // no bucket: nothing
        }
        if (t == 270) {
            two = spawn(mc, new CreeperEntity(mc.world), x + 9, z + 9);
            two.onStruckByLightning(new LightningEntity(mc.world, x + 9, Y + 30, z + 9));
        }
        if (t == 272) two.markDead();
        if (t == 280) { // the tame wolf goes for the one its owner hits, then for the one that hits its owner
            two = spawn(mc, new PigZombieEntity(mc.world), x, z + 1.8);
            spawn(mc, new PigZombieEntity(mc.world), x + 3, z + 6);
        }
        if (t == 285) {
            hold(p, null);
            face(p, two);
            click(mc, 0);
        }
        if (t == 400) for (LivingEntity e : all(mc, PigZombieEntity.class)) e.markDead();
        if (t == 410) { // a pack
            two = spawn(mc, new WolfEntity(mc.world), x, z - 2);
            spawn(mc, new WolfEntity(mc.world), x + 5, z - 6);
        }
        if (t == 415) two.damage(p, 1);
        if (t == 500) save("key");
        if (t == 510) mc.scheduleStop();
    }

    // ---- shooting and exploding

    private static void shooters(Minecraft mc, ClientPlayerEntity p, int t) {
        night(mc, t);
        if (p.health < 100) p.health = 200; // the explosion would kill, and then nobody has a target
        double x = X + 0.5, z = Z + 0.5;
        if (t == 20) {
            one = spawn(mc, new CreeperEntity(mc.world), x, z + 4);
            say("creeper#" + one.id);
        }
        if (t > 20 && t < 80 && ((LivingEntity) one).attackCooldown >= 0 && one.getDistance(p) < 2.6) { // away from it, so that it stops
            p.setPosition(x, Y + 1 + 1.63, one.z > z ? z - 9 : z + 9);
        }
        if (t == 80) place(p, Y + 1);
        if (t == 200) {
            say("creeper dead=" + one.dead);
            platform(mc, 10);
            place(p, Y + 1);
            one = spawn(mc, new SpiderEntity(mc.world), x, z + 7);
            say("spider#" + one.id);
        }
        if (t == 290) for (int i = 0; i < 8; i++) spawn(mc, new SpiderEntity(mc.world), x - 7 + i * 2, z + 6); // one tick in a hundred
        if (t == 300) mc.world.setTime(6000);
        if (t > 200 && t < 420 && t % 5 == 0) place(p, Y + 1); // or they push the player off, out of sight
        if (t == 420) {
            for (LivingEntity e : all(mc, SpiderEntity.class)) e.markDead();
            mc.world.setTime(18000);
            GhastEntity ghast = new GhastEntity(mc.world);
            ghast.setPositionAndAnglesKeepPrevAngles(x, Y + 8, z + 30, 0, 0);
            spawnAt(mc, ghast);
            one = ghast;
            say("ghast#" + ghast.id);
        }
        if (t == 660) save("key");
        if (t == 670) mc.scheduleStop();
    }

    // ---- does the recorder change anything

    /** Forty mobs with known dice around the player. Prints a number made of every bit of where they are, each tick. */
    private static void twin(Minecraft mc, ClientPlayerEntity p, int t) {
        night(mc, t);
        if (t == 1) {
            set("recording", !"off".equals(System.getProperty("testkit.recording")));
            set("saveOnDamage", false);
            if ("trace".equals(System.getProperty("testkit.recording"))) {
                Levels all = Levels.NORMAL;
                String only = System.getProperty("testkit.trace", ""); // some of the categories, or all
                for (Category c : Category.values()) if (only.isEmpty() || only.contains(c.id)) all = all.with(c, Level.DEBUG, Level.TRACE);
                levels(all);
            }
        }
        if (t == 100) for (int i = 0; i < 12; i++) mc.world.setBlock(X - 8 + i * 5 % 17, Y + 1, Z - 8 + i * 7 % 17, i % 2 == 0 ? Block.STONE.id : Block.FENCE.id);
        if (t == 200) {
            place(p, Y + 1);
            for (Object e : mc.world.entities.toArray()) if (e != p) ((Entity) e).markDead();
        }
        if (t == 202) {
            for (int i = 0; i < 40; i++) {
                LivingEntity mob = i % 2 == 0 ? new ZombieEntity(mc.world) : i % 8 == 1 ? new SpiderEntity(mc.world) // a slime throws dice while it is made, before we can seed them
                        : i % 8 == 5 ? new PigEntity(mc.world) : new ChickenEntity(mc.world);
                spawn(mc, mob, X - 8 + i % 8 * 2.1, Z - 8 + i / 8 * 4);
                ((EntityRandom) mob).testkit$random().setSeed(1000 + i);
                mob.yaw = mob.prevYaw = mob.bodyYaw = i * 9;
                MOBS.add(mob);
            }
        }
        if (t <= 202) return;
        p.health = 20;
        for (LivingEntity mob : MOBS) {
            for (double d : new double[]{mob.x, mob.y, mob.z, mob.velocityX, mob.velocityY, mob.velocityZ, mob.yaw, mob.pitch, mob.health}) hash = hash * 31 + Double.doubleToLongBits(d);
        }
        if (t < 280) {
            StringBuilder s = new StringBuilder("each " + t + " p=" + Double.toHexString(p.x) + "," + Double.toHexString(p.z) + " light=" + light(mc));
            for (LivingEntity mob : MOBS) s.append(' ').append(mob.getClass().getSimpleName().charAt(0)).append(Integer.toHexString(java.util.Objects.hash(mob.x, mob.y, mob.z, mob.velocityX, mob.velocityZ, mob.yaw, mob.health)));
            say(s.toString());
        }
        if (t % 50 == 0) say("twin " + t + " " + Long.toHexString(hash) + " light=" + light(mc) + " player " + p.x + " " + p.z + " alive " + MOBS.stream().filter(LivingEntity::isAlive).count());
        if (t == 900) mc.scheduleStop();
    }

    /** Counted once a frame and partly in the background: a run can end up with other light, and mobs look for dark places. */
    private static String light(Minecraft mc) {
        int sum = 0;
        for (int x = X - 16; x <= X + 16; x++) for (int z = Z - 16; z <= Z + 16; z++) for (int y = Y - 6; y < Y + 6; y++) sum = sum * 31 + mc.world.getLightLevel(x, y, z);
        return Integer.toHexString(sum);
    }
}
