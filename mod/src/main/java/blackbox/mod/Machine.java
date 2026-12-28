package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.GLU;

import java.util.Arrays;
import java.util.Locale;

/**
 * Where the time of the game thread goes: marks in the frame and in the tick, each costs one look at the clock. And the
 * errors of OpenGL. All of it runs on the game thread only.
 */
public final class Machine {
    /** What the time after a mark is counted for. */
    public enum Part { OTHER, INPUT, CAMERA, ENTITIES, WORLD, EFFECTS, PARTICLES, LIGHT, SOUND, WINDOW, DRAW, SLEEP }

    private static final int PARTS = Part.values().length, TICK_PARTS = Part.PARTICLES.ordinal();
    private static final long SLOW = 50_000_000;

    private static final long[] FRAME = new long[PARTS], SECOND = new long[PARTS], LAST = new long[PARTS], TICK = new long[PARTS];
    private static Part now = Part.OTHER;
    private static long last, tickStart, worstTick;
    private static int frames, ticks;
    private static long slowTold = -20, slowest;
    private static boolean loading;

    private Machine() {
    }

    public static void lap(Part part) {
        long t = System.nanoTime();
        if (last != 0) FRAME[now.ordinal()] += t - last;
        last = t;
        now = part;
    }

    public static void tickBegins() {
        lap(Part.INPUT);
        tickStart = last;
    }

    public static void tickEnds() {
        lap(Part.OTHER);
        worstTick = Math.max(worstTick, last - tickStart);
        ticks++;
    }

    /** The world has just been opened: the frame is long for a reason. */
    static void loading() {
        loading = true;
    }

    /** Start of a frame, so the one before is over. */
    static void frame(int ticksInIt) {
        lap(Part.OTHER);
        long all = 0;
        for (int i = 0; i < PARTS; i++) {
            all += FRAME[i];
            SECOND[i] += FRAME[i];
        }
        frames++;
        long busy = all - FRAME[Part.SLEEP.ordinal()];
        if (busy > SLOW) {
            long[] parts = FRAME.clone();
            Blackbox.observe(() -> slow(busy, parts));
        }
        System.arraycopy(FRAME, 0, LAST, 0, PARTS);
        Arrays.fill(FRAME, 0);
        if (probing > 0) probing--;
    }

    /** Once a second is enough, unless it gets worse: at 15 frames a second every one is slow. */
    private static void slow(long nanos, long[] parts) {
        long tick = Blackbox.recorder().tick();
        boolean loaded = loading;
        loading = false;
        if (tick - slowTold < 20 && nanos <= slowest) return;
        slowTold = tick;
        slowest = nanos;
        int most = 0;
        for (int i = 1; i < PARTS; i++) if (parts[i] > parts[most]) most = i;
        Event e = new Event(loaded ? Level.INFO : Level.WARN, "render", "slow_frame", "game").with("ms", nanos / 1_000_000).with("most", name(most));
        for (int i = 0; i < PARTS; i++) if (parts[i] >= 1_000_000) e.with(name(i), parts[i] / 1_000_000);
        if (loaded) e.with("loading", true);
        long gc = Watcher.pausedLately();
        if (gc > 0) e.with("gcMs", gc);
        Causes.record(e);
    }

    private static String name(int part) {
        return Part.values()[part].name().toLowerCase(Locale.ROOT);
    }

    /** The frame before this one, by {@link Part}. */
    public static long[] laps() {
        return LAST.clone();
    }

    static void beginTick() {
        if (Blackbox.recorder().tick() % 20 != 0 || ticks == 0) return;
        if (Blackbox.wants(Category.SYSTEM, Level.DEBUG)) {
            Event e = new Event(Level.DEBUG, "system", "tick_time", "game").with("ticks", ticks).with("frames", frames).with("worstTick", worstTick / 1e6);
            for (int i = 1; i < PARTS; i++) e.with(name(i), SECOND[i] / 1e6 / (i <= TICK_PARTS ? ticks : Math.max(frames, 1))); // ms in one tick or in one frame
            Causes.record(e);
        }
        Arrays.fill(SECOND, 0);
        ticks = frames = 0;
        worstTick = 0;
    }

    // ---- OpenGL: the game itself asks for errors before and after drawing. More questions only when there was an answer.

    private static final int PROBE = 100, REPEAT = 200;
    private static int probing, lastCode, times;
    private static String lastWhere;
    private static long glTold = -REPEAT;

    /** What Minecraft.logGlError got. */
    public static void glError(int code, String where) {
        if (code == 0) return;
        probing = PROBE;
        Blackbox.watch(() -> {
            long tick = Blackbox.recorder().tick();
            times++;
            if (code == lastCode && where.equals(lastWhere) && tick - glTold < REPEAT) return;
            lastCode = code;
            lastWhere = where;
            glTold = tick;
            Causes.record(GlState.all(new Event(Level.ERROR, "render", "gl_error", "game").with("code", code).with("error", GLU.gluErrorString(code))
                    .with("found", where).with("times", times)));
            times = 0;
        });
    }

    /** Between the parts of a frame, for a hundred frames after an error: it says which part makes it. */
    public static void probe(String after) {
        if (probing > 0) glError(GL11.glGetError(), after);
    }
}
