package blackbox.agent;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;

/** Presses without a keyboard, put where those from Windows would land; {@link Pace} keeps the real ones out. */
final class Feed {
    private static Class<?> keyboard, mouse;

    private Feed() {
    }

    private static void find() throws ClassNotFoundException {
        if (keyboard != null) return;
        keyboard = Class.forName("org.lwjgl.input.Keyboard", true, Drive.names.loader);
        mouse = Class.forName("org.lwjgl.input.Mouse", true, Drive.names.loader);
    }

    /** The keys of the game as it is delivered, or a name of LWJGL such as F5. */
    static int code(String name) throws Exception {
        find();
        String key = name;
        switch (name) {
            case "forward": key = "W"; break;
            case "back": key = "S"; break;
            case "left": key = "A"; break;
            case "right": key = "D"; break;
            case "jump": key = "SPACE"; break;
            case "sneak": key = "LSHIFT"; break;
            default:
        }
        int code = (Integer) keyboard.getMethod("getKeyIndex", String.class).invoke(null, key);
        if (code == 0) throw new IllegalArgumentException("no key " + name);
        return code;
    }

    static void key(int key, boolean down) throws Exception {
        find();
        ((ByteBuffer) get(keyboard, "keyDownBuffer")).put(key, (byte) (down ? 1 : 0));
        ByteBuffer queue = queue(keyboard, 18);
        queue.putInt(key).put((byte) (down ? 1 : 0)).putInt(0).putLong(0).put((byte) 0);
        queue.flip();
    }

    static void mouse(int button, boolean down) throws Exception {
        find();
        ((ByteBuffer) get(mouse, "buttons")).put(button, (byte) (down ? 1 : 0));
        ByteBuffer queue = queue(mouse, 22);
        queue.put((byte) button).put((byte) (down ? 1 : 0)).putInt(0).putInt(0).putInt(0).putLong(0);
        queue.flip();
    }

    private static ByteBuffer queue(Class<?> device, int size) throws Exception {
        ByteBuffer queue = (ByteBuffer) get(device, "readBuffer");
        queue.compact();
        if (queue.remaining() < size) throw new IllegalStateException("the queue of " + device.getSimpleName() + " is full");
        return queue;
    }

    private static Object get(Class<?> device, String name) throws Exception {
        Field f = device.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }
}
