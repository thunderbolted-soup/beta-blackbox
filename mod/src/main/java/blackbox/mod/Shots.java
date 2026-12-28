package blackbox.mod;

import blackbox.core.Event;
import blackbox.core.Level;
import net.minecraft.client.Minecraft;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.opengl.GLSync;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Pictures for the moment that is being collected: one for every reason, and again when the same reason comes back.
 * Reading the screen at once makes the game wait for the graphics card, so the card copies it aside and the copy is
 * picked up some frames later, a piece in each.
 */
final class Shots {
    private static final int AGAIN = 40, MOST = 12, PATIENCE = 60, PIECE = 2 << 20;
    /** -Dblackbox.shots=wait reads at once, as on a card without buffers. */
    private static final boolean WAIT = "wait".equals(System.getProperty("blackbox.shots"));

    private static final Map<String, Long> LAST = new HashMap<>();
    private static int taken;
    private static String wanted;
    private static long wantedAt;

    // the one on its way
    private static String reason;
    private static long tick;
    private static int buffer, width, height, frames;
    private static GLSync ready;
    private static ByteBuffer mapped;
    private static byte[] copy;

    private static int count;
    private static long worst;

    private Shots() {
    }

    /** @param first a new moment begins with this reason */
    static void want(String why, boolean first, long now) {
        if (first) {
            LAST.clear();
            taken = 0;
        }
        Long before = LAST.get(why);
        if (before != null && (now - before < AGAIN || taken >= MOST)) return;
        LAST.put(why, now);
        taken++;
        wanted = wanted == null || wantedAt != now ? why : wanted + "+" + why; // several in one tick look the same
        wantedAt = now;
    }

    /** The next frame will be photographed: nothing of ours may be on it. */
    static boolean clean() {
        return wanted != null;
    }

    static boolean waiting() {
        return wanted != null || reason != null;
    }

    /** There is something on the screen that must not be written: this moment gets no picture. */
    static void refuse() {
        if (wanted == null) return;
        Blackbox.recorder().event(new Event(Level.INFO, "system", "no_picture", "recorder").with("reason", wanted).with("why", "hidden_on_screen"));
        wanted = null;
    }

    /** End of a frame: the finished picture is still in the back buffer. */
    static void afterFrame(Minecraft mc) {
        if (!waiting()) return;
        long start = System.nanoTime();
        try {
            if (reason != null) collect();
            else begin(mc);
        } catch (Throwable t) {
            LoggerFactory.getLogger("Blackbox").warn("No screenshot for this moment", t);
            wanted = reason = null;
            ready = null;
            mapped = null;
        }
        worst = Math.max(worst, System.nanoTime() - start);
    }

    private static void begin(Minecraft mc) {
        reason = wanted;
        tick = wantedAt;
        wanted = null;
        width = mc.displayWidth;
        height = mc.displayHeight;
        frames = 0;
        count++;
        int size = width * height * 4;
        if (WAIT || !GLContext.getCapabilities().OpenGL32) {
            ByteBuffer pixels = BufferUtils.createByteBuffer(size);
            GL11.glReadPixels(0, 0, width, height, GL12.GL_BGRA, GL11.GL_UNSIGNED_BYTE, pixels);
            copy = new byte[size];
            pixels.get(copy);
            hand();
            return;
        }
        buffer = GL15.glGenBuffers();
        bound(() -> {
            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, size, GL15.GL_STREAM_READ);
            GL11.glReadPixels(0, 0, width, height, GL12.GL_BGRA, GL11.GL_UNSIGNED_BYTE, 0L);
        });
        ready = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
    }

    /** The card has done it: the first frame after that maps the copy, the next ones carry it over. */
    private static void collect() {
        if (ready != null) {
            if (++frames < PATIENCE && GL32.glClientWaitSync(ready, 0, 0) == GL32.GL_TIMEOUT_EXPIRED) return;
            GL32.glDeleteSync(ready);
            ready = null;
            copy = new byte[width * height * 4];
            bound(() -> mapped = GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER, GL15.GL_READ_ONLY, copy.length, null));
            return;
        }
        mapped.get(copy, mapped.position(), Math.min(PIECE, mapped.remaining()));
        if (mapped.hasRemaining()) return;
        mapped = null;
        bound(() -> GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER));
        GL15.glDeleteBuffers(buffer);
        hand();
    }

    private static void bound(Runnable work) {
        int before = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
        try {
            work.run();
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, before);
        }
    }

    private static void hand() {
        Blackbox.recorder().screenshot(copy, width, height, tick, reason);
        copy = null;
        reason = null;
    }

    static String price() {
        return String.format(Locale.ROOT, "%d screenshots, at worst %.2f ms of the game thread in one frame", count, worst / 1e6);
    }
}
