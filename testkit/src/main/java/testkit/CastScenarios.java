package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.decoration.painting.PaintingEntity;
import net.minecraft.entity.mob.*;
import net.minecraft.entity.passive.*;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.entity.projectile.thrown.EggEntity;
import net.minecraft.entity.projectile.thrown.SnowballEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.entity.vehicle.MinecartEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.World;
import testkit.mixin.EntityNames;

import java.util.ArrayList;
import java.util.List;

import static testkit.CauseScenarios.*;
import static testkit.Scenario.*;

/**
 * cast: all kinds of entities before the player, doing what they like, and some that no game knows. Pictures of the live
 * game, then the same ticks in the viewer, between two ticks too. -Dtestkit.mobs=100 adds a crowd.
 */
final class CastScenarios {
    /** What was on the screen when a picture was taken: a tick and a part of it. */
    record Shot(String name, double time, boolean behind) {
    }

    static final List<Shot> SHOTS = new ArrayList<>();
    static final int END = 330;
    private static PigEntity pig;
    private static WolfEntity wolf;

    private CastScenarios() {
    }

    /** Of a mod that is not there when the recording is watched: nobody knows its name. */
    static final class Unheard extends Entity {
        Unheard(World world) {
            super(world);
            setBoundingBoxSpacing(0.6F, 1);
        }

        @Override
        protected void initDataTracker() {
        }

        @Override
        protected void readNbt(NbtCompound nbt) {
        }

        @Override
        protected void writeNbt(NbtCompound nbt) {
        }
    }

    /** Of a mod that cannot draw it without what only the real one has. */
    public static final class Oddity extends PigEntity {
        public Oddity(World world) {
            super(world);
        }

        @Override
        public float getBrightnessAtEyes(float partial) {
            if (world.isRemote) throw new IllegalStateException("this one was never set up");
            return super.getBrightnessAtEyes(partial);
        }
    }

    /** Has a picture taken of what the last frame showed: the tick before this one, and how far it had come. */
    static void take(Minecraft game, String name) {
        mc = game;
        take(name);
    }

    private static void take(String name) {
        ViewerScenarios.shot("live-" + name);
        SHOTS.add(new Shot(name, (long) recorder("tick") - 2 + ViewerScenarios.partial, mc.options.thirdPerson));
        say("pictured " + name + " at " + SHOTS.get(SHOTS.size() - 1).time);
    }

    private static Minecraft mc;

    static void tick(int t, Minecraft game) {
        mc = game;
        ClientPlayerEntity p = mc.player;
        mc.options.difficulty = 2;
        p.heal(20);
        if (t >= 10) {
            p.setPosition(X + 0.5, Y + 4 + 1.63, Z - 8.5);
            p.velocityX = p.velocityY = p.velocityZ = 0;
        }
        if (t == 10) {
            for (int y = 1; y < 4; y++) mc.world.setBlock(X, Y + y, Z - 9, Block.STONE.id);
            for (int x = X - 10; x <= X + 10; x++) for (int z = Z - 10; z <= Z + 10; z++) if (Math.abs(x - X) == 10 || Math.abs(z - Z) == 10) mc.world.setBlock(x, Y + 1, z, Block.FENCE.id);
            mc.world.setBlock(X + 3, Y + 1, Z + 8, Block.STONE.id);
            mc.world.setBlock(X + 3, Y + 2, Z + 8, Block.STONE.id);
            mc.options.hideHud = true;
            mc.options.bobView = false;
            p.yaw = p.prevYaw = 0;
            p.pitch = p.prevPitch = 22;
        }
        if (t == 11) {
            set("saveOnJump", false);
            set("saveOnDamage", false);
        }
        if (t == 20) enter();
        if (t == 40) {
            pig.setSaddled(true);
            p.inventory.armor[3] = new ItemStack(Item.DIAMOND_HELMET);
            p.inventory.armor[2] = new ItemStack(Item.IRON_CHESTPLATE);
            p.inventory.armor[1] = new ItemStack(Item.LEATHER_LEGGINGS);
            p.inventory.armor[0] = new ItemStack(Item.GOLDEN_BOOTS);
            hold(p, new ItemStack(Item.IRON_SWORD));
        }
        if (t == 86) {
            mc.world.spawnEntity(new SnowballEntity(mc.world, p));
            mc.world.spawnEntity(new EggEntity(mc.world, p));
            mc.world.spawnEntity(new ArrowEntity(mc.world, p));
        }
        if (t == 90) take("crowd");
        if (t == 100) for (Object o : mc.world.entities.toArray()) if (o instanceof ZombieEntity z) z.damage(p, 3);
        if (t == 104) take("hurt");
        if (t == 110) for (Object o : mc.world.entities.toArray()) if (o instanceof CowEntity c) c.damage(p, 50);
        if (t == 120) take("dying");
        if (t == 130) mc.options.thirdPerson = true;
        if (t == 147) p.swingHand();
        if (t > 130 && t < 180) p.input.sneaking = t > 160;
        if (t == 150) take("swing");
        if (t == 170) take("sneak");
        if (t == 180) p.fireTicks = 60;
        if (t == 190) take("fire");
        if (t == 200) {
            mc.options.thirdPerson = false;
            hold(p, new ItemStack(Item.FISHING_ROD));
            p.fishHook = new FishingBobberEntity(mc.world, p);
            mc.world.spawnEntity(p.fishHook);
        }
        if (t == 212) take("rod");
        if (t == 240) save("key");
        if (t == END - 10) {
            mc.options.hideHud = false;
            p.yaw = p.pitch = 0;
        }
    }

    private static void enter() {
        World w = mc.world;
        spawn(mc, new ZombieEntity(w), X + 5, Z + 5);
        spawn(mc, new SkeletonEntity(w), X - 5, Z + 5);
        spawn(mc, new SpiderEntity(w), X - 7, Z);
        spawn(mc, new CreeperEntity(w), X + 7, Z + 1);
        spawn(mc, new PigZombieEntity(w), X + 2, Z + 6);
        spawn(mc, new GhastEntity(w), X - 6, Y + 14, Z + 24);
        SlimeEntity slime = new SlimeEntity(w);
        slime.setSize(3);
        spawn(mc, slime, X - 7, Z + 7);
        spawn(mc, new CowEntity(w), X + 2, Z);
        spawn(mc, new ChickenEntity(w), X + 4, Z - 2);
        spawn(mc, new SquidEntity(w), X - 3, Z - 3);
        pig = spawn(mc, new PigEntity(w), X - 2, Z + 1);
        SheepEntity red = spawn(mc, new SheepEntity(w), X, Z + 3), bare = spawn(mc, new SheepEntity(w), X - 4, Z + 1);
        red.setColor(14);
        bare.setSheared(true);
        wolf = spawn(mc, new WolfEntity(w), X + 4, Z + 2);
        wolf.setTamed(true);
        wolf.setSitting(true);
        ZombieEntity rider = spawn(mc, new ZombieEntity(w), X - 1, Z + 8);
        BoatEntity boat = spawn(mc, new BoatEntity(w), X - 1, Z + 8);
        rider.setVehicle(boat);
        for (int type = 0; type < 3; type++) {
            MinecartEntity cart = new MinecartEntity(w, X - 6 + 2 * type, Y + 1.5, Z + 9, type);
            if (type == 2) cart.fuel = 300;
            w.spawnEntity(cart);
        }
        w.spawnEntity(new PaintingEntity(w, X + 3, Y + 2, Z + 8, 0, "Kebab"));
        w.spawnEntity(new ItemEntity(w, X + 0.5, Y + 1.3, Z - 2, new ItemStack(Block.WOOL, 7, 3)));
        w.spawnEntity(new ItemEntity(w, X - 1, Y + 1.3, Z - 1, new ItemStack(Item.DIAMOND, 2)));
        w.spawnEntity(new FallingBlockEntity(w, X + 1.5, Y + 95, Z + 1.5, Block.GRAVEL.id));
        TntEntity tnt = new TntEntity(w, X + 6, Y + 1.5, Z + 8);
        tnt.fuse = 100000;
        w.spawnEntity(tnt);
        w.spawnEntity(new FireballEntity(w, X - 12, Y + 7, Z + 9, 0.01, 0.001, 0));
        Unheard unheard = new Unheard(w);
        spawn(mc, unheard, X + 7, Z + 6);
        EntityNames.testkit$classes().put("Oddity", Oddity.class);
        EntityNames.testkit$names().put(Oddity.class, "Oddity");
        spawn(mc, new Oddity(w), X - 5, Z - 1);
        if (Integer.getInteger("testkit.mobs", 0) > 0) mobs(mc, Integer.getInteger("testkit.mobs"));
    }
}
