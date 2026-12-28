package testkit;

import net.minecraft.block.Block;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.DispenserBlockEntity;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.screen.ingame.SignEditScreen;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import testkit.mixin.EntityAccess;
import testkit.mixin.FishingBobberAccess;
import testkit.mixin.HandledScreenInvoker;

import java.util.Map;
import java.util.TreeMap;

import static testkit.CauseScenarios.*;
import static testkit.Scenario.*;

/** What the player does: items | deeds | beds | bedmap | wheel */
public final class InteractScenarios {
    /** The left button is held down, as far as the game can tell. */
    public static boolean digging;

    private InteractScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        switch (name) {
            case "items" -> items(mc, p, t);
            case "deeds" -> deeds(mc, p, t);
            case "beds" -> beds(mc, p, t);
            case "bedmap" -> {
                if (t == 7) mc.world.setTime(18000);
                if (t == 40) for (int dir = 0; dir < 4; dir += 2) bedMap(mc, p, dir);
                if (t == 60) mc.scheduleStop();
            }
            case "wheel" -> wheel(mc, p, t);
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void step(String name) {
        say("step t=" + recorder("tick") + " " + name);
    }

    static void bed(Minecraft mc, int x, int y, int z, int dir) {
        int[] to = net.minecraft.block.BedBlock.BED_OFFSETS[dir];
        mc.world.setBlockWithoutNotifyingNeighbors(x, y, z, Block.BED.id, dir);
        mc.world.setBlock(x + to[0], y, z + to[1], Block.BED.id, dir | 8);
        mc.world.blockUpdateEvent(x, y, z);
    }

    /** A click with the mouse on a cell, through the screen and every mod in it. */
    static void click(Minecraft mc, int slot, int button) {
        if (!(mc.currentScreen instanceof HandledScreen screen)) {
            say("FAILED no screen for slot " + slot);
            return;
        }
        Slot s = screen.handler.getSlot(slot);
        HandledScreenInvoker hands = (HandledScreenInvoker) screen;
        int x = (screen.width - hands.testkit$width()) / 2 + s.x + 8, y = (screen.height - hands.testkit$height()) / 2 + s.y + 8;
        hands.testkit$click(x, y, button);
        hands.testkit$release(x, y, button);
    }

    /** What the cursor holds, the way the game itself does it: InventoryTweaks waits for more of a real mouse than there is here. */
    private static void put(Minecraft mc, ClientPlayerEntity p, int slot) {
        mc.interactionManager.clickSlot(p.currentScreenHandler.syncId, slot, 0, false, p);
    }

    private static void items(Minecraft mc, ClientPlayerEntity p, int t) {
        switch (t) {
            case 20 -> {
                mc.world.setBlock(X, Y + 1, Z + 2, Block.CHEST.id);
                hold(p, new ItemStack(Block.STONE, 64));
                p.inventory.main[1] = new ItemStack(Block.LOG, 2);
                look(p, 0, 29);
                step("chest");
            }
            case 25 -> CauseScenarios.click(mc, 1);
            case 30 -> click(mc, 27 + 27, 0); // the stone on the cursor
            case 34 -> click(mc, 5, 1); // one into the chest
            case 38 -> click(mc, 6, 0); // the rest too
            case 42 -> mc.interactionManager.clickSlot(p.currentScreenHandler.syncId, 6, 0, true, p); // back with shift, no mod in between
            case 46 -> p.closeHandledScreen();
            case 50 -> {
                step("drop and pick up");
                p.inventory.selectedSlot = 8;
                p.inventory.main[8] = new ItemStack(Item.WHEAT, 3);
            }
            case 52 -> p.dropSelectedItem();
            case 60 -> {
                ItemEntity e = new ItemEntity(mc.world, p.x, Y + 1.2, p.z, new ItemStack(Item.DIAMOND, 2));
                mc.world.spawnEntity(e);
            }
            case 70 -> {
                step("craft");
                mc.setScreen(new InventoryScreen(p));
            }
            case 72 -> click(mc, 36 + 1, 0);
            case 76 -> put(mc, p, 1);
            case 80 -> click(mc, 0, 0);
            case 84 -> p.closeHandledScreen(); // four planks on the cursor and one log in the grid fall out
            case 95 -> {
                step("nobody says who");
                p.inventory.main[20] = new ItemStack(Item.DIAMOND_SWORD, 1, 7);
            }
            case 100 -> {
                step("furnace");
                mc.world.setBlock(X, Y + 1, Z + 2, 0);
                mc.world.setBlock(X, Y + 1, Z + 2, Block.FURNACE.id);
                FurnaceBlockEntity f = (FurnaceBlockEntity) mc.world.getBlockEntity(X, Y + 1, Z + 2);
                f.setStack(0, new ItemStack(Block.IRON_ORE, 2));
                f.setStack(1, new ItemStack(Item.COAL, 1));
                f.cookTime = 0;
            }
            case 105 -> CauseScenarios.click(mc, 1);
            case 106 -> ((FurnaceBlockEntity) mc.world.getBlockEntity(X, Y + 1, Z + 2)).cookTime = 195;
            case 118 -> click(mc, 2, 0);
            case 122 -> put(mc, p, 30 + 3);
            case 126 -> p.closeHandledScreen();
            case 130 -> {
                step("dig: let go, look away, finish, the shovel breaks");
                mc.world.setBlock(X, Y + 1, Z + 2, 0);
                mc.world.setBlock(X, Y + 1, Z + 2, Block.DIRT.id);
                mc.world.setBlock(X, Y + 2, Z + 2, Block.DIRT.id);
                hold(p, new ItemStack(Item.WOODEN_SHOVEL, 1, 59));
                look(p, 0, 29);
            }
            case 132 -> {
                CauseScenarios.click(mc, 0);
                digging = true;
            }
            case 136 -> digging = false;
            case 140 -> digging = true;
            case 143 -> look(p, 0, 5);
            case 146 -> look(p, 0, 29);
            case 175 -> {
                digging = false;
                step("a chest of two");
                mc.world.setBlock(X, Y + 2, Z + 2, 0);
                mc.world.setBlock(X, Y + 1, Z + 2, Block.CHEST.id);
                mc.world.setBlock(X + 1, Y + 1, Z + 2, Block.CHEST.id);
                ((ChestBlockEntity) mc.world.getBlockEntity(X, Y + 1, Z + 2)).setStack(3, new ItemStack(Block.WOOL, 5, 14));
                hold(p, new ItemStack(Item.IRON_SWORD, 1, 100));
            }
            case 180 -> CauseScenarios.click(mc, 1);
            case 185 -> click(mc, 3, 0);
            case 188 -> put(mc, p, 27 + 2);
            case 192 -> p.closeHandledScreen();
            case 200 -> save("key");
            case 420 -> mc.scheduleStop();
            default -> {
            }
        }
    }

    private static void deeds(Minecraft mc, ClientPlayerEntity p, int t) {
        final int bx = X, by = Y + 1, bz = Z + 2;
        switch (t) {
            case 20 -> {
                step("bucket");
                hold(p, new ItemStack(Item.WATER_BUCKET));
                look(p, 0, 50);
            }
            case 24, 30 -> CauseScenarios.click(mc, 1);
            case 36 -> {
                step("sign");
                platform(mc, 5);
                hold(p, new ItemStack(Item.SIGN));
            }
            case 38 -> CauseScenarios.click(mc, 1);
            case 42 -> {
                if (mc.currentScreen instanceof SignEditScreen) {
                    for (Object e : mc.world.blockEntities) if (e instanceof net.minecraft.block.entity.SignBlockEntity s) s.texts[1] = "secret";
                    mc.setScreen(null);
                } else say("FAILED no sign screen");
            }
            case 48 -> {
                step("note, then covered");
                platform(mc, 5);
                mc.world.setBlock(bx, by, bz, Block.NOTE_BLOCK.id);
                hold(p, null);
                look(p, 0, 29);
            }
            case 50 -> CauseScenarios.click(mc, 1);
            case 52 -> mc.world.setBlock(bx, by + 1, bz, Block.STONE.id);
            case 54 -> CauseScenarios.click(mc, 1);
            case 60 -> {
                step("cake: not hungry, hungry");
                platform(mc, 5);
                mc.world.setBlock(bx, by, bz, Block.CAKE.id);
                look(p, 0, 35);
            }
            case 62 -> CauseScenarios.click(mc, 1);
            case 64 -> p.damage(null, 6);
            case 66 -> CauseScenarios.click(mc, 1);
            case 72 -> {
                step("painting: hung, knocked down");
                platform(mc, 5);
                for (int dx = -2; dx <= 2; dx++) for (int dy = 0; dy < 4; dy++) mc.world.setBlock(bx + dx, by + dy, bz, Block.STONE.id);
                hold(p, new ItemStack(Item.PAINTING));
                look(p, 0, 5);
            }
            case 74 -> CauseScenarios.click(mc, 1);
            case 78 -> CauseScenarios.click(mc, 0);
            case 700 -> {
                step("dispenser: empty, arrow");
                platform(mc, 5);
                place(p, Y + 1);
                hold(p, null);
                mc.world.setBlock(X + 2, Y + 1, Z, Block.DISPENSER.id);
                mc.world.setBlockMeta(X + 2, Y + 1, Z, 4); // at the player
                mc.world.setBlock(X + 2, Y + 1, Z + 1, Block.LEVER.id, 5);
                look(p, -63, 27);
            }
            case 702, 742 -> CauseScenarios.click(mc, 1);
            case 730 -> CauseScenarios.click(mc, 1);
            case 740 -> ((DispenserBlockEntity) mc.world.getBlockEntity(X + 2, Y + 1, Z)).setStack(4, new ItemStack(Item.ARROW, 1));
            case 110 -> {
                step("map, portal for a moment");
                new ItemStack(Item.MAP).onCraft(mc.world, p);
                mc.world.setBlockWithoutNotifyingNeighbors(X, Y + 1, Z, Block.NETHER_PORTAL.id);
            }
            case 115 -> mc.world.setBlock(X, Y + 1, Z, 0);
            case 126 -> {
                step("plate under a pig");
                platform(mc, 5);
                mc.world.setBlock(X + 3, Y + 1, Z, Block.STONE_PRESSURE_PLATE.id);
                spawn(mc, new PigEntity(mc.world), X + 3.5, Z + 0.5);
                spawn(mc, new PigEntity(mc.world), X + 3.7, Z + 0.7);
            }
            case 140 -> {
                step("web and farmland");
                platform(mc, 5);
                mc.world.setBlock(X, Y + 1, Z, Block.COBWEB.id);
                for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= -2; dz++) mc.world.setBlock(X + dx, Y, Z + dz, Block.FARMLAND.id);
            }
            case 146 -> mc.world.setBlock(X, Y + 1, Z, 0);
            case 150 -> {
                look(p, 180, 0);
                p.setPosition(X + 0.5, Y + 1 + 1.63, Z - 1.5);
                p.updateKey(mc.options.forwardKey.code, true);
            }
            case 154, 159, 164, 169 -> look(p, t % 10 == 4 ? 0 : 180, 0);
            case 172 -> p.updateKey(mc.options.forwardKey.code, false);
            case 600 -> {
                step("farmland");
                platform(mc, 5);
                for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) mc.world.setBlock(X + dx, Y, Z + dz, Block.FARMLAND.id);
                place(p, Y + 1);
                p.updateKey(mc.options.forwardKey.code, true);
            }
            case 690 -> p.updateKey(mc.options.forwardKey.code, false);
            case 176 -> {
                step("piston pushes the player");
                platform(mc, 5);
                place(p, Y + 1);
                mc.world.setBlock(X - 1, Y + 1, Z, Block.PISTON.id, 5); // its face to the east, where the player stands
                mc.world.setBlock(X - 1, Y + 1, Z + 1, Block.LEVER.id, 5);
                hold(p, null);
                look(p, 45, 40);
            }
            case 180 -> CauseScenarios.click(mc, 1);
            case 200 -> {
                step("jukebox");
                platform(mc, 5);
                place(p, Y + 1);
                mc.world.setBlock(bx, by, bz, Block.JUKEBOX.id);
                hold(p, new ItemStack(Item.RECORD_CAT));
                look(p, 0, 29);
            }
            case 204, 330 -> CauseScenarios.click(mc, 1);
            case 340 -> {
                step("fishing: put away, bite, caught");
                platform(mc, 5);
                for (int dx = -2; dx <= 2; dx++) for (int dz = 2; dz <= 6; dz++) mc.world.setBlock(X + dx, Y, Z + dz, Block.WATER.id);
                hold(p, new ItemStack(Item.FISHING_ROD));
                look(p, 0, 35);
            }
            case 344, 360 -> CauseScenarios.click(mc, 1);
            case 352 -> p.inventory.selectedSlot = 5;
            case 356 -> p.inventory.selectedSlot = 0;
            case 790 -> save("key");
            case 1010 -> mc.scheduleStop();
            default -> {
                if (t > 380 && t < 590 && p.fishHook != null) fish(mc, p.fishHook);
                if (t > 600 && t < 690) p.yaw += 8;
            }
        }
    }

    private static int bites;

    /** Lets the first fish go and pulls the second. Its luck is one in five hundred a tick, so the dice are loaded. */
    private static void fish(Minecraft mc, FishingBobberEntity hook) {
        FishingBobberAccess luck = (FishingBobberAccess) hook;
        int now = luck.testkit$countdown();
        if (now == 0 && bites < 2) {
            ((EntityAccess) hook).testkit$random(new java.util.Random() { // the game asks for one in five hundred
                @Override
                public int nextInt(int n) {
                    return n >= 300 ? 0 : super.nextInt(n);
                }
            });
            bites++;
        } else if (now > 20) {
            luck.testkit$countdown(20);
        } else if (now == 12) {
            ((EntityAccess) hook).testkit$random(new java.util.Random());
        } else if (bites == 2 && now > 0 && now < 8) {
            bites++;
            CauseScenarios.click(mc, 1);
        }
    }

    /** Day, too far, the same bed from nearer after two refusals, morning, death, a bed that is gone. */
    private static void beds(Minecraft mc, ClientPlayerEntity p, int t) {
        final int bz = Z + 2;
        switch (t) {
            case 20 -> {
                bed(mc, X, Y + 1, bz, 0);
                hold(p, null);
                look(p, 0, 35);
                step("day");
            }
            case 25 -> CauseScenarios.click(mc, 1);
            case 30 -> mc.world.setTime(18000);
            case 40 -> {
                step("night, too far, twice");
                p.setPosition(X + 0.5, Y + 1 + 1.63, Z - 0.7);
                look(p, 0, 20);
            }
            case 45, 55 -> CauseScenarios.click(mc, 1);
            case 60 -> {
                step("nearer");
                place(p, Y + 1);
                look(p, 0, 35);
            }
            case 65 -> CauseScenarios.click(mc, 1);
            case 190 -> hold(p, new ItemStack(Item.BREAD, 1));
            case 200 -> {
                step("morning passed, sleeping=" + p.isSleeping() + " time=" + mc.world.getTime() % 24000);
                p.damage(null, 100);
            }
            case 215 -> p.respawn();
            case 230 -> {
                step("at the bed: " + p.x + " " + p.z + ", now without it");
                platform(mc, 5);
                p.damage(null, 100);
            }
            case 245 -> p.respawn();
            case 255 -> save("key");
            case 470 -> mc.scheduleStop();
            default -> {
            }
        }
    }

    /**
     * From which places a bed that the crosshair touches lets the player in at night. Every quarter of a block around it, from the floor,
     * from a slab and from a block, looking at both halves.
     */
    private static void bedMap(Minecraft mc, ClientPlayerEntity p, int dir) {
        int fx = X, fz = Z, by = Y + 1;
        int[] to = net.minecraft.block.BedBlock.BED_OFFSETS[dir];
        platform(mc, 8);
        bed(mc, fx, by, fz, dir);
        double[] heights = {0, 0.5, 1};
        for (double up : heights) {
            Map<String, Integer> count = new TreeMap<>();
            for (int i = -24; i <= 24; i++) for (int j = -24; j <= 24; j++) for (int half = 0; half < 2; half++) {
                double x = fx + 0.5 + i / 4.0, z = fz + 0.5 + j / 4.0, tx = fx + half * to[0] + 0.5, tz = fz + half * to[1] + 0.5;
                if (Math.abs(x - tx) < 0.8 && Math.abs(z - tz) < 0.8) continue;
                p.setPosition(x, by + up + 1.63, z);
                p.prevX = p.x;
                p.prevY = p.y;
                p.prevZ = p.z;
                double dx = tx - x, dz = tz - z, dy = by + 0.4 - (by + up + 1.63);
                look(p, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) Math.toDegrees(Math.atan2(-dy, Math.hypot(dx, dz))));
                mc.gameRenderer.updateTargetedEntity(1);
                var hit = mc.crosshairTarget;
                if (hit == null || hit.type != net.minecraft.util.hit.HitResultType.BLOCK || mc.world.getBlockId(hit.blockX, hit.blockY, hit.blockZ) != Block.BED.id) continue;
                CauseScenarios.click(mc, 1);
                boolean in = p.isSleeping();
                count.merge((in ? "in" : "silently refused") + (half == 0 ? " foot" : " pillow"), 1, Integer::sum);
                if (in) p.wakeUp(true, true, false);
            }
            say("bedmap dir=" + dir + " standing " + up + " above its floor: " + count);
        }
        place(p, Y + 1);
    }

    /** The real mouse: the wheel over a cell, a held button on a bed. The window needs focus: --alone yes. */
    private static void wheel(Minecraft mc, ClientPlayerEntity p, int t) {
        switch (t) {
            case 20 -> {
                mc.world.setBlock(X, Y + 1, Z + 2, Block.CHEST.id);
                hold(p, new ItemStack(Block.STONE, 64));
                look(p, 0, 29);
            }
            case 40 -> CauseScenarios.click(mc, 1);
            case 50 -> {
                HandledScreen screen = (HandledScreen) mc.currentScreen;
                HandledScreenInvoker hands = (HandledScreenInvoker) screen;
                Slot s = screen.handler.getSlot(54);
                double k = (double) mc.displayWidth / screen.width;
                int x = (int) (((screen.width - hands.testkit$width()) / 2 + s.x + 8) * k), y = (int) (((screen.height - hands.testkit$height()) / 2 + s.y + 8) * k);
                robot(r -> {
                    point(r, x, y);
                    if (!over("wheel")) return;
                    r.mouseWheel(-1);
                    r.delay(200);
                    r.mouseWheel(-1);
                    r.delay(200);
                    r.mouseWheel(1);
                });
            }
            case 90 -> p.closeHandledScreen();
            case 95 -> {
                mc.world.setTime(18000);
                mc.world.setBlock(X, Y + 1, Z + 2, 0);
                bed(mc, X, Y + 1, Z + 2, 0);
                hold(p, null);
                look(p, 0, 35);
                mc.lockMouse();
            }
            case 105 -> robot(r -> point(r, mc.displayWidth / 2, mc.displayHeight / 2));
            case 115 -> {
                look(p, 0, 35);
                robot(r -> press(r, 0));
            }
            case 130 -> {
                say("sleeping=" + p.isSleeping());
                if (p.isSleeping()) p.wakeUp(true, true, false);
                place(p, Y + 1);
                look(p, 0, 35);
            }
            case 140 -> { // the press waits while the game hangs
                robot(r -> press(r, 30));
                long until = System.nanoTime() + 150_000_000;
                while (System.nanoTime() < until) Thread.onSpinWait();
            }
            case 150 -> say("sleeping=" + p.isSleeping());
            case 160 -> save("key");
            case 380 -> mc.scheduleStop();
            default -> {
            }
        }
    }

    /** Pixels of the window. A screen that is scaled counts for Java in larger ones. */
    private static void point(java.awt.Robot r, int x, int y) {
        double scale = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform().getScaleX();
        int border = (org.lwjgl.opengl.Display.getWidth() < 900 ? 8 : 0), title = border == 0 ? 0 : 31;
        r.mouseMove((int) ((org.lwjgl.opengl.Display.getX() + border + x) / scale), (int) ((org.lwjgl.opengl.Display.getY() + title + y) / scale));
        r.delay(200);
        say("pointer over " + org.lwjgl.input.Mouse.getX() + "," + org.lwjgl.input.Mouse.getY() + " meant " + x + "," + (org.lwjgl.opengl.Display.getHeight() - y) + " scale " + scale);
    }

    /** Never touches somebody else's window. */
    private static boolean over(String what) {
        boolean mine = org.lwjgl.opengl.Display.isActive() && org.lwjgl.input.Mouse.isInsideWindow();
        say((mine ? "real: " : "SKIPPED, not over the window: ") + what);
        return mine;
    }

    private static void press(java.awt.Robot r, int after) {
        if (!over("right button")) return;
        r.delay(after);
        r.mousePress(java.awt.event.InputEvent.BUTTON3_DOWN_MASK);
        r.delay(60);
        r.mouseRelease(java.awt.event.InputEvent.BUTTON3_DOWN_MASK);
    }

    private static void robot(java.util.function.Consumer<java.awt.Robot> work) {
        new Thread(() -> {
            try {
                work.accept(Scenario.hands());
            } catch (Exception e) {
                say("FAILED robot: " + e);
            }
        }).start();
    }
}
