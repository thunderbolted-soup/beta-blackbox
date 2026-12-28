package testkit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import testkit.mixin.ScreenAccess;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Deque;

import static testkit.Scenario.say;

/**
 * Presses without a keyboard: puts events into the queues of LWJGL, where the ones from Windows land too. The game and
 * its mods cannot tell. Needs no focus. One step a tick.
 */
final class Feed {
    static final int LEFT = 0, RIGHT = 1;
    private static final Deque<Runnable> STEPS = new ArrayDeque<>();
    private static final boolean[] KEYS = new boolean[256], BUTTONS = new boolean[8];

    private Feed() {
    }

    // ---- the script

    static void then(Runnable step) {
        STEPS.add(step);
    }

    static void rest(int ticks) {
        for (int i = 0; i < ticks; i++) then(() -> { });
    }

    /** Down in one tick, up in the next. */
    static void tap(int key) {
        then(() -> key(key, true, (char) 0));
        then(() -> key(key, false, (char) 0));
    }

    static void type(String text) {
        for (char c : text.toCharArray()) {
            then(() -> {
                int key = code(c);
                key(key, true, c);
                key(key, false, (char) 0);
            });
        }
    }

    static void press(int button, int ticks) {
        then(() -> mouse(button, true));
        rest(ticks - 1);
        then(() -> mouse(button, false));
    }

    /** Clicks a button of the open screen by its number. */
    static void push(int id) {
        then(() -> at(id, true));
        then(() -> at(id, false));
    }

    /** False when nothing is left. */
    static boolean step() {
        Runnable next = STEPS.poll();
        if (next != null) next.run();
        hold();
        return next != null;
    }

    /** What is held down. LWJGL asks Windows for it again in every frame, so whoever looks in a frame needs it again there. */
    static void hold() {
        fill(Keyboard.class, "keyDownBuffer", KEYS);
        fill(Mouse.class, "buttons", BUTTONS);
    }

    /** The mouse has gone so far in this frame. */
    static void moved(int dx, int dy) {
        try {
            field(Mouse.class, "dx").setInt(null, dx);
            field(Mouse.class, "dy").setInt(null, dy);
        } catch (ReflectiveOperationException e) {
            say("FAILED feed: " + e);
        }
    }

    /** The mouse stands there, from the lower left corner. */
    static void stands(int x, int y) {
        try {
            field(Mouse.class, "x").setInt(null, x);
            field(Mouse.class, "y").setInt(null, y);
        } catch (ReflectiveOperationException e) {
            say("FAILED feed: " + e);
        }
    }

    // ---- the events

    static int code(char c) {
        return switch (c) {
            case '/' -> Keyboard.KEY_SLASH;
            case ' ' -> Keyboard.KEY_SPACE;
            case '.' -> Keyboard.KEY_PERIOD;
            default -> Keyboard.getKeyIndex(String.valueOf(Character.toUpperCase(c)));
        };
    }

    static void key(int key, boolean down, char c) {
        KEYS[key] = down;
        put(Keyboard.class, 18, b -> b.putInt(key).put((byte) (down ? 1 : 0)).putInt(c).putLong(System.nanoTime()).put((byte) 0));
    }

    static void mouse(int button, boolean down) {
        mouse(button, down, Display.getWidth() / 2, Display.getHeight() / 2, 0);
    }

    static void wheel(int amount) {
        mouse(-1, false, 0, 0, amount);
    }

    static void mouse(int button, boolean down, int x, int y, int wheel) {
        if (button >= 0) BUTTONS[button] = down;
        put(Mouse.class, 22, b -> b.put((byte) button).put((byte) (down ? 1 : 0)).putInt(x).putInt(y).putInt(wheel).putLong(System.nanoTime()));
    }

    static void at(int id, boolean down) {
        Minecraft mc = (Minecraft) net.fabricmc.loader.api.FabricLoader.getInstance().getGameInstance();
        Screen s = mc.currentScreen;
        if (s != null) for (Object o : ((ScreenAccess) s).testkit$buttons()) {
            ButtonWidget b = (ButtonWidget) o;
            if (b.id != id) continue;
            mouse(LEFT, down, (b.x + 10) * mc.displayWidth / s.width + 1, (s.height - b.y - 6) * mc.displayHeight / s.height, 0);
            return;
        }
        if (down) say("FAILED no button " + id + " on " + s);
        else mouse(LEFT, false);
    }

    private static void put(Class<?> device, int size, java.util.function.Consumer<ByteBuffer> event) {
        try {
            ByteBuffer queue = (ByteBuffer) field(device, "readBuffer").get(null);
            queue.compact();
            if (queue.remaining() < size) say("FAILED the queue is full");
            else event.accept(queue);
            queue.flip();
        } catch (ReflectiveOperationException e) {
            say("FAILED feed: " + e);
        }
    }

    private static void fill(Class<?> device, String name, boolean[] down) {
        try {
            ByteBuffer state = (ByteBuffer) field(device, name).get(null);
            for (int i = 0; i < Math.min(down.length, state.capacity()); i++) state.put(i, (byte) (down[i] ? 1 : 0));
        } catch (ReflectiveOperationException e) {
            say("FAILED feed: " + e);
        }
    }

    private static Field field(Class<?> device, String name) throws ReflectiveOperationException {
        Field f = device.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
}
