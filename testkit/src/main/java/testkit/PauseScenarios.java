package testkit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.GameMenuScreen;

import static testkit.CauseScenarios.keepOnlySeconds;
import static testkit.Scenario.*;

/**
 * pausing: twenty seconds of play, a menu for -Dtestkit.pause=SECONDS, three times longer than the black box remembers
 * (-Dtestkit.keep), a little more play and a moment. All that was played has to be in it.
 */
final class PauseScenarios {
    private PauseScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        if (!name.equals("pausing")) return false;
        int back = 400 + 20 * Integer.getInteger("testkit.pause", 75); // the game counts ticks in a menu too, the recording does not
        if (t == 20) keepOnlySeconds(Integer.getInteger("testkit.keep", 25));
        if (t % 40 == 30 && (t < 400 || t > back)) place(mc.player, Y + 3);
        if (t == 400) {
            say("menu at tick " + recorder("tick"));
            mc.setScreen(new GameMenuScreen());
        }
        if (t == back) {
            say("the menu is closed at tick " + recorder("tick"));
            mc.setScreen(null);
        }
        if (t == back + 60) save("key");
        if (t == back + 80) mc.scheduleStop();
        return true;
    }
}
