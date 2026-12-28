package blackbox.mod.viewer;

import java.lang.reflect.Field;

/**
 * EntityCulling hides what the player cannot see, from a thread of its own, and knows only the eyes of the player: in
 * front of a free camera it would hide the wrong ones. While a recording is watched it rests.
 */
final class Culling {
    private static Field enabled;
    private static boolean looked, before;

    private Culling() {
    }

    private static Field find() {
        if (looked) return enabled;
        looked = true;
        try {
            enabled = Class.forName("dev.tr7zw.entityculling.EntityCullingMod").getField("enabled");
        } catch (ReflectiveOperationException | LinkageError e) {
            // it is not here, or is not what it was: nobody is hidden while the puppet never ages
        }
        return enabled;
    }

    static void rest() {
        try {
            if (find() == null) return;
            before = enabled.getBoolean(null);
            enabled.setBoolean(null, false);
        } catch (IllegalAccessException e) {
            enabled = null;
        }
    }

    static void goOn() {
        try {
            if (find() != null) enabled.setBoolean(null, before);
        } catch (IllegalAccessException e) {
            enabled = null;
        }
    }
}
