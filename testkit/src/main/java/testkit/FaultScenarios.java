package testkit;

import net.minecraft.block.Block;
import net.minecraft.block.JukeboxBlock;
import net.minecraft.block.entity.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.World;

import java.lang.ref.WeakReference;

import static testkit.Scenario.*;

/**
 * breaks: things of other mods that fail only when the recorder asks them, one after another: an entity (tick 60), a chest
 * that is open (150), a block entity (220); then another world, where everything has to be recorded again (300).
 * holds: whether anybody holds the old world in the menu; also with --without blackbox.
 * still: every kind of contents and nothing left to chance, saved at the end, for tools/worldcmp.py;
 * -Dtestkit.recording=off, or --without blackbox.
 */
public final class FaultScenarios {
    private static WeakReference<World> old;
    private static int menu;
    private static BadCow cow;
    private static BadChest open, gone;

    private FaultScenarios() {
    }

    private static boolean asked() {
        return StackWalker.getInstance().walk(s -> s.limit(8).anyMatch(f -> f.getClassName().startsWith("blackbox.mod.")));
    }

    static final class BadCow extends CowEntity {
        BadCow(World world) {
            super(world);
        }

        @Override
        public DataTracker getDataTracker() {
            if (asked()) throw new IllegalStateException("bad cow");
            return super.getDataTracker();
        }
    }

    static final class BadChest extends ChestBlockEntity {
        boolean stacks, removed;

        @Override
        public ItemStack getStack(int slot) {
            if (stacks && asked()) throw new IllegalStateException("bad slots");
            return super.getStack(slot);
        }

        @Override
        public boolean isRemoved() {
            if (removed && asked()) throw new IllegalStateException("bad chest");
            return super.isRemoved();
        }
    }

    private static BadChest chest(Minecraft mc, int dx) {
        mc.world.setBlock(X + dx, Y + 1, Z + 4, Block.CHEST.id);
        BadChest c = new BadChest();
        mc.world.setBlockEntity(X + dx, Y + 1, Z + 4, c);
        return c;
    }

    static boolean tick(String name, int t, Minecraft mc) {
        switch (name) {
            case "breaks" -> breaks(mc, t);
            case "holds" -> {
                if (t == 100) {
                    old = new WeakReference<>(mc.world);
                    mc.setWorld(null);
                    mc.setScreen(new TitleScreen());
                }
            }
            case "still" -> still(mc, t);
            default -> {
                return false;
            }
        }
        return true;
    }

    /** No world. */
    public static void menu(Minecraft mc) {
        if (old == null) return;
        if (++menu % 20 == 0) System.gc();
        if (menu == 100) {
            say("the old world is " + (old.get() == null ? "gone" : "still held"));
            if (old.get() != null) Holders.tell(old.get());
            mc.scheduleStop();
        }
    }

    private static void breaks(Minecraft mc, int t) {
        if (t == 40 || t == 55 || t > 59 && t < 64 || t == 100 || t == 170 || t == 215 || t == 260 || t > 298 && t < 304 || t == 350 || t == 399) WorldScenarios.truth(mc, 4);
        if (t % 10 == 0) say("tick " + recorder("tick") + " active=" + recorder("active"));
        if (t > 60 && t < 300) mc.world.setBlock(X + t % 8, Y + 1, Z - 5, t % 16 < 8 ? Block.WOOL.id : 0, t % 16 < 8 ? t % 16 : 0); // the world goes on
        switch (t) {
            case 60 -> {
                cow = new BadCow(mc.world);
                cow.setPositionAndAngles(X - 4, Y + 1, Z - 4, 0, 0);
                mc.world.spawnEntity(cow);
            }
            case 120 -> cow.markDead();
            case 150 -> {
                OddScenarios.register("testkit:bad", BadChest.class);
                open = chest(mc, 0);
                open.stacks = true;
                mc.player.openChestScreen(open);
            }
            case 200 -> {
                mc.player.closeHandledScreen();
                open.stacks = false;
            }
            case 220 -> {
                gone = chest(mc, 3);
                gone.removed = true;
            }
            case 290 -> gone.removed = false;
            case 300 -> {
                mc.setWorld(null);
                mc.startGame("bbx-second", "bbx-second", 777);
                mc.setScreen(null);
            }
            case 400 -> save("key");
            case 420 -> mc.scheduleStop();
            default -> {
            }
        }
    }

    private static <T extends BlockEntity> T put(Minecraft mc, int dx, int dz, Block block, int meta) {
        mc.world.setBlock(X + dx, Y + 1, Z + dz, block.id, meta);
        @SuppressWarnings("unchecked") T e = (T) mc.world.getBlockEntity(X + dx, Y + 1, Z + dz);
        return e;
    }

    private static void still(Minecraft mc, int t) {
        if (t == 1) set("recording", !"off".equals(System.getProperty("testkit.recording")));
        mc.world.random.setSeed(t); // block ticks, growth and drops
        for (Object e : mc.world.entities.toArray()) if (e != mc.player) ((net.minecraft.entity.Entity) e).markDead();
        switch (t) {
            case 30 -> {
                FurnaceBlockEntity f = put(mc, 3, 3, Block.FURNACE, 2);
                f.setStack(0, new ItemStack(Block.SAND, 3));
                f.setStack(1, new ItemStack(Item.COAL, 1, 1));
                ChestBlockEntity c = put(mc, 5, 3, Block.CHEST, 0);
                for (int i = 0; i < 27; i++) {
                    ItemStack s = new ItemStack(Item.IRON_PICKAXE, 1, i);
                    if (i % 3 == 0) s.getStationNbt().putInt("charge", i);
                    c.setStack(i, s);
                }
                DispenserBlockEntity d = put(mc, -5, 3, Block.DISPENSER, 3);
                d.setStack(4, new ItemStack(Item.ARROW, 5));
                SignBlockEntity s = put(mc, -3, 5, Block.SIGN, 4);
                NbtCompound nbt = new NbtCompound();
                s.writeNbt(nbt);
                nbt.putString("Text1", "north mine");
                nbt.putString("Text3", "by Tester");
                s.readNbt(nbt);
                s.markDirty();
                MobSpawnerBlockEntity m = put(mc, 7, -7, Block.SPAWNER, 0);
                m.setSpawnedEntityId("Zombie");
                put(mc, -7, -7, Block.JUKEBOX, 0);
                put(mc, -5, -7, Block.NOTE_BLOCK, 0);
                put(mc, 0, 8, Block.STICKY_PISTON, 5);
                mc.world.setBlock(X + 1, Y + 1, Z + 8, Block.WOOL.id, 14);
            }
            case 100 -> ((ChestBlockEntity) mc.world.getBlockEntity(X + 5, Y + 1, Z + 3)).removeStack(3, 1);
            case 130 -> ((JukeboxBlock) Block.JUKEBOX).insertRecord(mc.world, X - 7, Y + 1, Z - 7, Item.RECORD_THIRTEEN.id);
            case 140 -> ((NoteBlockBlockEntity) mc.world.getBlockEntity(X - 5, Y + 1, Z - 7)).cycleNote();
            case 160, 180 -> mc.world.setBlock(X - 5, Y + 1, Z + 4, t == 160 ? Block.LIT_REDSTONE_TORCH.id : 0);
            case 300 -> mc.world.setBlock(X, Y + 1, Z + 9, Block.LIT_REDSTONE_TORCH.id, 5);
            case 600 -> mc.world.saveWithLoadingDisplay(true, null); // the way out does not write the chunks that are in use
            case 640 -> mc.scheduleStop();
            default -> {
            }
        }
        if (t % 50 == 49) for (Object e : mc.world.blockEntities) ((BlockEntity) e).markDirty(); // read again and again
    }
}
