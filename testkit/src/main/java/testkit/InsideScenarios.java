package testkit;

import net.minecraft.block.Block;
import net.minecraft.block.JukeboxBlock;
import net.minecraft.block.entity.*;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import static testkit.CauseScenarios.*;
import static testkit.Scenario.*;

/**
 * inside: a furnace that nobody looks at, a chest, a dispenser on redstone, signs, a spawner, a jukebox, a note block and
 * a piston on its way; then the player flies out of reach and back. Written down for bbx same every few ticks, in every
 * tick while the piston moves. -Dtestkit.chests=N adds so many full chests.
 */
final class InsideScenarios {
    private InsideScenarios() {
    }

    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity> T put(Minecraft mc, int dx, int dz, Block block, int meta) {
        mc.world.setBlock(X + dx, Y + 1, Z + dz, block.id, meta);
        return (T) mc.world.getBlockEntity(X + dx, Y + 1, Z + dz);
    }

    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity> T at(Minecraft mc, int dx, int dz) {
        return (T) mc.world.getBlockEntity(X + dx, Y + 1, Z + dz);
    }

    /** Through the file, as MojangFix keeps the words in fields of its own. */
    private static void write(SignBlockEntity s, String... lines) {
        net.minecraft.nbt.NbtCompound nbt = new net.minecraft.nbt.NbtCompound();
        s.writeNbt(nbt);
        for (int i = 0; i < lines.length; i++) nbt.putString("Text" + (i + 1), lines[i]);
        s.readNbt(nbt);
    }

    static boolean tick(String name, int t, Minecraft mc) {
        if (!name.equals("inside")) return false;
        ClientPlayerEntity p = mc.player;
        int last = Integer.getInteger("testkit.ticks", 1000);
        if (t == 20 && Integer.getInteger("testkit.keep", 0) > 0) keepOnlySeconds(Integer.getInteger("testkit.keep"));
        if (t % 7 == 0 && (t < 200 || t > 240) || t > 298 && t < 316) WorldScenarios.people();
        switch (t) {
            case 30 -> {
                FurnaceBlockEntity f = put(mc, 3, 3, Block.FURNACE, 2);
                f.setStack(0, new ItemStack(Block.SAND, 3));
                f.setStack(1, new ItemStack(Item.COAL, 1, 1));
                ChestBlockEntity c = put(mc, 5, 3, Block.CHEST, 0);
                for (int i = 0; i < 27; i++) c.setStack(i, new ItemStack(Item.IRON_PICKAXE, 1, i));
                DispenserBlockEntity d = put(mc, -5, 3, Block.DISPENSER, 3);
                d.setStack(4, new ItemStack(Item.ARROW, 5));
                SignBlockEntity s = put(mc, -3, 5, Block.SIGN, 4);
                write(s, "north mine", "", "by Tester");
                s.markDirty();
                MobSpawnerBlockEntity m = put(mc, 7, -7, Block.SPAWNER, 0);
                m.setSpawnedEntityId("Zombie");
                put(mc, -7, -7, Block.JUKEBOX, 0);
                put(mc, -5, -7, Block.NOTE_BLOCK, 0);
                put(mc, 0, 8, Block.STICKY_PISTON, 5);
                mc.world.setBlock(X + 1, Y + 1, Z + 8, Block.WOOL.id, 14);
                for (int i = 0; i < Integer.getInteger("testkit.chests", 0); i++) {
                    ChestBlockEntity more = put(mc, -10 + 2 * (i % 11), -10 + i / 11 * 2, Block.CHEST, 0);
                    if (more != null) for (int n = 0; n < 27; n++) more.setStack(n, new ItemStack(Block.WOOL, n + 1, n % 16));
                }
            }
            case 100 -> ((ChestBlockEntity) at(mc, 5, 3)).removeStack(3, 1);
            case 130 -> ((JukeboxBlock) Block.JUKEBOX).insertRecord(mc.world, X - 7, Y + 1, Z - 7, Item.RECORD_THIRTEEN.id);
            case 140, 150 -> ((NoteBlockBlockEntity) at(mc, -5, -7)).cycleNote();
            case 160, 180 -> mc.world.setBlock(X - 5, Y + 1, Z + 4, t == 160 ? Block.LIT_REDSTONE_TORCH.id : 0);
            case 200 -> write(at(mc, -3, 5), "north mine", "silently", "by Tester"); // nobody is told
            case 300 -> mc.world.setBlock(X, Y + 1, Z + 9, Block.LIT_REDSTONE_TORCH.id, 5);
            case 308 -> mc.world.setBlock(X, Y + 1, Z + 9, 0);
            case 330 -> ((JukeboxBlock) Block.JUKEBOX).tryEjectRecord(mc.world, X - 7, Y + 1, Z - 7);
            case 340 -> mc.world.setBlock(X + 5, Y + 1, Z + 3, 0); // the chest is broken
            case 350 -> put(mc, 5, 3, Block.FURNACE, 2); // and another thing stands there
            default -> {
            }
        }
        if (t > 450 && t < last - 20) { // spawner and furnace stand still or are not followed
            p.setPosition(X + (t < last - 220 ? 120 : t < last - 120 ? 700 : 0.5), Y + 60, Z + 0.5);
            p.velocityY = 0;
        }
        if (t == last) save("key");
        if (t == last + 50) mc.scheduleStop();
        return true;
    }
}
