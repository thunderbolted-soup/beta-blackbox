package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import blackbox.mod.mixin.EntityAccess;
import blackbox.mod.mixin.MinecraftAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.hit.HitResultType;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * What the player pressed and what the game made of it. A press is met where the game takes it out of the queue, and
 * everything until the next one happens inside it.
 *
 * <p>Privacy: while {@link Screens#hides} says so, neither the key nor its code leaves this class or stays in it. The
 * character is never asked for at all.
 */
public final class Inputs {
    private static final int BUTTONS = 16;
    private static final int[] HELD_WITH = {Keyboard.KEY_LMENU, Keyboard.KEY_RMENU, Keyboard.KEY_LMETA, Keyboard.KEY_RMETA};
    /** Keys that the game itself listens to besides the ones in its settings. */
    private static final java.util.Set<Integer> FIXED = java.util.Set.of(Keyboard.KEY_ESCAPE, Keyboard.KEY_F1, Keyboard.KEY_F2, Keyboard.KEY_F3,
            Keyboard.KEY_F5, Keyboard.KEY_F7, Keyboard.KEY_F8, Keyboard.KEY_F11, Keyboard.KEY_1, Keyboard.KEY_2, Keyboard.KEY_3, Keyboard.KEY_4,
            Keyboard.KEY_5, Keyboard.KEY_6, Keyboard.KEY_7, Keyboard.KEY_8, Keyboard.KEY_9, Keyboard.KEY_LSHIFT, Keyboard.KEY_RSHIFT,
            Keyboard.KEY_LCONTROL, Keyboard.KEY_RCONTROL, Keyboard.KEY_LMENU, Keyboard.KEY_RMENU, Keyboard.KEY_LMETA, Keyboard.KEY_RMETA, Keyboard.KEY_TAB);

    /** The event of the last press, and of the last press or release. Never of a hidden one: a link to it would name the key. */
    private static final long[] PRESSED = new long[Keyboard.KEYBOARD_SIZE], CHANGED = new long[Keyboard.KEYBOARD_SIZE];
    private static final boolean[] DOWN = new boolean[Keyboard.KEYBOARD_SIZE];
    /** The press of a mouse button that is still held, or 0. */
    private static final long[] BUTTON = new long[BUTTONS];

    /** The press that is being worked on. */
    private static int scope = -1, inner = -1;
    private static boolean inside, inPlay, reached;
    private static int mouseButton = -1;
    private static boolean mouseDown;
    private static long millis;

    private static long steps, walkedAt, releasedBy;
    private static final long[] STEP = new long[Keyboard.KEYBOARD_SIZE];
    private static float forward, sideways;
    private static boolean sneak;
    /** Set by {@link Movement}: the jump key has done its work. */
    static boolean jumped;

    private static double clock = Double.MAX_VALUE, clockAt;

    private Inputs() {
    }

    // ---- taking presses out of the queue

    /** The game asked for the next key; more: it got one. */
    public static boolean key(boolean more) {
        settle();
        if (more) Blackbox.watch(Inputs::takeKey);
        return more;
    }

    /** play: the loop that drops everything when the last tick was too long ago. */
    public static boolean mouse(boolean more, boolean play) {
        settle();
        if (more) Blackbox.watch(() -> takeMouse(play));
        return more;
    }

    /** The game did not drop this event of the mouse. */
    public static int reached(int wheel) {
        reached = true;
        return wheel;
    }

    static void beginTick() {
        inside = false;
        scope = inner = -1;
        Blackbox.watch(() -> {
            Screens.look();
            Options.look();
        });
    }

    /** The press before is over. */
    private static void settle() {
        if (!inside) return;
        Blackbox.watch(() -> {
            if (inPlay && !reached) dropped("stalled", e -> e.with("afterMs", System.currentTimeMillis() - ((MinecraftAccess) Blackbox.game()).blackbox$lastTickTime()));
            Options.look();
            Window.look();
        });
        Causes.leave(scope);
        Screens.settled();
        inside = inPlay = false;
        scope = inner = -1;
        mouseButton = -1;
    }

    private static void enter(long id) {
        scope = Causes.event(id);
        inside = true;
    }

    /** Something that a press did and that causes the rest of what it does. */
    static void within(long id) {
        if (!inside) return;
        if (inner >= 0) Causes.leave(inner);
        inner = Causes.event(id);
    }

    private static Event event(String name, long nanos) {
        ClientPlayerEntity me = Blackbox.game().player;
        Event e = new Event(Level.INFO, "input", name, me == null ? "player" : Who.entity(me));
        // Windows stamps the press with its own clock. The two run alike, only from different beginnings
        double now = System.nanoTime() / 1e6, then = nanos / 1e6;
        clock = clock == Double.MAX_VALUE ? now - then : Math.min(now - then, clock + (now - clockAt) * 1e-4);
        clockAt = now;
        millis = Math.round(then + clock);
        return e.with("ms", millis).with("wait", Math.round(now - then - clock));
    }

    private static void takeKey() {
        int key = Keyboard.getEventKey();
        boolean down = Keyboard.getEventKeyState(), repeat = down && Keyboard.isRepeatEvent();
        String hidden = Screens.hides();
        if (!down) hidden = DOWN[key] ? null : hidden != null ? hidden : "pressed_hidden"; // the release says as much as the press
        if (down && "chat".equals(hidden) && (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN)) Screens.recalled();
        Event e = event("key", Keyboard.getEventNanoseconds());
        if (hidden != null) e.with("hidden", hidden);
        else e.with("key", name(key)).with("code", key);
        e.with("down", down);
        if (repeat) e.with("repeat", true);
        long before = PRESSED[key], id = Causes.record(e);
        if (repeat && hidden == null) {
            enter(id);
            return;
        }
        DOWN[key] = down && hidden == null;
        CHANGED[key] = hidden == null ? id : 0;
        if (down) PRESSED[key] = hidden == null ? id : 0;
        enter(id);
        if (hidden != null || Blackbox.game().currentScreen != null || Blackbox.game().player == null) return;
        GameOptions o = Blackbox.game().options;
        if (down) {
            STEP[key] = steps;
            if (key == o.jumpKey.code) jumped = false;
            if (!bound(o, key)) dropped("not_bound", null);
        } else if (walks(o, key) || key == o.jumpKey.code) {
            if (before != 0 && STEP[key] == steps) dropped("released_before_tick", d -> d.because(Link.Kind.INPUT, before));
            else if (before != 0 && key == o.jumpKey.code && !jumped && !swims(Blackbox.game().player)) {
                dropped("not_on_ground", d -> d.because(Link.Kind.INPUT, before));
            }
        }
    }

    /** There the jump key pulls up without a jump. */
    private static boolean swims(ClientPlayerEntity me) {
        return ((EntityAccess) me).blackbox$inWater() || me.isTouchingLava();
    }

    private static String name(int key) {
        String name = Keyboard.getKeyName(key);
        return name == null ? "unnamed" : name;
    }

    private static boolean walks(GameOptions o, int key) {
        return key == o.forwardKey.code || key == o.backKey.code || key == o.leftKey.code || key == o.rightKey.code || key == o.sneakKey.code;
    }

    private static boolean bound(GameOptions o, int key) {
        if (FIXED.contains(key)) return true;
        for (KeyBinding b : o.allKeys) if (b.code == key) return true;
        return false;
    }

    private static void takeMouse(boolean play) {
        int button = Mouse.getEventButton(), wheel = Mouse.getEventDWheel();
        if (button < 0 && wheel == 0) return; // only moved: see turned
        Event e = event(button < 0 ? "wheel" : "mouse", Mouse.getEventNanoseconds());
        String hidden = Screens.hides();
        if (hidden != null) e.with("hidden", hidden);
        if (button < 0) e.with("amount", wheel);
        else e.with("button", button).with("down", Mouse.getEventButtonState());
        if (hidden == null && Blackbox.game().currentScreen != null) e.with("x", Mouse.getEventX()).with("y", Mouse.getEventY());
        long id = Causes.record(e);
        mouseButton = button;
        mouseDown = button >= 0 && Mouse.getEventButtonState();
        if (button >= 0 && button < BUTTONS) BUTTON[button] = mouseDown ? id : 0;
        enter(id);
        inPlay = play;
        reached = false;
        if (play && mouseDown && button > 2 && Blackbox.game().currentScreen == null) {
            reached = true;
            dropped("not_bound", null);
        }
    }

    /** Inside a press of this mouse button, not of its release. */
    static boolean pressing(int button) {
        return inside && mouseDown && mouseButton == button;
    }

    static void dropped(String why, java.util.function.Consumer<Event> more) {
        if (!Blackbox.wants(Category.INPUT, Level.DEBUG)) return;
        Event e = new Event(Level.DEBUG, "input", "dropped", Who.entity(Blackbox.game().player)).with("why", why);
        if (more != null) more.accept(e);
        Causes.record(e);
    }

    // ---- what came of them

    /** ClientPlayerEntity.updateKey. A key from the queue is already written; here come those pressed by code. */
    public static void updated(int key, boolean down) {
        if (!inside) Blackbox.observe(() -> {
            if (Blackbox.game().currentScreen != null || key < 0 || key >= PRESSED.length) return;
            long id = Causes.record(new Event(Level.INFO, "input", "key", Who.entity(Blackbox.game().player))
                    .with("key", name(key)).with("code", key).with("down", down).with("how", "code"));
            CHANGED[key] = id;
            if (down) PRESSED[key] = id;
        });
    }

    /** The last press of a key, or 0. */
    static long pressed(int key) {
        return key < 0 || key >= PRESSED.length ? 0 : PRESSED[key];
    }

    /** The press of a mouse button that is held now, or 0: for what goes on while it is, such as digging. */
    static long holding(int button) {
        return BUTTON[button];
    }

    /** Alt or the Windows key, for a window that lost focus. */
    static int heldWithWindow() {
        for (int key : HELD_WITH) if (DOWN[key]) return key;
        return -1;
    }

    /** All keys are let go at once: a screen opened or the window went away. */
    public static void released() {
        Blackbox.watch(() -> releasedBy = Causes.nowInMenus());
    }

    /** The game has read the keys for this tick. */
    public static void walked(ClientPlayerEntity me) {
        steps++;
        if (me.input == null) return;
        float f = Math.signum(me.input.movementForward), s = Math.signum(me.input.movementSideways);
        boolean sneaks = me.input.sneaking;
        if (f == forward && s == sideways && sneaks == sneak) return;
        Blackbox.observe(() -> {
            GameOptions o = Blackbox.game().options;
            Event e = new Event(Level.INFO, "input", "walk", Who.entity(me)).with("forward", f).with("sideways", s).with("sneak", sneaks);
            for (int key : new int[]{o.forwardKey.code, o.backKey.code, o.leftKey.code, o.rightKey.code, o.sneakKey.code}) {
                if (key >= 0 && key < CHANGED.length && CHANGED[key] > walkedAt) e.because(Link.Kind.INPUT, CHANGED[key]);
            }
            if (releasedBy > walkedAt) e.because(Link.Kind.LATER, releasedBy);
            walkedAt = Causes.record(e);
        });
        forward = f;
        sideways = s;
        sneak = sneaks;
    }

    /** Once a frame while the mouse is caught. */
    public static void turned(ClientPlayerEntity me, float dx, float dy, Runnable turn) {
        if (dx == 0 && dy == 0 || !Blackbox.wants(Category.INPUT, Level.DEBUG)) {
            turn.run();
            return;
        }
        float yaw = me.yaw, pitch = me.pitch;
        turn.run();
        Blackbox.observe(() -> Causes.record(new Event(Level.DEBUG, "input", "turn", Who.entity(me))
                .with("dx", Blackbox.game().mouse.deltaX).with("dy", Blackbox.game().mouse.deltaY)
                .with("yaw", me.yaw - yaw).with("pitch", me.pitch - pitch)));
    }

    /** The mouse was caught by the game or let go. */
    public static void grab(Runnable change) {
        Minecraft mc = Blackbox.game();
        boolean before = mc.focused;
        change.run();
        if (mc.focused != before) Blackbox.watch(() -> Causes.record(new Event(Level.INFO, "input", "grab", "game").with("on", mc.focused)));
    }

    /** Returns a mark for {@link Causes#leave}. */
    public static int click(int button) {
        int[] mark = {-1};
        Blackbox.observe(() -> {
            Minecraft mc = Blackbox.game();
            String how = pressing(button) ? "press" : button < BUTTONS && BUTTON[button] != 0 ? "held" : "code";
            int pause = ((MinecraftAccess) mc).blackbox$attackCooldown();
            if (button == 0 && pause > 0) { // the game will do nothing at all
                if (!how.equals("held")) dropped(pause > 10 ? "after_screen" : "after_miss", e -> e.with("ticksLeft", pause));
                return;
            }
            HitResult hit = mc.crosshairTarget;
            String target = hit == null ? "none" : hit.type == HitResultType.ENTITY ? Who.entity(hit.entity)
                    : Who.block(mc.world, hit.blockX, hit.blockY, hit.blockZ);
            Event e = new Event(Level.INFO, "input", "click", Who.entity(mc.player)).with("button", button).with("how", how)
                    .with("target", target).with("hand", Who.item(mc.player.inventory.getSelectedItem()));
            if (how.equals("held")) e.because(Link.Kind.INPUT, BUTTON[button]);
            mark[0] = Causes.event(Causes.record(e));
        });
        return mark[0];
    }
}
