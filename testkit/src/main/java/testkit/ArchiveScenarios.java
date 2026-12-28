package testkit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.TitleScreen;
import org.lwjgl.input.Keyboard;

import java.io.File;
import java.util.Arrays;

import static testkit.Scenario.*;
import static testkit.ViewerScenarios.ask;
import static testkit.ViewerScenarios.mc;
import static testkit.ViewerScenarios.picture;
import static testkit.ViewerScenarios.screen;

/**
 * archive: the list of recordings, in a window of -Dtestkit.size=WxH. What is in blackbox/moments is put there beforehand,
 * with --keep yes. Looks at it, asks and does not delete, deletes, keeps, makes one file.
 * frompause: plays 40 seconds without saving, goes to the recordings out of the pause, watches the game that has just been
 * played, and goes back into the world.
 */
final class ArchiveScenarios {
    private static long began;
    private static double[] stood;
    private static int blocks;

    private ArchiveScenarios() {
    }

    static void tick(int t, Minecraft game) {
        if (t == 1) for (String s : new String[]{"saveOnJump", "saveOnDamage", "saveOnDeath"}) set(s, false);
        if (NAME.equals("frompause")) {
            if (t == 100) for (int y = 1; y < 4; y++) game.world.setBlock(X + 2, Y + y, Z + 2, net.minecraft.block.Block.GOLD_BLOCK.id);
            if (t == 700) {
                stood = new double[]{game.player.x, game.player.y, game.player.z};
                game.setScreen(new net.minecraft.client.gui.screen.GameMenuScreen());
                ViewerScenarios.watching = true;
                Feed.rest(5);
                picture("pause");
                Feed.push(17303);
                ViewerScenarios.wait(() -> screen().endsWith("RecordingsScreen"), 200);
                Feed.rest(5);
                picture("last");
                Feed.then(() -> say("in the list: " + ask("told", null, null)));
                Feed.push(1);
                ViewerScenarios.wait(() -> screen().endsWith("ViewerScreen"), 600);
                Feed.then(() -> say((screen().endsWith("ViewerScreen") ? "ok" : "FAILED " + ask("trouble", null, null)) + " the last game is opened, ticks " + ask("first", null, null) + ".." + ask("last", null, null)));
                ViewerScenarios.loaded();
                picture("watched");
                Feed.tap(Keyboard.KEY_ESCAPE);
                ViewerScenarios.wait(() -> screen().endsWith("RecordingsScreen"), 100);
                Feed.then(() -> say("after it: " + ask("told", null, null)));
                Feed.rest(5);
                picture("after");
                Feed.tap(Keyboard.KEY_ESCAPE);
                ViewerScenarios.wait(() -> mc.world != null && !mc.world.isRemote && mc.currentScreen == null, 400);
                Feed.rest(20);
                Feed.then(() -> say((mc.world != null && !mc.world.isRemote && Math.abs(mc.player.x - stood[0]) + Math.abs(mc.player.z - stood[2]) < 0.1 && mc.world.getBlockId(X + 2, Y + 2, Z + 2) == net.minecraft.block.Block.GOLD_BLOCK.id ? "ok" : "FAILED")
                        + " back in the same world at the same place, recorded up to " + recorder("tick")));
                picture("back");
                Feed.then(mc::scheduleStop);
            }
            return;
        }
        if (t != 40) return;
        ViewerScenarios.leave(game);
        ViewerScenarios.watching = true;
        String[] size = System.getProperty("testkit.size", "854x480").split("x");
        ViewerScenarios.wait(() -> mc.currentScreen instanceof TitleScreen, 100);
        Feed.then(() -> ReviewScenarios.resize(Integer.parseInt(size[0]), Integer.parseInt(size[1])));
        Feed.rest(20);
        Feed.then(() -> {
            began = System.nanoTime();
            Feed.at(17303, true);
        });
        Feed.then(() -> Feed.at(17303, false));
        ViewerScenarios.wait(() -> screen().endsWith("RecordingsScreen"), 100);
        Feed.then(() -> say("the list was there in " + took / 1_000_000 + " ms, files " + files("moments")));
        ViewerScenarios.wait(() -> (boolean) ask("covered", null, null), 1200);
        Feed.then(() -> say("all covers in " + (System.nanoTime() - began) / 1_000_000 + " ms"));
        Feed.rest(3);
        picture("list");
        Feed.then(() -> say("told: " + ask("told", null, null)));
        for (int i = 0; i < 4; i++) Feed.tap(Keyboard.KEY_DOWN);
        Feed.push(3);
        Feed.rest(3);
        picture("kept");
        Feed.push(5);
        Feed.rest(3);
        picture("ask");
        Feed.then(() -> blocks = files("moments"));
        Feed.push(1);
        Feed.rest(3);
        Feed.then(() -> say((files("moments") == blocks ? "ok" : "FAILED") + " not deleted: " + files("moments")));
        Feed.push(5);
        Feed.push(0);
        Feed.rest(5);
        Feed.then(() -> say((files("moments") == blocks - 1 ? "ok" : "FAILED") + " deleted: " + files("moments") + " " + ask("trouble", null, null)));
        Feed.push(4);
        ViewerScenarios.wait(() -> files("exported") > 0 && ask("trouble", null, null) != null, 400);
        Feed.rest(3);
        Feed.then(() -> say((files("exported") == 1 ? "ok" : "FAILED") + " exported: " + ask("trouble", null, null)));
        picture("exported");
        for (int i = 0; i < 200; i++) Feed.tap(Keyboard.KEY_DOWN);
        Feed.rest(20);
        picture("end");
        Feed.tap(Keyboard.KEY_ESCAPE);
        Feed.rest(5);
        Feed.then(mc::scheduleStop);
    }

    private static long took;

    /** From the click to the first frame with the list in it. */
    static void frame() {
        if (began != 0 && took == 0 && mc != null && screen().endsWith("RecordingsScreen")) took = System.nanoTime() - began;
    }

    private static int files(String folder) {
        String[] all = new File(Minecraft.getRunDirectory(), "blackbox/" + folder).list((d, f) -> f.endsWith(".bbx"));
        return all == null ? 0 : (int) Arrays.stream(all).count();
    }
}
