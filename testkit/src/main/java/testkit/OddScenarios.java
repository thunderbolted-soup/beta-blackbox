package testkit;

import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Map;

import static testkit.Scenario.*;

/**
 * odd: what the author of slices 13 and 14 has not tried. Contents of another mod, large and broken; an item with data of
 * its own; a chest that is broken and placed again within a tick; to the Nether and back; another world.
 * -Dtestkit.broken=error | slots: what the last block entity does when it is asked.
 */
final class OddScenarios {
    private OddScenarios() {
    }

    /** Of another mod: keeps more than slots, and may be broken. */
    public static class Odd extends ChestBlockEntity {
        String more = "";
        boolean error, slots;

        @Override
        public void writeNbt(NbtCompound nbt) {
            super.writeNbt(nbt);
            if (error) throw new StackOverflowError("odd");
            nbt.putString("more", more);
            nbt.putInt("lives of Tester", 3);
            nbt.putString("password", "zq8secret");
        }

        @Override
        public ItemStack getStack(int slot) {
            if (slots) throw new IllegalStateException("odd");
            return super.getStack(slot);
        }
    }

    @SuppressWarnings("unchecked")
    static void register(String id, Class<?> of) {
        try {
            for (Field f : BlockEntity.class.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) || !Map.class.isAssignableFrom(f.getType())) continue;
                f.setAccessible(true);
                Map<Object, Object> map = (Map<Object, Object>) f.get(null);
                if (map.containsKey("Chest")) map.put(id, of);
                else if (map.containsKey(ChestBlockEntity.class)) map.put(of, id);
            }
        } catch (ReflectiveOperationException e) {
            say("FAILED register: " + e);
        }
    }

    private static Odd odd(Minecraft mc, int dx, int dz) {
        mc.world.setBlock(X + dx, Y + 1, Z + dz, Block.CHEST.id);
        Odd odd = new Odd();
        mc.world.setBlockEntity(X + dx, Y + 1, Z + dz, odd);
        return odd;
    }

    private static ChestBlockEntity chest(Minecraft mc, int dx, int dz) {
        return (ChestBlockEntity) mc.world.getBlockEntity(X + dx, Y + 1, Z + dz);
    }

    private static Odd large;
    private static int brokenX, brokenZ;
    private static CowEntity cow;

    private static CowEntity cow(Minecraft mc) {
        CowEntity c = new CowEntity(mc.world);
        c.setPositionAndAngles(X - 4, Y + 1, Z - 4, 0, 0);
        mc.world.spawnEntity(c);
        return c;
    }

    static boolean tick(String name, int t, Minecraft mc) {
        if (!name.equals("odd")) return false;
        if (t > 32 && t < 300 && t % 3 == 0 || t > 98 && t < 106 || t > 158 && t < 166 || t > 228 && t < 240) WorldScenarios.people();
        if (t > 34 && t < 90 && large != null) { // a machine that says so in every tick
            large.more = String.valueOf((char) ('a' + t % 26)).repeat(Integer.getInteger("testkit.large", 60_000));
            large.markDirty();
        }
        switch (t) {
            case 30 -> {
                register("testkit:odd", Odd.class);
                mc.world.setBlock(X + 3, Y + 1, Z + 3, Block.CHEST.id);
                ItemStack own = new ItemStack(Item.DIAMOND, 1);
                own.getStationNbt().putInt("charge", 1);
                chest(mc, 3, 3).setStack(0, own);
                large = odd(mc, 5, 5);
                mc.world.setBlock(X - 3, Y + 1, Z + 5, Block.SIGN.id, 4);
                SignBlockEntity s = (SignBlockEntity) mc.world.getBlockEntity(X - 3, Y + 1, Z + 5);
                NbtCompound nbt = new NbtCompound();
                s.writeNbt(nbt);
                nbt.putString("Text1", "/login zq7secret");
                nbt.putString("Text2", "Tester lives");
                s.readNbt(nbt);
                s.markDirty();
                cow = cow(mc);
            }
            case 60 -> {
                chest(mc, 3, 3).getStack(0).getStationNbt().putInt("charge", 2);
                chest(mc, 3, 3).markDirty();
                say("charge is 2 at tick " + recorder("tick"));
            }
            case 72 -> {
                mc.world.setBlock(X + 3, Y + 1, Z + 3, 0);
                mc.world.setBlock(X + 3, Y + 1, Z + 3, Block.CHEST.id);
                chest(mc, 3, 3).setStack(5, new ItemStack(Item.COAL, 9));
            }
            case 89 -> large.more = ""; // the game cannot save as much
            case 81 -> {
                cow.markDead();
                cow(mc).markDead();
                cow = cow(mc);
            }
            case 100, 160 -> {
                mc.changeDimension();
                mc.player.setPosition(mc.player.x + 40, 110, mc.player.z); // not in the portal
            }
            case 230 -> {
                mc.setWorld(null);
                mc.startGame("bbx-second", "bbx-second", 777);
            }
            case 300 -> {
                Odd broken = odd(mc, brokenX = (int) Math.floor(mc.player.x) - X, brokenZ = (int) Math.floor(mc.player.z) + 2 - Z);
                broken.error = "error".equals(System.getProperty("testkit.broken"));
                broken.slots = "slots".equals(System.getProperty("testkit.broken"));
                broken.markDirty();
            }
            case 320 -> {
                say("after a broken block entity: recorder active=" + recorder("active"));
                if (mc.world.getBlockEntity(X + brokenX, Y + 1, Z + brokenZ) instanceof Odd broken) broken.error = broken.slots = false; // the game saves it when it stops
                save("key");
            }
            case 380 -> mc.scheduleStop();
            default -> {
            }
        }
        return true;
    }
}
