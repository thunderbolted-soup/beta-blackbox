package testkit;

import net.minecraft.block.Block;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import static testkit.Scenario.*;

/**
 * mechreview: the mechanics seen by somebody else than their author. Two torches that go on in the same tick beside the
 * same stone, and the wire on it that only one of them feeds: whose doing was it? And a furnace that runs out of wood
 * with a stone where the fuel goes: why did it go out? And two pigs that push the player from both sides.
 */
final class ReviewMechanics {
    private static final PigEntity[] PIGS = new PigEntity[2];

    private ReviewMechanics() {
    }

    private static void put(Minecraft mc, int dx, int dy, int dz, Block block, int meta) {
        mc.world.setBlock(X + dx, Y + dy, Z + dz, block.id, meta);
    }

    static boolean tick(String name, int t, Minecraft mc) {
        if (!name.equals("mechreview")) return false;
        ClientPlayerEntity p = mc.player;
        p.velocityX = p.velocityZ = 0;
        if (t > 800 && t < 900) {
            place(p, Y + 1);
            for (int i = 0; i < 2; i++) PIGS[i].setPosition(X + 0.5 + (i == 0 ? 0.6 : -0.6), Y + 1.01, Z + 0.5);
        }
        switch (t) {
            case 15 -> place(p, Y + 1);
            case 700 -> { // the queue of a new world is over by now
                put(mc, 4, 1, 5, Block.STONE, 0); // under the first torch: it hears of the lever before the second one, which is on the side of z
                put(mc, 4, 2, 4, Block.STONE, 0); // the stone between them
                mc.world.setBlock(X + 4, Y, Z + 3, 0);
                put(mc, 5, 1, 5, Block.LEVER, 9);
                put(mc, 4, 0, 3, Block.LEVER, 12);
                put(mc, 4, 2, 5, Block.REDSTONE_TORCH, 5);
                put(mc, 4, 1, 4, Block.REDSTONE_TORCH, 5);
                put(mc, 4, 3, 4, Block.REDSTONE_WIRE, 0);
                for (int i = 0; i < 2; i++) { // cooked meat does not stack: there the result is full and the stone is not to blame
                    put(mc, -6, 1, i * 2, Block.FURNACE, 4);
                    FurnaceBlockEntity f = (FurnaceBlockEntity) mc.world.getBlockEntity(X - 6, Y + 1, Z + i * 2);
                    f.setStack(0, i == 0 ? new ItemStack(Block.IRON_ORE, 5) : new ItemStack(Item.RAW_PORKCHOP, 5));
                    f.setStack(1, new ItemStack(Block.PLANKS, 1));
                }
            }
            case 740 -> {
                say("both torches out before the switch: " + (mc.world.getBlockId(X + 4, Y + 2, Z + 5) == Block.REDSTONE_TORCH.id && mc.world.getBlockId(X + 4, Y + 1, Z + 4) == Block.REDSTONE_TORCH.id));
                say("at tick " + recorder("tick") + ": the wire at (" + (X + 4) + "," + (Y + 3) + "," + (Z + 4) + ") must be because of the torch at (" + (X + 4) + "," + (Y + 1) + "," + (Z + 4) + ")");
                mc.world.setBlock(X + 5, Y + 1, Z + 5, 0);
                mc.world.setBlock(X + 4, Y, Z + 3, 0);
            }
            case 760 -> {
                say("the wire has " + mc.world.getBlockMeta(X + 4, Y + 3, Z + 4));
                for (int i = 0; i < 2; i++) ((FurnaceBlockEntity) mc.world.getBlockEntity(X - 6, Y + 1, Z + i * 2)).setStack(1, new ItemStack(Block.COBBLESTONE, 3));
                say("stone for fuel: the furnace with iron goes out of not_fuel, the one with meat of cannot_cook");
            }
            case 800 -> {
                say("at tick " + recorder("tick") + ": two pigs push the player for 100 ticks");
                for (int i = 0; i < 2; i++) PIGS[i] = CauseScenarios.spawn(mc, new PigEntity(mc.world), X + 0.5 + (i == 0 ? 0.6 : -0.6), Z + 0.5);
            }
            case 900 -> {
                for (PigEntity pig : PIGS) pig.markDead();
            }
            case 1060 -> save("key");
            case 1080 -> mc.scheduleStop();
        }
        return true;
    }
}
