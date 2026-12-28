package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;

import java.awt.Robot;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

import static testkit.CauseScenarios.look;
import static testkit.CauseScenarios.spawn;
import static testkit.Feed.*;
import static testkit.Scenario.*;

/**
 * input: every kind of press and what came of it. secret, secretkill, secretcrash: passwords are typed everywhere, and none
 * may be found afterwards. Their presses are put into the queues of LWJGL. realkeys, focus, leave (with --without gambac), window: the real keyboard, through
 * java.awt.Robot, only while the window of the test has focus; run them with --alone yes.
 */
public final class InputScenarios {
    /** Presses go into the queues and the cursor of the user is left alone. */
    public static final boolean FED = java.util.Set.of("input", "secret", "secretkill", "secretcrash", "play").contains(System.getProperty("testkit.scenario", ""));
    /** Comma separated, see tools/secrets.py. */
    private static final String[] SECRETS = System.getProperty("testkit.secrets", "").split(",");
    /** What the clipboard says while a scenario runs: the real one is not touched. */
    public static String clipboard;
    /** The pause menu may open: otherwise the testkit keeps it away, the window has no focus. */
    public static boolean escape;
    private static boolean ready;
    private static volatile boolean done;

    private InputScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        if (!java.util.Set.of("input", "secret", "secretkill", "secretcrash", "realkeys", "focus", "leave", "window").contains(name)) return false;
        if (t < 30) return true;
        ClientPlayerEntity p = mc.player;
        if (FED) {
            if (!ready) {
                ready = true;
                mc.lockMouse();
                if (name.equals("input")) input(mc, p);
                else secrets(mc, name);
                rest(30);
            }
            if (!step()) mc.scheduleStop();
        } else {
            if (!ready) {
                ready = true;
                Thread hands = new Thread(() -> hands(mc, name), "testkit hands");
                hands.setDaemon(true);
                hands.start();
            }
            if (done) mc.scheduleStop();
        }
        return true;
    }

    private static void input(Minecraft mc, ClientPlayerEntity p) {
        mark("walk");
        then(() -> key(Keyboard.KEY_W, true, 'w'));
        rest(10);
        then(() -> key(Keyboard.KEY_D, true, 'd'));
        rest(5);
        then(() -> key(Keyboard.KEY_D, false, (char) 0));
        rest(5);
        then(() -> key(Keyboard.KEY_W, false, (char) 0));
        rest(5);
        mark("too short");
        then(() -> {
            key(Keyboard.KEY_S, true, 's');
            key(Keyboard.KEY_S, false, (char) 0);
        });
        rest(5);
        mark("jump, and once more in the air");
        tap(Keyboard.KEY_SPACE);
        rest(3);
        tap(Keyboard.KEY_SPACE);
        rest(20);
        mark("bound to nothing");
        tap(Keyboard.KEY_BACKSLASH);
        mark("a hit");
        then(() -> {
            place(p, Y + 1);
            look(p, 0, 45);
            Entity pig = spawn(mc, new PigEntity(mc.world), X + 0.5, Z + 1.8);
            say("pig#" + pig.id);
        });
        rest(3);
        press(LEFT, 2);
        rest(2);
        then(() -> {
            for (Object e : mc.world.entities) if (e instanceof PigEntity pig) pig.markDead();
            look(p, 0, 60);
        });
        rest(15);
        mark("held");
        press(LEFT, 24);
        rest(5);
        mark("a miss and a press right after it");
        then(() -> look(p, 0, -90));
        rest(3);
        then(() -> mouse(LEFT, true));
        rest(1);
        then(() -> { // let go and pressed again within one tick: the game has not noticed that it was let go
            mouse(LEFT, false);
            mouse(LEFT, true);
        });
        then(() -> mouse(LEFT, false));
        rest(15);
        mark("stall");
        then(() -> {
            mouse(RIGHT, true);
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
        then(() -> mouse(RIGHT, false));
        rest(5);
        mark("wheel, view");
        then(() -> wheel(-120));
        tap(Keyboard.KEY_F5);
        tap(Keyboard.KEY_F5);
        rest(2);
        mark("inventory");
        tap(Keyboard.KEY_E);
        rest(8);
        tap(Keyboard.KEY_E);
        rest(8);
        mark("options");
        then(() -> key(mc.options.fogKey.code, true, (char) 0));
        then(() -> key(mc.options.fogKey.code, false, (char) 0));
        then(() -> escape = true);
        tap(Keyboard.KEY_ESCAPE);
        then(() -> escape = false);
        rest(3);
        push(0); // options
        rest(3);
        push(1); // sound: a slider
        rest(3);
        push(2); // invert the mouse
        rest(3);
        push(200); // done
        rest(3);
        tap(Keyboard.KEY_ESCAPE);
        rest(5);
        then(() -> mc.options.setKeybindKey(9, Keyboard.KEY_G));
        rest(3);
        mark("chat");
        tap(Keyboard.KEY_T);
        rest(3);
        type("control7 words");
        tap(Keyboard.KEY_RETURN);
        rest(5);
        tap(Keyboard.KEY_T);
        rest(3);
        type("/time set 6000");
        tap(Keyboard.KEY_RETURN);
        rest(5);
        mark("jump by code");
        then(() -> p.updateKey(mc.options.jumpKey.code, true));
        rest(2);
        then(() -> p.updateKey(mc.options.jumpKey.code, false));
        rest(20);
        then(() -> save("key"));
    }

    private static void mark(String what) {
        then(() -> say("step t=" + recorder("tick") + " " + what));
    }

    private static void secrets(Minecraft mc, String name) {
        ClientPlayerEntity p = mc.player;
        mark("control: a word typed in play is found");
        type("ujmhgbn");
        rest(5);
        mark("0 login command");
        chat("/login " + SECRETS[0]);
        mark("1 typed and thought better of it");
        tap(Keyboard.KEY_T);
        rest(2);
        type("/login " + SECRETS[1]);
        tap(Keyboard.KEY_ESCAPE);
        rest(3);
        mark("2 without the slash");
        chat("login " + SECRETS[2]);
        mark("3 a slip of the finger");
        chat("/lgoin " + SECRETS[3]);
        mark("4 pasted, and brought back from the history");
        clipboard = SECRETS[4];
        tap(Keyboard.KEY_T);
        rest(2);
        then(() -> {
            key(Keyboard.KEY_V, true, (char) 22);
            key(Keyboard.KEY_V, false, (char) 0);
        });
        tap(Keyboard.KEY_RETURN);
        rest(3);
        tap(Keyboard.KEY_T);
        rest(2);
        tap(Keyboard.KEY_UP);
        type(" x"); // and changed a little
        tap(Keyboard.KEY_RETURN);
        rest(3);
        mark("5 a screen of an unknown mod, a letter still held when it closes");
        then(() -> mc.setScreen(new LoginScreen()));
        rest(2);
        type(SECRETS[5].substring(0, SECRETS[5].length() - 1));
        char last = SECRETS[5].charAt(SECRETS[5].length() - 1);
        then(() -> key(code(last), true, last));
        push(7);
        rest(2);
        then(() -> say("entered " + LoginScreen.entered.length() + " letters, screen now " + mc.currentScreen));
        then(() -> key(code(last), false, (char) 0));
        mark("6 the connection screen of the pack");
        then(() -> {
            try {
                mc.setScreen((Screen) Class.forName("pl.telvarost.mojangfixstationapi.client.gui.multiplayer.DirectConnectScreen")
                        .getConstructors()[0].newInstance((Object) null));
            } catch (ReflectiveOperationException e) {
                say("FAILED connect screen: " + e);
            }
        });
        rest(2);
        type(SECRETS[6]);
        then(() -> save("connect"));
        rest(5);
        then(() -> mc.setScreen(null));
        rest(2);
        mark("control: ordinary words");
        chat("control7 words");
        mark("7 a moment is saved with half of the word in the chat, then the player is hurt while the answer is on the screen");
        tap(Keyboard.KEY_T);
        rest(2);
        type("/register " + SECRETS[7]);
        then(() -> save("chat"));
        rest(5);
        if (name.equals("secretkill")) {
            rest(40); // the writer gets everything there is
            then(() -> Runtime.getRuntime().halt(0));
        }
        if (name.equals("secretcrash")) then(() -> {
            throw new NumberFormatException("For input string: \"" + SECRETS[7] + "\"");
        });
        tap(Keyboard.KEY_RETURN);
        rest(3);
        then(() -> p.damage(null, 1));
        rest(5);
        then(() -> save("key"));
    }

    private static void chat(String line) {
        tap(Keyboard.KEY_T);
        rest(2);
        type(line);
        tap(Keyboard.KEY_RETURN);
        rest(3);
    }

    // ---- the real keyboard

    private static Robot robot;

    private static void hands(Minecraft mc, String name) {
        try {
            robot = Scenario.hands();
            for (int i = 0; i < 40 && !Display.isActive(); i++) Thread.sleep(100);
            if (name.equals("realkeys")) realKeys(mc);
            else if (!name.equals("window")) focus(mc, name.equals("leave"));
            else window(mc);
        } catch (Exception e) {
            say("FAILED hands: " + e);
        } finally {
            done = true;
        }
    }

    /** Never presses anything into somebody else's window. */
    private static boolean mine(String what) {
        boolean mine = Display.isActive();
        say((mine ? "real: " : "SKIPPED, no focus: ") + what);
        return mine;
    }

    private static void hit(int key, int millis) throws InterruptedException {
        if (!mine(KeyEvent.getKeyText(key))) return;
        robot.keyPress(key);
        Thread.sleep(millis);
        robot.keyRelease(key);
        Thread.sleep(400);
    }

    private static void realKeys(Minecraft mc) throws InterruptedException {
        if (mine("click into the window")) {
            robot.mouseMove(Display.getX() + Display.getWidth() / 2, Display.getY() + Display.getHeight() / 2);
            click(80);
        }
        hit(KeyEvent.VK_W, 500);
        hit(KeyEvent.VK_SPACE, 80);
        hit(KeyEvent.VK_E, 60);
        hit(KeyEvent.VK_ESCAPE, 60);
        if (mine("turn")) for (int i = 0; i < 10; i++) {
            java.awt.Point at = java.awt.MouseInfo.getPointerInfo().getLocation();
            robot.mouseMove(at.x + 15, at.y + 3);
            Thread.sleep(16);
        }
        if (mine("hold")) click(900);
        if (mine("five fast taps")) for (int i = 0; i < 5; i++) {
            robot.keyPress(KeyEvent.VK_D);
            Thread.sleep(20);
            robot.keyRelease(KeyEvent.VK_D);
            Thread.sleep(37);
        }
        Thread.sleep(300);
        save("key");
        Thread.sleep(1500);
    }

    private static void click(int millis) throws InterruptedException {
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(millis);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(300);
    }

    private static void altTab() throws InterruptedException {
        robot.keyPress(KeyEvent.VK_ALT);
        Thread.sleep(120);
        robot.keyPress(KeyEvent.VK_TAB);
        Thread.sleep(80);
        robot.keyRelease(KeyEvent.VK_TAB);
        Thread.sleep(120);
        robot.keyRelease(KeyEvent.VK_ALT);
    }

    private static void state(String when) {
        say("window " + when + ": active=" + Display.isActive() + " visible=" + Display.isVisible() + " fullscreen=" + Display.isFullscreen()
                + " " + Display.getWidth() + "x" + Display.getHeight());
    }

    /** Away and back in a window. leave: the game believes that it is in full screen, for a computer that has no mode for it. */
    private static void focus(Minecraft mc, boolean leave) throws InterruptedException {
        state("at first");
        escape = true; // here the pause after half a second without focus is wanted
        if (leave) ((testkit.mixin.MinecraftInvoker) mc).testkit$fullscreen(true);
        if (!mine("Alt+Tab away and back")) return;
        altTab();
        Thread.sleep(2000);
        state("after Alt+Tab");
        if (Display.isActive()) return; // there was no other window
        altTab();
        Thread.sleep(1500);
        state("after Alt+Tab back");
        hit(KeyEvent.VK_ESCAPE, 60); // out of the pause menu
        if (mine("click to catch the mouse")) click(80);
        save("key");
        Thread.sleep(1500);
    }

    private static void window(Minecraft mc) throws InterruptedException {
        state("at first");
        if (!mine("F11, then Alt+Tab away and back")) return;
        hit(KeyEvent.VK_F11, 60);
        Thread.sleep(1500);
        state("after F11");
        if (Display.isActive()) {
            altTab();
            Thread.sleep(2000);
            state("after Alt+Tab");
            altTab(); // only switches between windows, whatever has focus
            Thread.sleep(1500);
            state("after Alt+Tab back");
        }
        if (Display.isFullscreen()) hit(KeyEvent.VK_F11, 60);
        Thread.sleep(1000);
        state("at last");
        save("key");
        Thread.sleep(1500);
    }
}
