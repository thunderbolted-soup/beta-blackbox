package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LightningEntity;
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

import static testkit.CauseScenarios.*;
import static testkit.Scenario.*;

/**
 * crew: every kind of entity there is, some of them changing their looks, and a hundred more with -Dtestkit.mobs=100. The
 * player puts armour on, swings, rides and flies out of reach of them all. Who is there is written down every 11
 * ticks, or -Dtestkit.people=N in any scenario, for bbx same.
 */
final class CrewScenarios {
    private static PigEntity pig;
    private static SheepEntity sheep;
    private static WolfEntity wolf;
    private static MinecartEntity cart;
    private static ItemEntity dropped;

    private CrewScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        if (!name.equals("crew")) return false;
        ClientPlayerEntity p = mc.player;
        mc.options.difficulty = 2;
        p.heal(20);
        int last = Integer.getInteger("testkit.ticks", 1000);
        if (t == 20 && Integer.getInteger("testkit.keep", 0) > 0) keepOnlySeconds(Integer.getInteger("testkit.keep"));
        if (t % 11 == 0) WorldScenarios.people();
        switch (t) {
            case 5 -> {
                for (int x = X - 12; x <= X + 12; x++) for (int z = Z - 12; z <= Z + 12; z++) if (Math.abs(x - X) == 12 || Math.abs(z - Z) == 12) mc.world.setBlock(x, Y + 1, z, Block.FENCE.id);
                mc.world.setTime(14000);
            }
            case 15 -> {
                spawn(mc, new ZombieEntity(mc.world), X + 6, Z + 6);
                spawn(mc, new SkeletonEntity(mc.world), X - 6, Z + 6);
                spawn(mc, new SpiderEntity(mc.world), X - 6, Z - 6);
                spawn(mc, new CreeperEntity(mc.world), X + 7, Z - 6);
                spawn(mc, new PigZombieEntity(mc.world), X + 3, Z + 8);
                spawn(mc, new GhastEntity(mc.world), X, Y + 25, Z + 20);
                spawn(mc, new GiantEntity(mc.world), X + 30, Y + 1, Z + 30);
                SlimeEntity slime = new SlimeEntity(mc.world);
                slime.setSize(4);
                spawn(mc, slime, X - 8, Z + 1);
                spawn(mc, new CowEntity(mc.world), X + 2, Z - 8);
                spawn(mc, new ChickenEntity(mc.world), X + 4, Z - 8);
                spawn(mc, new SquidEntity(mc.world), X - 3, Z - 8);
                pig = spawn(mc, new PigEntity(mc.world), X + 2, Z + 1);
                sheep = spawn(mc, new SheepEntity(mc.world), X - 2, Z + 4);
                sheep.setColor(14);
                wolf = spawn(mc, new WolfEntity(mc.world), X - 4, Z + 2);
                spawn(mc, new BoatEntity(mc.world), X + 5, Z + 3);
                for (int type = 0; type < 3; type++) {
                    cart = new MinecartEntity(mc.world, X - 9 + 2 * type, Y + 1.5, Z - 10, type);
                    if (type == 1) cart.setStack(3, new ItemStack(Item.COAL, 5, 1));
                    if (type == 2) cart.fuel = 300;
                    mc.world.spawnEntity(cart);
                }
                mc.world.setBlock(X - 10, Y + 2, Z, Block.STONE.id);
                mc.world.spawnEntity(new PaintingEntity(mc.world, X - 10, Y + 2, Z, 3, "Kebab"));
                dropped = new ItemEntity(mc.world, X + 8, Y + 1.3, Z + 8, new ItemStack(Block.WOOL, 7, 3));
                mc.world.spawnEntity(dropped);
                mc.world.spawnEntity(new ItemEntity(mc.world, X + 0.5, Y + 1.3, Z + 2, new ItemStack(Item.DIAMOND, 2))); // picked up
                if (Integer.getInteger("testkit.mobs", 0) > 0) mobs(mc, Integer.getInteger("testkit.mobs"));
            }
            case 60, 61, 62 -> {
                mc.world.spawnEntity(new SnowballEntity(mc.world, p));
                mc.world.spawnEntity(new EggEntity(mc.world, p));
                mc.world.spawnEntity(new ArrowEntity(mc.world, p));
            }
            case 65 -> {
                mc.world.spawnEntity(new FallingBlockEntity(mc.world, X + 0.5, Y + 40, Z + 9.5, Block.GRAVEL.id));
                TntEntity tnt = new TntEntity(mc.world, X + 20, Y + 10, Z);
                tnt.fuse = 60;
                mc.world.spawnEntity(tnt);
                mc.world.spawnEntity(new FireballEntity(mc.world, X, Y + 30, Z, 0.1, 0.1, 0));
                p.fishHook = new FishingBobberEntity(mc.world, p);
                hold(p, new ItemStack(Item.FISHING_ROD));
                mc.world.spawnEntity(p.fishHook);
                mc.world.spawnGlobalEntity(new LightningEntity(mc.world, X + 25, Y, Z));
            }
            case 90 -> {
                sheep.setSheared(true);
                wolf.setAngry(true);
                dropped.stack.count = 3;
                p.inventory.armor[3] = new ItemStack(Item.IRON_HELMET, 1, 20);
                p.inventory.armor[1] = new ItemStack(Item.LEATHER_LEGGINGS);
            }
            case 120 -> {
                wolf.setAngry(false);
                wolf.setTamed(true);
                wolf.setOwnerName("Tester");
                wolf.setSitting(true);
                pig.setSaddled(true);
                hold(p, new ItemStack(Item.IRON_SWORD));
            }
            case 130, 137, 160 -> p.swingHand();
            case 150 -> p.setVehicle(pig);
            case 210 -> p.setVehicle(null);
            case 220 -> pig.damage(p, 50);
            case 300, 310, 320 -> {
                for (Object o : mc.world.entities.toArray()) if (o instanceof ZombieEntity z && !z.dead) z.damage(p, 4);
            }
            default -> {
            }
        }
        if (t > last - 300) { // away from everybody, and back
            boolean away = t > last - 280 && t < last - 90;
            p.setPosition(X + (away ? 700 : 0.5), Y + 60, Z + 0.5);
            p.velocityY = 0;
        }
        if (t == last) save("key");
        if (t == last + 50) mc.scheduleStop();
        return true;
    }
}
