package testkit;

import blackbox.core.Category;
import blackbox.core.Level;
import blackbox.core.Levels;
import net.minecraft.block.Block;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import static testkit.CauseScenarios.*;
import static testkit.Scenario.*;

/**
 * mechanics: the world changes by itself in every way there is. A lever leads through wire, repeater and wire to a piston;
 * another takes the floor away from under the player; water meets lava, planks burn, sand falls, wheat grows, two
 * furnaces, rain by the clock and by hand, a pig and a stream that push the player. calm: a platform where nothing does.
 * -Dtestkit.trace=true, with any scenario: TRACE of the world.
 */
final class MechanicsScenarios {
    private static PigEntity pig;

    private MechanicsScenarios() {
    }

    private static void put(Minecraft mc, int dx, int dy, int dz, Block block, int meta) {
        mc.world.setBlock(X + dx, Y + dy, Z + dz, block.id, meta);
    }

    private static void stand(ClientPlayerEntity p, double dx, double dz) {
        p.velocityX = p.velocityY = p.velocityZ = 0;
        p.setPosition(X + 0.5 + dx, Y + 1 + 1.63, Z + 0.5 + dz);
    }

    private static void lookAt(ClientPlayerEntity p, double dx, double dy, double dz) {
        double x = X + 0.5 + dx - p.x, y = Y + dy - p.y, z = Z + 0.5 + dz - p.z;
        look(p, (float) Math.toDegrees(Math.atan2(-x, z)), (float) Math.toDegrees(-Math.atan2(y, Math.hypot(x, z))));
    }

    static void also(int t) {
        if (t == 8 && Boolean.getBoolean("testkit.trace")) LevelScenarios.levels(Levels.NORMAL.with(Category.WORLD, Level.INFO, Level.TRACE));
    }

    private static FurnaceBlockEntity furnace(Minecraft mc, int dz, int food, ItemStack fuel) {
        put(mc, 9, 1, dz, Block.FURNACE, 4);
        FurnaceBlockEntity f = (FurnaceBlockEntity) mc.world.getBlockEntity(X + 9, Y + 1, Z + dz);
        f.setStack(0, new ItemStack(Item.RAW_PORKCHOP, food));
        f.setStack(1, fuel);
        return f;
    }

    static boolean tick(String name, int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        if (name.equals("calm")) {
            if (t == 600) save("key");
            if (t == 620) mc.scheduleStop();
            return true;
        }
        if (!name.equals("mechanics")) return false;
        p.heal(20);
        if (t > 20) speed = t < 600 ? 4 : 2; // the queue of a new world is long
        switch (t) {
            case 20 -> {
                hold(p, null);
                mc.world.getProperties().setRaining(false);
                mc.world.getProperties().setRainTime(100_000);
            }
            case 30 -> {
                furnace(mc, -2, 2, new ItemStack(Block.PLANKS, 1)); // enough for one and a half
                furnace(mc, 4, 1, new ItemStack(Item.STICK, 5));
                for (int x = -9; x <= -3; x++) for (int z = -9; z <= -4; z++) {
                    put(mc, x, 0, z, z == -7 ? Block.WATER : Block.FARMLAND, z == -7 ? 0 : 7);
                    if (z != -7) put(mc, x, 1, z, Block.WHEAT, 0);
                }
                for (int x = -9; x <= -3; x++) { // it counts every tick that comes by chance, and is a block higher after sixteen
                    put(mc, x, 0, -8, Block.DIRT, 0);
                    put(mc, x, 1, -8, Block.SUGAR_CANE, 10);
                }
            }
            case 200 -> mc.world.getProperties().setRainTime(5);
            case 300 -> mc.world.getProperties().setRaining(false);
            case 620 -> { // the line, along the south
                put(mc, 0, 1, 2, Block.LEVER, 5);
                for (int x = 1; x <= 3; x++) put(mc, x, 1, 2, Block.REDSTONE_WIRE, 0);
                put(mc, 4, 1, 2, Block.REPEATER, 5);
                for (int x = 5; x <= 6; x++) put(mc, x, 1, 2, Block.REDSTONE_WIRE, 0);
                put(mc, 7, 1, 2, Block.PISTON, 5);
                put(mc, 8, 1, 2, Block.GLASS, 0);
                stand(p, 0, 0);
            }
            case 640, 670 -> lookAt(p, 0, 1.2, 2);
            case 645, 675 -> click(mc, 1);
            case 700 -> { // the floor, to the west
                for (int y = -1; y > -6; y--) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) put(mc, x, y, z, Block.STONE, 0);
                for (int y = -1; y > -5; y--) mc.world.setBlock(X, Y + y, Z, 0);
                put(mc, -2, 0, 0, Block.STICKY_PISTON, 5);
                put(mc, -1, 0, 0, Block.STONE, 0);
                mc.world.setBlock(X, Y, Z, 0);
                put(mc, -3, 1, 0, Block.LEVER, 5);
                stand(p, 0, -1);
            }
            case 705, 735 -> lookAt(p, -3, 1.2, 0);
            case 710, 740 -> click(mc, 1);
            case 730 -> stand(p, 0, 0);
            case 780 -> {
                platform(mc, 10);
                stand(p, 0, 0);
                put(mc, -8, 1, 6, Block.WATER, 0);
                put(mc, -5, 1, 6, Block.FLOWING_LAVA, 0);
                mc.world.setBlock(X - 8, Y + 1, Z + 6, Block.FLOWING_WATER.id);
                for (int x = 5; x <= 7; x++) for (int z = 5; z <= 7; z++) for (int y = 1; y <= 2; y++) put(mc, x, y, z, Block.PLANKS, 0);
                put(mc, 6, 3, 6, Block.FIRE, 0);
                put(mc, 0, 1, -3, Block.DIRT, 0);
                put(mc, 0, 2, -3, Block.SAND, 0);
                put(mc, 0, 3, -3, Block.SAND, 0);
            }
            case 800 -> mc.world.setBlock(X, Y + 1, Z - 3, 0);
            case 855 -> { // a stream that stands still: no block in it has to be calculated
                platform(mc, 10);
                for (int x = 0; x < 7; x++) for (int z = 4; z <= 6; z++) mc.world.setBlockWithoutNotifyingNeighbors(X - 8 + x, Y + 1, Z + z, Block.WATER.id, x);
            }
            case 860 -> stand(p, -7, 5);
            case 900 -> {
                stand(p, 0, 0);
                pig = spawn(mc, new PigEntity(mc.world), X + 0.7, Z + 0.5);
            }
            case 960 -> pig.markDead();
            case 1000 -> stand(p, 6, 6 - 2.5); // beside the fire
            case 1010 -> {
                stand(p, 0, 0);
                put(mc, 0, 1, 0, Block.FIRE, 0);
            }
            case 1040 -> { // by hand
                platform(mc, 10);
                stand(p, 0, 0);
                put(mc, 0, 1, 2, Block.FURNACE, 2);
                hold(p, new ItemStack(Item.RAW_PORKCHOP, 1));
                p.inventory.main[1] = new ItemStack(Block.PLANKS, 2);
                lookAt(p, 0, 1.5, 2);
            }
            case 1045 -> click(mc, 1);
            case 1055, 1065, 1075, 1085 -> InteractScenarios.click(mc, t == 1055 ? 30 : t == 1065 ? 0 : t == 1075 ? 31 : 1, 0);
            case 1100 -> p.closeHandledScreen();
            case 1320 -> save("key");
            case 1340 -> mc.scheduleStop();
        }
        return true;
    }
}
