package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/**
 * What OpenGL has been told to do: a mod that leaves something switched on spoils what is drawn after it. Every question can
 * make the driver wait, so it is asked at the end of one frame in a second, and when there is an error.
 */
final class GlState {
    private static final int EVERY = 20;
    private static final String[] SWITCH = {"blend", "depth_test", "cull", "alpha_test", "texture", "fog", "lighting", "color_material", "scissor", "stencil", "polygon_offset", "rescale_normal"};
    private static final int[] SWITCHES = {GL11.GL_BLEND, GL11.GL_DEPTH_TEST, GL11.GL_CULL_FACE, GL11.GL_ALPHA_TEST, GL11.GL_TEXTURE_2D, GL11.GL_FOG, GL11.GL_LIGHTING, GL11.GL_COLOR_MATERIAL,
            GL11.GL_SCISSOR_TEST, GL11.GL_STENCIL_TEST, GL11.GL_POLYGON_OFFSET_FILL, org.lwjgl.opengl.GL12.GL_RESCALE_NORMAL};
    /** Numbers, some of them names of OpenGL: those are written as OpenGL writes them, in hex. */
    private static final String[] NUMBER = {"blend_from", "blend_to", "depth_func", "alpha_func", "cull_face", "shade", "matrix", "world_stack", "eye_stack", "active_texture", "array_buffer", "program", "framebuffer", "depth_mask", "color_mask", "viewport"};
    private static final int[] NUMBERS = {GL11.GL_BLEND_SRC, GL11.GL_BLEND_DST, GL11.GL_DEPTH_FUNC, GL11.GL_ALPHA_TEST_FUNC, GL11.GL_CULL_FACE_MODE, GL11.GL_SHADE_MODEL, GL11.GL_MATRIX_MODE,
            GL11.GL_MODELVIEW_STACK_DEPTH, GL11.GL_PROJECTION_STACK_DEPTH, GL13.GL_ACTIVE_TEXTURE, GL15.GL_ARRAY_BUFFER_BINDING, GL20.GL_CURRENT_PROGRAM, GL30.GL_FRAMEBUFFER_BINDING};
    /** From this one on they need a newer OpenGL than the game does. */
    private static final int NEWER = 9;

    private static final IntBuffer FOUR = BufferUtils.createIntBuffer(16);
    private static final ByteBuffer MASK = BufferUtils.createByteBuffer(16);
    private static String[] last;
    private static long asked = -EVERY;

    private GlState() {
    }

    private static String[] look() {
        String[] now = new String[SWITCH.length + NUMBER.length];
        int at = 0;
        for (int s : SWITCHES) now[at++] = GL11.glIsEnabled(s) ? "on" : "off";
        boolean newer = GLContext.getCapabilities().OpenGL30;
        for (int i = 0; i < NUMBERS.length; i++) now[at++] = i >= NEWER && !newer ? "?" : number(i, GL11.glGetInteger(NUMBERS[i]));
        now[at++] = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK) ? "on" : "off";
        MASK.clear();
        GL11.glGetBoolean(GL11.GL_COLOR_WRITEMASK, MASK);
        StringBuilder rgba = new StringBuilder();
        for (int i = 0; i < 4; i++) if (MASK.get(i) != 0) rgba.append("rgba".charAt(i));
        now[at++] = rgba.length() == 0 ? "none" : rgba.toString();
        FOUR.clear();
        GL11.glGetInteger(GL11.GL_VIEWPORT, FOUR);
        now[at] = FOUR.get(0) + "," + FOUR.get(1) + "," + FOUR.get(2) + "," + FOUR.get(3);
        return now;
    }

    private static String number(int which, int value) {
        return which >= 7 && which != 9 ? Integer.toString(value) : "0x" + Integer.toHexString(value);
    }

    private static String name(int i) {
        return i < SWITCH.length ? SWITCH[i] : NUMBER[i - SWITCH.length];
    }

    /** At the end of a frame. All of it the first time, then what is different. */
    static void endFrame() {
        long tick = Blackbox.recorder().tick();
        if (tick - asked < EVERY || !Blackbox.wants(Category.RENDER, Level.DEBUG)) return;
        asked = tick;
        Blackbox.observe(() -> {
            String[] now = look();
            if (last == null) Causes.write(all(new Event(Level.DEBUG, "render", "gl_state", "game").with("found", "frame_end"), now));
            else {
                Event e = null;
                for (int i = 0; i < now.length; i++) {
                    if (now[i].equals(last[i])) continue;
                    if (e == null) e = new Event(Level.DEBUG, "render", "gl_state", "game").with("found", "frame_end");
                    e.with(name(i), last[i] + "->" + now[i]);
                }
                if (e != null) Causes.write(e);
            }
            last = now;
        });
    }

    /** Beside an error. */
    static Event all(Event e) {
        return all(e, look());
    }

    private static Event all(Event e, String[] now) {
        for (int i = 0; i < now.length; i++) e.with(name(i), now[i]);
        return e;
    }

    static void forget() {
        last = null;
        asked = -EVERY;
    }
}
