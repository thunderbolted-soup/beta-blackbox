package testkit;

import blackbox.core.Category;
import blackbox.core.Level;
import blackbox.core.Levels;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.world.LightType;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;
import org.lwjgl.opengl.GL11;

import static testkit.CauseScenarios.*;
import static testkit.LevelScenarios.levels;
import static testkit.Scenario.*;

/**
 * picture: what the renderer builds and from what. A night, a lamp put and taken; then light spoiled behind the back of the
 * renderer, a block changed the same way, both put right by building anew; the sides of the blocks around, a switch of
 * OpenGL that somebody forgot, and the chat open while small pictures are taken (-Dblackbox.mode=detailed).
 * hiders: pigs that stand still: in sight, behind the player, behind a wall, far away; then the player turns round and the
 * wall is gone. Every line of the log says what should be found at which tick of the recording.
 */
final class RenderScenarios {
    private static final Entity[] PIGS = new Entity[4];
    private static final double[][] STAND = {{3.5, 5.5}, {0.5, -6.5}, {-5.5, 8.5}, {0.5, 90}};
    private static final String[] WHERE = {"in sight", "behind the back", "behind the wall", "far away"};

    private static Levels before;

    private RenderScenarios() {
    }

    private static void mark(String what) {
        say("at tick " + recorder("tick") + ": " + what);
    }

    private static FlattenedChunk chunk(Minecraft mc) {
        return (FlattenedChunk) mc.world.getChunk(X >> 4, Z >> 4);
    }

    static boolean tick(String name, int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        if (name.equals("hiders")) {
            hiders(mc, p, t);
            return true;
        }
        if (!name.equals("picture")) return false;
        p.velocityX = p.velocityZ = 0;
        if (t < 800) look(p, 0, 35);
        switch (t) {
            case 7 -> mc.world.setTime(18000);
            case 200 -> {
                mark("lamp put at (8,101,12): built because of a block, and of light");
                mc.world.setBlock(X, Y + 1, Z + 4, Block.GLOWSTONE.id);
            }
            case 260 -> {
                mark("lamp gone");
                mc.world.setBlock(X, Y + 1, Z + 4, 0);
            }
            case 400 -> {
                mark("nothing may be stale until here; light 13 written at (4..6,101,10..12) and nobody told");
                for (int x = 4; x <= 6; x++) for (int z = 10; z <= 12; z++) chunk(mc).sections[Y + 1 >> 4].setLight(LightType.BLOCK, x, Y + 1 & 15, z, 13);
                chunk(mc).setLight(LightType.BLOCK, 5, Y + 1, 11, 13); // one of them in the way everybody writes it, so that it is looked at
            }
            case 540 -> {
                mark("told now: built anew, it was stale");
                mc.world.setBlocksDirty(4, Y, 10, 6, Y + 2, 12);
            }
            case 660 -> {
                mark("cobblestone at (10,100,10) and nobody told");
                chunk(mc).setBlock(10, Y, 10, Block.COBBLESTONE.id);
            }
            case 800 -> {
                mark("put right");
                mc.world.setBlocksDirty(10, Y, 10, 10, Y, 10);
            }
            case 820 -> {
                mark("sides within 3 blocks from here on, for 40 ticks");
                before = ((blackbox.core.Settings) recorder("settings")).levels;
                levels(before.with(Category.RENDER, Level.INFO, Level.TRACE).narrowed(-1, 3));
            }
            case 825 -> mc.world.setBlocksDirty(X - 2, Y, Z - 2, X + 2, Y + 1, Z + 2);
            case 860 -> levels(before);
            case 900 -> {
                mark("stencil test forgotten, for 60 ticks");
                GL11.glEnable(GL11.GL_STENCIL_TEST);
            }
            case 960 -> GL11.glDisable(GL11.GL_STENCIL_TEST);
            case 1000 -> {
                mark("chat open, for 60 ticks: no small pictures");
                mc.setScreen(new ChatScreen());
            }
            case 1060 -> {
                mark("chat shut");
                mc.setScreen(null);
            }
            case 1120 -> save("key");
            case 1140 -> mc.scheduleStop();
        }
        return true;
    }

    private static void hiders(Minecraft mc, ClientPlayerEntity p, int t) {
        p.velocityX = p.velocityZ = 0;
        if (t < 20) return;
        if (t == 20) {
            for (int x = X - 9; x <= X - 3; x++) for (int y = Y + 1; y <= Y + 4; y++) mc.world.setBlock(x, y, Z + 6, Block.STONE.id);
            for (int z = Z + 80; z < Z + 100; z++) for (int x = X - 3; x <= X + 3; x++) {
                mc.world.setBlock(x, Y, z, Block.STONE.id);
                for (int y = Y + 1; y < Y + 5; y++) mc.world.setBlock(x, y, z, 0);
            }
            for (int i = 0; i < PIGS.length; i++) {
                PIGS[i] = spawn(mc, new PigEntity(mc.world), X + STAND[i][0], Z + STAND[i][1]);
                say("pig#" + PIGS[i].id + " " + WHERE[i]);
            }
        }
        for (int i = 0; i < PIGS.length; i++) {
            PIGS[i].velocityX = PIGS[i].velocityZ = 0;
            PIGS[i].setPosition(X + STAND[i][0], Y + 1.01, Z + STAND[i][1]);
        }
        look(p, t < 200 ? 0 : 180, 0);
        if (t == 200) mark("the player turns round");
        if (t == 300) {
            mark("and back, the wall is gone");
            for (int x = X - 9; x <= X - 3; x++) for (int y = Y + 1; y <= Y + 4; y++) mc.world.setBlock(x, y, Z + 6, 0);
        }
        if (t >= 300) look(p, 0, 0);
        if (t == 400) save("key");
        if (t == 420) mc.scheduleStop();
    }
}
