package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.thrown.EggEntity;
import net.minecraft.entity.projectile.thrown.SnowballEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import static testkit.CauseScenarios.*;
import static testkit.Scenario.*;

/** Every kind of damage: hurts (one after another), lava (ten hits in a row), death, crash. */
final class HurtScenarios {
    private static final String[] STEPS = {"fall", "fire", "lava", "suffocation", "drowning", "cactus", "void", "lightning", "mob_attack",
            "arrow", "snowball", "egg", "hook", "fireball", "explosion", "player_attack", "armor", "unknown", "health_written"};
    private static final int FIRST = 30, LONG = 70;

    private HurtScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        switch (name) {
            case "hurts" -> {
                mc.options.difficulty = 2;
                if (t == 7) mc.world.setTime(18000);
                int n = (t - FIRST) / LONG, at = (t - FIRST) % LONG;
                if (t < FIRST) return true;
                if (n >= STEPS.length) {
                    if (at == 60) mc.scheduleStop();
                    return true;
                }
                if (at == 0) {
                    clear(mc);
                    say("step t=" + recorder("tick") + " " + STEPS[n]);
                }
                if (at >= 10) step(mc, p, STEPS[n], at - 10);
            }
            case "lava" -> {
                if (t == 40) {
                    p.health = 200; // enough for ten hits
                    pit(mc, Block.LAVA.id);
                }
                if (t == 150) {
                    say("health " + p.health);
                    pit(mc, Block.WATER.id);
                }
                if (t == 300) mc.scheduleStop();
            }
            case "death" -> {
                if (t == 40) place(p, Y + 41);
                if (t == 120) p.respawn();
                if (t == 220) mc.scheduleStop();
            }
            case "crash" -> {
                if (t == 60) throw new IllegalStateException("crash made by a test, in " + System.getProperty("user.home"));
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void clear(Minecraft mc) {
        for (Object e : mc.world.entities.toArray()) {
            if (e != mc.player && mc.player.getSquaredDistance((net.minecraft.entity.Entity) e) < 900) ((net.minecraft.entity.Entity) e).markDead();
        }
        platform(mc, 10);
        mc.player.fireTicks = 0;
        mc.player.inventory.armor[2] = null;
        hold(mc.player, null);
        place(mc.player, Y + 1);
        mc.player.heal(20);
    }

    /** One block of liquid at the feet, walled in so that it does not run away. */
    private static void pit(Minecraft mc, int liquid) {
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) mc.world.setBlock(X + d[0], Y + 1, Z + d[1], Block.STONE.id);
        mc.world.setBlock(X, Y + 1, Z, liquid);
    }

    private static void step(Minecraft mc, ClientPlayerEntity p, String name, int at) {
        double x = X + 0.5, z = Z + 0.5;
        switch (name) {
            case "fall" -> {
                if (at == 0) place(p, Y + 7);
            }
            case "fire" -> { // then it burns on
                if (at == 0) mc.world.setBlock(X, Y + 1, Z, Block.FIRE.id);
                if (at == 25) mc.world.setBlock(X, Y + 1, Z, 0); // it takes a second to catch fire
                if (at == 55) p.fireTicks = 0;
            }
            case "lava" -> {
                if (at == 0) pit(mc, Block.LAVA.id);
                if (at == 2) mc.world.setBlock(X, Y + 1, Z, 0);
                if (at == 5) p.fireTicks = 0;
            }
            case "suffocation" -> {
                if (at == 0) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) mc.world.setBlock(X + dx, Y + 2, Z + dz, Block.STONE.id);
            }
            case "drowning" -> {
                if (at == 0) {
                    for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 1; dy <= 3; dy++)
                        mc.world.setBlock(X + dx, Y + dy, Z + dz, dx == 0 && dz == 0 ? Block.WATER.id : Block.GLASS.id);
                }
                if (at == 5) p.air = 5; // the rest of fifteen seconds
            }
            case "cactus" -> {
                if (at == 0) {
                    mc.world.setBlock(X + 1, Y, Z, Block.SAND.id);
                    mc.world.setBlock(X + 1, Y + 1, Z, Block.CACTUS.id);
                    p.setPosition(X + 0.75, Y + 1 + 1.63, z);
                }
            }
            case "void" -> {
                if (at == 0) p.setPosition(x, -70, z);
                if (at == 3) place(p, Y + 1);
            }
            case "lightning" -> {
                if (at == 0) mc.world.spawnGlobalEntity(new LightningEntity(mc.world, x + 1, Y + 1, z));
                if (at == 12) p.fireTicks = 0;
            }
            case "mob_attack" -> {
                if (at == 0) spawn(mc, new ZombieEntity(mc.world), x, z + 0.9); // reaches 2 blocks from its feet to the player's eyes
            }
            case "arrow" -> {
                if (at == 0) shoot(mc, new ArrowEntity(mc.world, x, Y + 2, z + 4));
            }
            case "snowball" -> {
                if (at == 0) shoot(mc, new SnowballEntity(mc.world, x, Y + 2, z + 4));
            }
            case "egg" -> {
                if (at == 0) shoot(mc, new EggEntity(mc.world, x, Y + 2, z + 4));
            }
            case "hook" -> { // thrown by the player at a pig
                if (at == 0) spawn(mc, new PigEntity(mc.world), x, z + 3);
                if (at == 2) {
                    hold(p, new ItemStack(Item.FISHING_ROD));
                    look(p, 0, 15);
                }
                if (at == 5) click(mc, 1);
            }
            case "fireball" -> {
                if (at == 0) {
                    FireballEntity ball = new FireballEntity(mc.world, x, Y + 2, z + 4, 0, 0, -1);
                    if (!mc.world.spawnEntity(ball)) say("FAILED fireball");
                }
                if (at == 40) p.fireTicks = 0;
            }
            case "explosion" -> {
                if (at == 0) mc.world.createExplosion(null, x, Y + 1.5, z + 3, 2);
            }
            case "player_attack" -> {
                if (at == 0) spawn(mc, new PigEntity(mc.world), x, z + 2);
                if (at == 2) look(p, 0, 35);
                if (at == 5) click(mc, 0);
            }
            case "armor" -> {
                if (at == 0) {
                    p.inventory.armor[2] = new ItemStack(Item.DIAMOND_CHESTPLATE);
                    spawn(mc, new ZombieEntity(mc.world), x, z + 0.9); // reaches 2 blocks from its feet to the player's eyes
                }
            }
            case "unknown" -> {
                if (at == 0) p.damage(null, 3);
            }
            case "health_written" -> {
                if (at == 0) p.health = 15;
            }
            default -> say("FAILED no step " + name);
        }
    }

    private static void shoot(Minecraft mc, net.minecraft.entity.Entity e) {
        e.velocityZ = -1;
        e.velocityY = 0.1;
        if (!mc.world.spawnEntity(e)) say("FAILED spawn " + e);
    }
}
