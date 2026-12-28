package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.entity.vehicle.MinecartEntity;

import static testkit.CauseScenarios.*;
import static testkit.Scenario.*;

/** Movement: moves (ordinary, must raise no alarm), shift and hole (wrong ones, must raise it), stand and lit (as long as asked). */
final class MoveScenarios {
    private static final String[] STEPS = {"run", "ice", "stairs", "ladder", "water", "boat", "minecart", "piston", "web", "bed", "fly"};
    private static final int FIRST = 30, LONG = 130;
    private static Entity ride;
    private static long floorAsked, floorGone;

    private MoveScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        switch (name) {
            case "moves" -> {
                int n = (t - FIRST) / LONG, at = (t - FIRST) % LONG;
                if (t < FIRST) return true;
                if (n >= STEPS.length) {
                    mc.scheduleStop();
                    return true;
                }
                if (at == 0) {
                    p.releaseAllKeys();
                    platform(mc, 14);
                    place(p, Y + 1);
                    look(p, 0, 0);
                    hold(p, null);
                    say("step t=" + recorder("tick") + " " + STEPS[n]);
                }
                if (at >= 5) step(mc, p, STEPS[n], at - 5);
            }
            case "shift" -> {
                if (t == 60) p.setPosition(p.x + 3, p.y, p.z);
                if (t == 160) { // past setPosition, as a foreign thread or a careless mod would
                    p.x += 3;
                    p.boundingBox.translate(3, 0, 0);
                }
                if (t == 260) p.velocityX = -4;
                if (t == 360) { // a hair, enough to stop the floor from holding
                    p.y -= 1e-9;
                    p.boundingBox.translate(0, -1e-9, 0);
                }
                if (t == 460) mc.scheduleStop();
            }
            case "hole" -> { // for one tick stone has no height, as if another thread had touched its bounds
                if (t == 60) Block.STONE.setBoundingBox(0, 0, 0, 1, 0, 1);
                if (t == 61) Block.STONE.setBoundingBox(0, 0, 0, 1, 1, 1);
                if (t == 160) mc.scheduleStop();
            }
            case "lit" -> { // standing still while lamps blink four chunks away
                for (int[] c : new int[][]{{4, 0}, {-4, 0}, {0, 4}, {0, -4}}) {
                    if (t > 40) mc.world.setBlock(X + c[0] * 16, 90 + t / 2 % 8, Z + c[1] * 16, t % 2 == 0 ? Block.GLOWSTONE.id : 0);
                }
                if (t % 100 == 0) {
                    place(p, Y + 1);
                    p.heal(20);
                }
                for (long until = System.nanoTime() + 15_000_000; t > 40 && System.nanoTime() < until; floorAsked++) {
                    if (mc.world.getBlockId(X, Y, Z) != Block.STONE.id) floorGone++;
                }
                if (t == Integer.getInteger("testkit.ticks", 1000)) {
                    say("the floor was asked for " + floorAsked + " times, gone " + floorGone);
                    Lookups.report();
                    mc.scheduleStop();
                }
            }
            case "fly" -> { // new terrain every tick: chunks are loaded and dropped while the light thread looks them up
                double along = Math.toRadians(Integer.getInteger("testkit.heading", 0));
                p.setPosition(X + t * Math.cos(along), 120, Z + t * Math.sin(along));
                p.velocityY = 0;
                if (t == Integer.getInteger("testkit.ticks", 900)) {
                    Lookups.report();
                    mc.scheduleStop();
                }
            }
            case "stand" -> {
                if (t > 6 && mc.world.getTime() % 24000 > 11000) mc.world.setTime(6000);
                if (t % 200 == 0) place(p, Y + 1);
                if (t == Integer.getInteger("testkit.ticks", 1000)) {
                    Lookups.report();
                    mc.scheduleStop();
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void key(ClientPlayerEntity p, int code, boolean down) {
        p.updateKey(code, down);
    }

    private static void fill(Minecraft mc, int x1, int y1, int z1, int x2, int y2, int z2, int block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) mc.world.setBlock(X + x, Y + y, Z + z, block);
    }

    private static void step(Minecraft mc, ClientPlayerEntity p, String name, int at) {
        int forward = mc.options.forwardKey.code, jump = mc.options.jumpKey.code;
        switch (name) {
            case "run", "ice" -> { // in a circle, jumping half the time
                if (at == 0 && name.equals("ice")) fill(mc, -14, 0, -14, 14, 0, 14, Block.ICE.id);
                if (at == 1) key(p, forward, true);
                if (at % 40 == 20) key(p, jump, at % 80 == 20);
                p.yaw += 5;
            }
            case "stairs" -> { // up over stairs and slabs, down a step
                if (at == 0) {
                    fill(mc, 0, 1, 2, 0, 1, 2, Block.SLAB.id);
                    fill(mc, 0, 1, 3, 0, 1, 3, Block.COBBLESTONE.id);
                    mc.world.setBlock(X, Y + 2, Z + 4, Block.COBBLESTONE_STAIRS.id, 2);
                    fill(mc, 0, 1, 4, 0, 1, 7, Block.COBBLESTONE.id);
                    fill(mc, 0, 2, 5, 0, 2, 6, Block.COBBLESTONE.id);
                }
                if (at == 1) key(p, forward, true);
            }
            case "ladder" -> {
                if (at == 0) {
                    fill(mc, 0, 1, 2, 0, 4, 2, Block.STONE.id);
                    for (int y = 1; y <= 4; y++) mc.world.setBlock(X, Y + y, Z + 1, Block.LADDER.id, 2);
                }
                if (at == 2) key(p, forward, true);
                if (at == 60) p.releaseAllKeys(); // slides down
            }
            case "water" -> {
                if (at == 0) {
                    fill(mc, -3, 1, -3, 3, 3, 3, Block.GLASS.id);
                    fill(mc, -2, 1, -2, 2, 3, 2, Block.WATER.id);
                }
                if (at == 5) key(p, forward, true);
                if (at % 50 == 10) key(p, jump, true);
                if (at % 50 == 40) key(p, jump, false);
                p.yaw += 4;
            }
            case "boat" -> {
                if (at == 0) {
                    fill(mc, -2, 1, -2, 2, 1, 12, Block.GLASS.id);
                    fill(mc, -1, 1, -1, 1, 1, 11, Block.WATER.id);
                }
                if (at == 10) ride = spawn(mc, new BoatEntity(mc.world, X + 0.5, Y + 1.6, Z + 1.5), X + 0.5, Y + 2.2, Z + 1.5);
                if (at == 25) ride.interact(p);
                if (at == 30) key(p, forward, true);
                if (at == 100) ride.interact(p);
            }
            case "minecart" -> {
                if (at == 0) {
                    fill(mc, 0, 1, 0, 0, 1, 12, Block.RAIL.id);
                    ride = spawn(mc, new MinecartEntity(mc.world, X + 0.5, Y + 1.5, Z + 0.5, 0), X + 0.5, Y + 1.5, Z + 0.5);
                }
                if (at == 10) {
                    ride.interact(p);
                    ride.velocityZ = 0.4;
                }
                if (at == 100) ride.interact(p);
            }
            case "piston" -> { // sideways, then up
                if (at == 0) mc.world.setBlock(X, Y + 1, Z - 1, Block.PISTON.id, 3);
                if (at == 10 || at == 90) mc.world.setBlock(X, at == 10 ? Y + 1 : Y, at == 10 ? Z - 2 : Z - 1, Block.LIT_REDSTONE_TORCH.id);
                if (at == 60) {
                    fill(mc, 0, 1, -2, 0, 1, -1, 0);
                    fill(mc, 0, 1, 0, 0, 1, 0, 0);
                    mc.world.setBlock(X, Y, Z, Block.PISTON.id, 1);
                    place(p, Y + 1);
                }
            }
            case "web" -> {
                if (at == 0) fill(mc, 0, 1, 2, 0, 2, 3, Block.COBWEB.id);
                if (at == 2) key(p, forward, true);
            }
            case "bed" -> {
                if (at == 0) {
                    mc.world.setBlock(X, Y + 1, Z + 1, Block.BED.id, 0);
                    mc.world.setBlock(X, Y + 1, Z + 2, Block.BED.id, 8);
                    mc.world.setTime(mc.world.getTime() / 24000 * 24000 + 14000);
                }
                if (at == 30) say("sleep " + p.trySleep(X, Y + 1, Z + 2));
                if (at == 80) p.wakeUp(true, true, false);
            }
            case "fly" -> { // BHCreative
                if (at == 0) p.setPosition(p.x, p.y + 3, p.z);
                if (at == 1) creative(p, true);
                if (at == 3) key(p, forward, true);
                p.yaw += 5;
                if (at == 110) creative(p, false);
            }
            default -> say("FAILED no step " + name);
        }
    }

    private static void creative(ClientPlayerEntity p, boolean on) {
        try {
            p.getClass().getMethod("creative_setCreative", boolean.class).invoke(p, on);
            p.getClass().getMethod("creative_setFlying", boolean.class).invoke(p, on);
        } catch (ReflectiveOperationException e) {
            say("FAILED creative: " + e);
        }
    }
}
