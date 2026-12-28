package blackbox.mod;

import blackbox.core.Levels;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.opengl.GLSync;

import java.nio.ByteBuffer;
import java.util.Locale;

/**
 * In the detailed mode, small pictures of the last minute: four in a second go into the moment, so what looked wrong for
 * a blink can be found. The card makes the picture small and copies it aside, and a later frame picks it up.
 */
final class Smalls {
    private static final int EVERY = 5, HIGH = 180, WIDEST = 480, PATIENCE = 60;

    private static int target, colour, buffer, width, height;
    private static GLSync ready;
    private static long tick, last = -EVERY;
    private static int frames, count;
    private static long nanos, worst;
    private static boolean broken;

    private Smalls() {
    }

    static boolean wanted() {
        return !broken && Blackbox.live() && Blackbox.recorder().settings().screenshots && Blackbox.recorder().settings().levels.mode == Levels.Mode.DETAILED;
    }

    /** The finished picture is still in the back buffer. @param secret something on it must not be written */
    static void afterFrame(Minecraft mc, boolean secret) {
        if (ready == null && (Blackbox.recorder().tick() - last < EVERY || secret)) return;
        long start = System.nanoTime();
        try {
            if (ready != null) collect();
            else begin(mc);
        } catch (Throwable t) {
            broken = true;
            Blackbox.missing("small pictures", t);
        }
        long took = System.nanoTime() - start;
        nanos += took;
        worst = Math.max(worst, took);
    }

    private static void begin(Minecraft mc) {
        if (!GLContext.getCapabilities().OpenGL32) throw new UnsupportedOperationException("OpenGL is older than 3.2");
        last = tick = Blackbox.recorder().tick();
        int high = Math.min(HIGH, mc.displayHeight), wide = Math.max(1, Math.min(WIDEST, mc.displayWidth * high / Math.max(1, mc.displayHeight)));
        int drawing = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), reading = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int packing = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING), rendering = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST); // it cuts the copy too
        if (scissor) GL11.glDisable(GL11.GL_SCISSOR_TEST);
        try {
            if (target == 0) {
                target = GL30.glGenFramebuffers();
                colour = GL30.glGenRenderbuffers();
                buffer = GL15.glGenBuffers();
            }
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, target);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
            if (wide != width || high != height) {
                GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, colour);
                GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL11.GL_RGBA8, wide, high);
                GL30.glFramebufferRenderbuffer(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_RENDERBUFFER, colour);
                GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, wide * high * 4L, GL15.GL_STREAM_READ);
                width = wide;
                height = high;
            }
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, drawing);
            GL30.glBlitFramebuffer(0, 0, mc.displayWidth, mc.displayHeight, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target);
            GL11.glReadPixels(0, 0, width, height, GL12.GL_BGRA, GL11.GL_UNSIGNED_BYTE, 0L);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawing);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, reading);
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, rendering);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, packing);
            if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
        }
        ready = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        frames = 0;
    }

    private static void collect() {
        if (++frames < PATIENCE && GL32.glClientWaitSync(ready, 0, 0) == GL32.GL_TIMEOUT_EXPIRED) return;
        GL32.glDeleteSync(ready);
        ready = null;
        byte[] copy = new byte[width * height * 4];
        int before = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
        try {
            ByteBuffer mapped = GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER, GL15.GL_READ_ONLY, copy.length, null);
            mapped.get(copy, 0, copy.length);
            GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, before);
        }
        count++;
        Blackbox.recorder().smallPicture(copy, width, height, tick);
    }

    static String price() {
        return String.format(Locale.ROOT, "%d small pictures, %.0f us of the game thread each, at worst %.2f ms in one frame", count, nanos / 1e3 / Math.max(1, count), worst / 1e6);
    }
}
