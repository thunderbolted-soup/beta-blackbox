package blackbox.mod;

import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.Option;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Settings of the game: what was changed, from what to what. The address of the last server is not among them. */
public final class Options {
    private static KeyBinding[] keys;
    private static int[] codes;

    // a slider that is being pulled: one event when it is let go
    private static Option pulled;
    private static Object from;
    private static long by;

    private Options() {
    }

    /** GameOptions.setFloat and setInt. */
    public static void set(GameOptions options, Option option, Runnable original) {
        Object[] before = {null};
        Blackbox.watch(() -> before[0] = value(options, option));
        original.run();
        if (before[0] == null) return;
        Blackbox.watch(() -> {
            if (pulled == option) return;
            if (option.isSlider() && Mouse.isButtonDown(0)) {
                tell(options);
                pulled = option;
                from = before[0];
                by = Causes.nowInMenus();
            } else tell(option, before[0], value(options, option), Causes.nowInMenus(), Link.Kind.CALL);
        });
    }

    private static Object value(GameOptions o, Option option) {
        if (option.isSlider()) return (double) Math.round(o.getFloat(option) * 1000) / 1000;
        if (option.isToggle()) return o.getBoolean(option);
        String s = o.getString(option); // "Render Distance: Far"
        return s.substring(s.indexOf(": ") + 1).trim();
    }

    private static void tell(Option option, Object before, Object after, long cause, Link.Kind kind) {
        if (before.equals(after)) return;
        Causes.write(new Event(Level.INFO, "ui", "option", "game").with("name", option.getKey().replace("options.", ""))
                .with("from", before).with("to", after).because(kind, cause));
    }

    private static void tell(GameOptions o) {
        if (pulled == null) return;
        Option was = pulled;
        pulled = null;
        tell(was, from, value(o, was), by, Link.Kind.LATER);
    }

    /** After every press and once a tick. */
    static void look() {
        GameOptions o = Blackbox.game().options;
        if (pulled != null && !Mouse.isButtonDown(0)) tell(o);
        if (keys != o.allKeys) {
            keys = o.allKeys;
            codes = new int[keys.length];
            for (int i = 0; i < keys.length; i++) codes[i] = keys[i].code;
            return;
        }
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].code == codes[i]) continue;
            Causes.record(new Event(Level.INFO, "ui", "option", "game").with("name", keys[i].translationKey)
                    .with("from", name(codes[i])).with("to", name(keys[i].code)));
            codes[i] = keys[i].code;
        }
    }

    private static String name(int key) {
        String name = key >= 0 && key < Keyboard.KEYBOARD_SIZE ? Keyboard.getKeyName(key) : null;
        return name == null ? "" + key : name;
    }
}
