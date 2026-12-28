package testkit;

import net.minecraft.block.Block;
import net.minecraft.block.JukeboxBlock;
import net.minecraft.block.entity.*;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;

import static testkit.Scenario.*;

/** shelf: signs, a spawner, a furnace, a chest and a piston on its way, first in the live game and then in the viewer. */
final class ShelfScenarios {
    static final int END = 330;
    /** Places of what is to be looked into, and ticks at which it is. */
    static final int[][] LOOKS = {{X + 2, Y + 1, Z + 2, 100}, {X + 2, Y + 1, Z + 2, 160}, {X + 2, Y + 1, Z + 2, 100}, {X + 4, Y + 1, Z + 2, 100}, {X - 2, Y + 1, Z + 2, 100}};

    private ShelfScenarios() {
    }

    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity> T put(Minecraft mc, int dx, int dz, Block block, int meta) {
        mc.world.setBlock(X + dx, Y + 1, Z + dz, block.id, meta);
        return (T) mc.world.getBlockEntity(X + dx, Y + 1, Z + dz);
    }

    private static void write(SignBlockEntity s, String... lines) { // through the file, as MojangFix keeps the words in fields of its own
        NbtCompound nbt = new NbtCompound();
        s.writeNbt(nbt);
        for (int i = 0; i < lines.length; i++) nbt.putString("Text" + (i + 1), lines[i]);
        s.readNbt(nbt);
        s.markDirty();
    }

    static void tick(int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        if (t == 11 || t == 30) {
            p.setPosition(X + 0.5, Y + 3 + 1.63, Z - 3.5);
            p.velocityX = p.velocityY = p.velocityZ = 0;
        }
        switch (t) {
            case 10 -> {
                set("saveOnJump", false);
                set("saveOnDamage", false);
                mc.world.setBlock(X, Y + 1, Z - 4, Block.STONE.id);
                mc.world.setBlock(X, Y + 2, Z - 4, Block.STONE.id);
                mc.options.hideHud = true;
                mc.options.bobView = false;
                p.yaw = p.prevYaw = 0;
                p.pitch = p.prevPitch = 25;
            }
            case 20 -> {
                ChestBlockEntity c = put(mc, 2, 2, Block.CHEST, 0);
                for (int i = 0; i < 20; i++) c.setStack(i, i % 3 == 0 ? new ItemStack(Item.IRON_PICKAXE, 1, i * 10) : new ItemStack(i % 3 == 1 ? Block.WOOL : Block.LOG, i + 1, i % 3));
                FurnaceBlockEntity f = put(mc, 4, 2, Block.FURNACE, 2);
                f.setStack(0, new ItemStack(Block.SAND, 5));
                f.setStack(1, new ItemStack(Item.COAL, 3, 1));
                SignBlockEntity s = put(mc, -2, 2, Block.SIGN, 8), wall = put(mc, 0, 4, Block.SIGN, 6);
                write(s, "north mine", "deep", "", "by Tester");
                write(wall, "over there", "->");
                MobSpawnerBlockEntity m = put(mc, -5, 4, Block.SPAWNER, 0);
                m.setSpawnedEntityId("Pig");
                put(mc, 6, 4, Block.JUKEBOX, 0);
                put(mc, -4, 1, Block.STICKY_PISTON, 5); // to the player's left
                mc.world.setBlock(X - 3, Y + 1, Z + 1, Block.WOOL.id, 14);
            }
            case 90 -> CastScenarios.take(mc, "shelf");
            case 120 -> ((ChestBlockEntity) mc.world.getBlockEntity(X + 2, Y + 1, Z + 2)).removeStack(0, 1);
            case 130 -> write((SignBlockEntity) mc.world.getBlockEntity(X, Y + 1, Z + 4), "now", "elsewhere");
            case 140 -> ((JukeboxBlock) Block.JUKEBOX).insertRecord(mc.world, X + 6, Y + 1, Z + 4, Item.RECORD_THIRTEEN.id);
            case 170 -> mc.world.setBlock(X - 4, Y + 1, Z + 2, Block.LIT_REDSTONE_TORCH.id, 5);
            case 171, 172, 173, 175 -> CastScenarios.take(mc, "push" + (t - 170));
            case 190 -> mc.world.setBlock(X - 4, Y + 1, Z + 2, 0);
            case 191, 192, 193, 194, 195 -> CastScenarios.take(mc, "pull" + (t - 190));
            case 240 -> save("key");
            case END - 10 -> mc.options.hideHud = false;
            default -> {
            }
        }
    }
}
