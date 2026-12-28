package blackbox.mod;

import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import net.minecraft.client.Minecraft;
import net.minecraft.client.option.GameOptions;
import org.lwjgl.opengl.Display;

/** The window: size, full screen, focus. And what the player has chosen to see in it. */
public final class Window {
    private static int width, height, gameWidth, gameHeight;
    private static boolean known, active, visible, fullscreen;
    private static boolean hud, debug, third, smooth;
    private static long focus;

    private Window() {
    }

    private static final long EVERY = 5_000_000;
    private static long looked;

    /** Hundreds of frames a second need not ask Windows every time: ten times a tick is enough. */
    static void frame() {
        long now = System.nanoTime();
        if (now - looked < EVERY) return;
        looked = now;
        Blackbox.watch(Window::look);
    }

    /** As it was a few milliseconds ago. */
    static boolean active() {
        return known && active;
    }

    static void look() {
        Minecraft mc = Blackbox.game();
        if (!Display.isCreated()) return; // the switch to full screen failed and took the window with it: the game is about to crash
        boolean a = Display.isActive(), v = Display.isVisible(), f = Display.isFullscreen();
        int w = Display.getWidth(), h = Display.getHeight();
        if (known && (a != active || v != visible)) {
            Event e = new Event(Level.INFO, "render", "focus", "window").with("active", a).with("visible", v).with("fullscreen", f);
            int held = Inputs.heldWithWindow();
            if (!a && held >= 0) {
                e.with("held", org.lwjgl.input.Keyboard.getKeyName(held)).because(Link.Kind.INPUT, Inputs.pressed(held));
            }
            focus = Causes.record(e);
        }
        if (w != width || h != height || f != fullscreen || mc.displayWidth != gameWidth || mc.displayHeight != gameHeight) {
            // the game keeps its own size; while the two differ the picture is wrong
            Event e = new Event(Level.INFO, "render", "window", "window").with("width", w).with("height", h).with("fullscreen", f)
                    .with("gameWidth", mc.displayWidth).with("gameHeight", mc.displayHeight).with("active", a);
            if (known) e.with("was", width + "x" + height + (fullscreen ? " fullscreen" : ""));
            Causes.record(e);
        }
        GameOptions o = mc.options;
        if (known) {
            view("hud", !hud, !o.hideHud);
            view("debug", debug, o.debugHud);
            view("third_person", third, o.thirdPerson);
            view("smooth_camera", smooth, o.cinematicMode);
        }
        active = a;
        visible = v;
        fullscreen = f;
        width = w;
        height = h;
        gameWidth = mc.displayWidth;
        gameHeight = mc.displayHeight;
        hud = o.hideHud;
        debug = o.debugHud;
        third = o.thirdPerson;
        smooth = o.cinematicMode;
        known = true;
    }

    private static void view(String what, boolean before, boolean now) {
        if (before != now) Causes.record(new Event(Level.INFO, "render", "view", "game").with("what", what).with("on", now));
    }

    /** Full screen on or off. itself: the game does it because the window has no focus, nobody pressed anything. */
    public static void toggle(boolean itself, Runnable original) {
        Causes.Open[] open = {null};
        Blackbox.watch(() -> {
            look();
            Event e = new Event(Level.INFO, "render", "fullscreen", "game").with("from", Display.isFullscreen()).with("by", itself ? "lost_focus" : "key");
            if (itself) e.because(Link.Kind.LATER, focus);
            open[0] = Causes.open(e);
        });
        long start = System.nanoTime();
        boolean before = Display.isFullscreen();
        try {
            original.run();
        } finally {
            if (open[0] != null) Blackbox.watch(() -> {
                Event e = open[0].event.with("to", Display.isFullscreen()).with("tookMs", (System.nanoTime() - start) / 1_000_000);
                if (!Display.isCreated()) e.with("lost", "window"); // LWJGL closes it when Windows refuses the mode, and the game goes on without one
                if (!Display.isCreated() || Display.isFullscreen() == before) e.level = Level.WARN;
                look();
                Causes.close(open[0]);
            });
        }
    }

    /** The game stops by itself after half a second without focus. */
    public static void pause(Runnable original) {
        int[] mark = {-1};
        if (Blackbox.game().currentScreen == null) Blackbox.watch(() -> {
            look();
            mark[0] = Causes.later(focus);
        });
        try {
            original.run();
        } finally {
            Causes.leave(mark[0]);
        }
    }
}
