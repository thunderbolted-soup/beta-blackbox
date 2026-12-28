package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import testkit.mixin.MinecraftInvoker;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import static testkit.Scenario.*;

/** Causal graph: tnt | sand | arrow | crowd | old */
final class CauseScenarios {
    private static final List<WeakReference<Entity>> CROWD = new ArrayList<>();

    private CauseScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        switch (name) {
            case "tnt" -> {
                if (t == 20 || t == 40) {
                    mc.world.setBlock(X, Y + 1, Z + 2, Block.TNT.id);
                    hold(p, t == 20 ? null : new ItemStack(Item.FLINT_AND_STEEL));
                    look(p, 0, 37);
                }
                if (t == 25 || t == 45) click(mc, 0); // bare hand: only an item falls out
                if (t == 60) p.setPosition(X + 0.5, Y + 1 + 1.63, Z - 3.5);
                if (t == 230) mc.scheduleStop();
            }
            case "sand" -> {
                // a new world has thousands of block ticks waiting and does a thousand per tick
                if (t == 200) {
                    mc.world.setBlock(X, Y + 2, Z + 2, Block.STONE.id);
                    hold(p, new ItemStack(Block.SAND, 8));
                    look(p, 0, 5);
                }
                if (t == 205) click(mc, 1); // in the air: falls three ticks later
                if (t == 240) look(p, 180, 60);
                if (t == 245) click(mc, 1); // on the ground: stays
                if (t == 270) save("key");
                if (t == 340) mc.scheduleStop();
            }
            case "arrow" -> {
                mc.options.difficulty = 1;
                if (t == 7) mc.world.setTime(18000);
                if (t == 30) spawn(mc, new SkeletonEntity(mc.world), X + 0.5, Z + 8.5);
                if (t == 400) mc.scheduleStop();
            }
            case "crowd" -> crowd(mc, t);
            case "old" -> {
                if (t == 20) keepOnlySeconds(5);
                if (t == 60) {
                    place(p, Y + 401);
                    speed = 0.25f;
                }
                if (t > 60 && p.onGround) speed = 1;
                if (t == 320) mc.scheduleStop();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    static void hold(ClientPlayerEntity p, ItemStack stack) {
        p.inventory.selectedSlot = 0;
        p.inventory.main[0] = stack;
    }

    static void look(ClientPlayerEntity p, float yaw, float pitch) {
        p.yaw = p.prevYaw = yaw;
        p.pitch = p.prevPitch = pitch;
    }

    static void click(Minecraft mc, int button) {
        ((MinecraftInvoker) mc).testkit$click(button);
    }

    static <T extends Entity> T spawn(Minecraft mc, T e, double x, double z) {
        return spawn(mc, e, x, Y + 1.01, z);
    }

    static <T extends Entity> T spawn(Minecraft mc, T e, double x, double y, double z) {
        e.setPositionAndAnglesKeepPrevAngles(x, y, z, 0, 0);
        if (!mc.world.spawnEntity(e)) say("FAILED spawn " + e);
        return e;
    }

    /** A hundred mobs for 600 ticks, the player out of reach on a pillar; then they die, and nothing may hold them. */
    private static void crowd(Minecraft mc, int t) {
        mc.options.difficulty = 1;
        if (t == 7) mc.world.setTime(18000);
        ClientPlayerEntity p = mc.player;
        if (t == 20) {
            for (int y = Y + 1; y < Y + 6; y++) mc.world.setBlock(X, y, Z, Block.STONE.id);
            place(p, Y + 6);
        }
        if (t == 30) mobs(mc, 100);
        if (t == 100 || t == 700) memory(t);
        if (t == 701) for (WeakReference<Entity> mob : CROWD) if (mob.get() != null) mob.get().markDead();
        if (t == 740) memory(t);
        if (t == 742) save("key");
        if (t == 820) mc.scheduleStop();
    }

    static void mobs(Minecraft mc, int count) {
        for (int i = 0; i < count; i++) {
            LivingEntity mob = i % 2 == 0 ? new ZombieEntity(mc.world) : i % 4 == 1 ? new ChickenEntity(mc.world) : new PigEntity(mc.world);
            CROWD.add(new WeakReference<>(spawn(mc, mob, X - 8 + i % 10 * 1.8, Z - 8 + i / 10 * 1.8)));
        }
    }

    private static void memory(int t) {
        for (int i = 0; i < 3; i++) System.gc();
        Runtime r = Runtime.getRuntime();
        say("memory t=" + t + " usedKB=" + (r.totalMemory() - r.freeMemory()) / 1024 + " mobsReachable="
                + CROWD.stream().filter(m -> m.get() != null).count());
    }

    static void keepOnlySeconds(int seconds) {
        try {
            Object settings = recorder("settings");
            var keep = settings.getClass().getDeclaredField("keepMillis");
            keep.setAccessible(true);
            keep.set(settings, seconds * 1000L);
        } catch (ReflectiveOperationException e) {
            say("FAILED keep: " + e);
        }
    }
}
