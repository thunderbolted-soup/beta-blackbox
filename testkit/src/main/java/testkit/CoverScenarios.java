package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.resource.pack.TexturePack;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;
import org.slf4j.LoggerFactory;

import static testkit.Scenario.X;
import static testkit.Scenario.Y;
import static testkit.Scenario.Z;
import static testkit.Scenario.place;
import static testkit.Scenario.save;
import static testkit.Scenario.say;

/** Statistics, states of the player, effects, the program itself. */
final class CoverScenarios {
    static boolean glWrong;

    private CoverScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        switch (name) {
            case "stats" -> stats(mc, p, t);
            case "around" -> states(mc, p, t);
            case "portal" -> portal(mc, p, t);
            case "fields" -> fields(mc, p, t);
            case "busy" -> { // what the mod itself counts, when everything is compiled: ordinary walking among mobs
                if (t == 20) CauseScenarios.mobs(mc, Integer.getInteger("testkit.mobs", 30));
                if (t == 21) p.updateKey(mc.options.forwardKey.code, true);
                if (t > 21) p.yaw += 10;
                if (t == 1650) mc.scheduleStop();
            }
            case "machine" -> machine(mc, p, t);
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Changes that nobody tells about: a field of the game, fields of a mod, a counter that runs all the time. */
    private static void fields(Minecraft mc, ClientPlayerEntity p, int t) {
        if (t == 20) CauseScenarios.mobs(mc, 3);
        if (t == 40) ((Added) p).testkit$added(7, (net.minecraft.entity.Entity) mc.world.entities.get(mc.world.entities.size() - 1), "secret of Tester");
        if (t == 50) p.stepHeight = 1;
        if (t == 60) mc.world.newWorld = !mc.world.newWorld;
        if (t > 60 && t < 160) ((Added) p).testkit$count();
        if (t == 170) for (Object o : mc.world.entities) if (o != p && o instanceof Added a) a.testkit$added(t, p, null);
        if (t == 180) save("key");
        if (t == 220) mc.scheduleStop();
    }

    private static void slot(Minecraft mc, ClientPlayerEntity p, int slot) {
        mc.interactionManager.clickSlot(p.currentScreenHandler.syncId, slot, 0, false, p);
    }

    private static void stats(Minecraft mc, ClientPlayerEntity p, int t) {
        if (t < 3) return;
        switch (t) {
            case 20 -> { // before the first achievement: refused, and the game says nothing
                p.inventory.main[0] = new ItemStack(Block.PLANKS, 4);
                mc.world.setBlock(X + 1, Y + 1, Z, Block.CRAFTING_TABLE.id);
                mc.setScreen(new net.minecraft.client.gui.screen.ingame.CraftingScreen(p.inventory, mc.world, X + 1, Y + 1, Z));
            }
            case 24 -> {
                for (int i : new int[]{37}) slot(mc, p, i);
                for (int i : new int[]{1, 2, 4, 5}) mc.interactionManager.clickSlot(p.currentScreenHandler.syncId, i, 1, false, p);
            }
            case 26 -> slot(mc, p, 0);
            case 28 -> slot(mc, p, 37);
            case 30 -> mc.setScreen(null);
            case 40 -> Feed.tap(mc.options.inventoryKey.code);
            case 50 -> Feed.tap(mc.options.inventoryKey.code);
            case 60 -> Feed.tap(mc.options.inventoryKey.code);
            case 70 -> Feed.tap(mc.options.inventoryKey.code);
            case 80 -> {
                p.increaseStat(Modded.achievement, 1);
                p.increaseStat(Modded.stat, 3);
            }
            case 90 -> p.updateKey(mc.options.forwardKey.code, true);
            case 520 -> save("key");
            case 560 -> mc.scheduleStop();
            default -> {
            }
        }
        if (t > 90) p.yaw += 5;
        Feed.step();
    }

    private static void states(Minecraft mc, ClientPlayerEntity p, int t) {
        int at = Y + 1;
        switch (t) {
            case 20 -> mc.world.setBlock(X, at, Z, Block.WATER.id);
            case 40 -> clear(mc);
            case 60 -> mc.world.setBlock(X, at, Z - 1, Block.STONE.id);
            case 61 -> mc.world.setBlock(X, at, Z, Block.LADDER.id, 3);
            case 75 -> clear(mc);
            case 80 -> mc.world.setBlock(X, at + 1, Z, Block.STONE.id); // the head in a block
            case 90 -> clear(mc);
            case 95 -> mc.world.setBlock(X, at, Z, Block.LAVA.id);
            case 98 -> clear(mc);
            case 110 -> mc.world.setBlock(X, at, Z, Block.WATER.id);
            case 120 -> clear(mc);
            case 130 -> mc.world.setBlock(X, Y, Z, Block.WOOL.id);
            case 140 -> mc.world.setBlock(X + 1, at, Z, Block.TORCH.id);
            case 150 -> mc.world.worldEvent(1003, X, at, Z, 0);
            case 152 -> mc.world.worldEvent(2001, X, at, Z, Block.STONE.id);
            case 155 -> p.swingHand();
            case 160 -> Feed.tap(mc.options.chatKey.code);
            case 165 -> Feed.type("/gamemode 1");
            case 180 -> Feed.tap(Keyboard.KEY_RETURN);
            case 190 -> Feed.tap(Keyboard.KEY_F5);
            case 195 -> Feed.tap(Keyboard.KEY_F5);
            case 200 -> Feed.tap(Keyboard.KEY_F5);
            case 210 -> {
                for (Object o : mc.texturePacks.getAvailable()) {
                    if (o != mc.texturePacks.selected) {
                        mc.texturePacks.select((TexturePack) o);
                        break;
                    }
                }
            }
            case 230 -> save("key");
            case 270 -> mc.scheduleStop();
            default -> {
            }
        }
        Feed.step();
    }

    private static void clear(Minecraft mc) {
        for (int x = X - 6; x <= X + 6; x++) for (int z = Z - 6; z <= Z + 6; z++) for (int y = Y + 1; y < Y + 4; y++) mc.world.setBlock(x, y, z, 0);
        place(mc.player, Y + 1);
    }

    /** In, out again too early, and in until it carries the player over. */
    private static void portal(Minecraft mc, ClientPlayerEntity p, int t) {
        if (p.dimensionId != 0) {
            if (over++ == 60) mc.scheduleStop();
            return;
        }
        if (t == 20 || t == 80) for (int y = Y + 1; y < Y + 4; y++) mc.world.setBlockWithoutNotifyingNeighbors(X, y, Z, Block.NETHER_PORTAL.id);
        if (t == 50) clear(mc);
    }

    private static int over;

    private static void machine(Minecraft mc, ClientPlayerEntity p, int t) {
        String home = System.getProperty("user.home"), owner = System.getProperty("user.name");
        switch (t) {
            case 20 -> LoggerFactory.getLogger("testkit").warn("a warning of a mod about " + home + "\\secret.txt and " + owner + " and Tester");
            case 22 -> LoggerFactory.getLogger("testkit").error("an error of a mod", new IllegalStateException("no " + home + "/file"));
            case 24 -> new RuntimeException("printed for " + owner).printStackTrace();
            case 26 -> System.out.println("an ordinary line, nobody needs it");
            case 28 -> System.out.println("CHECKSUM MISMATCH");
            case 40 -> glWrong = true;
            case 48 -> glWrong = false;
            case 60 -> {
                try {
                    Thread.sleep(130);
                } catch (InterruptedException e) {
                    say("FAILED sleep");
                }
            }
            case 90 -> System.gc();
            case 300 -> save("key");
            case 340 -> mc.scheduleStop();
            default -> {
            }
        }
        if (t > 30 && t < 38) LoggerFactory.getLogger("testkit").warn("the same warning number " + t);
    }

    /** In the middle of a frame, between the two questions the game asks. */
    static void frame() {
        if (glWrong) GL11.glEnable(0x9999);
    }
}
