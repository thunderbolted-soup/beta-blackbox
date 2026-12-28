package blackbox.mod;

import blackbox.core.LightCopy;
import blackbox.core.Recorder;
import blackbox.core.SkyTick;
import blackbox.mod.mixin.WorldAccess;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.modificationstation.stationapi.impl.world.chunk.ChunkSection;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;

import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The light as it is, not as it should be. Shineko writes it on a thread of its own, so whoever writes only leaves a mark
 * on the chunk; the game thread looks at the marks of every chunk once a second and copies what is marked. What nobody has
 * marked comes with the copy of the chunk that goes round, {@link Chunks}. The hour and the weather are here too.
 */
public final class Lights {
    /** Ticks between two looks at the same chunk. */
    static final int EVERY = 20;
    /** Marks of a chunk: the halves of its sections, two for each, then who. Sections further apart than this share one. */
    private static final int SECTIONS = 32, HALVES = SECTIONS * 2;
    public static final int MARKS = HALVES + 3;

    private static Thread shineko;
    /** They have changed their place in the list that is gone through, and would miss their turn. */
    private static final List<FlattenedChunk> MOVED = new ArrayList<>();
    private static final SkyTick SKY = new SkyTick();
    private static int phase;
    /** Ticks without a look, because the disk was behind; and how many turns are still to be made up for. */
    private static long waits;
    private static int debt;
    private static long looks, copies, halves, nanos, worst;

    private Lights() {
    }

    // ---- any thread: only marks, and nothing is asked

    /** The light is in the array already: a mark that came first could be taken away before the light is there. */
    public static void written(Chunk chunk, LightType type, int y) {
        byte[] marks = ((Followed) chunk).blackbox$marks();
        VarHandle.releaseFence(); // costs nothing on this kind of processor, but Java must not move the marks up
        marks[half(y >> 4, type == LightType.SKY)] = 1;
        VarHandle.releaseFence();
        marks[HALVES + who()] = 1;
    }

    /** The height map writes the light of the sky into the sections itself. */
    public static void column(Chunk chunk) {
        byte[] marks = ((Followed) chunk).blackbox$marks();
        VarHandle.releaseFence();
        for (int i = 1; i < HALVES; i += 2) marks[i] = 1;
        VarHandle.releaseFence();
        marks[HALVES + who()] = 1;
    }

    private static int half(int section, boolean sky) {
        return (section & SECTIONS - 1) << 1 | (sky ? 1 : 0);
    }

    private static int who() {
        Thread t = Thread.currentThread();
        if (t == Blackbox.gameThread()) return 0;
        if (t == shineko) return 1;
        if (!Guard.isShineko(t)) return 2;
        shineko = t;
        return 1;
    }

    // ---- the game thread

    static void moved(FlattenedChunk chunk) {
        MOVED.add(chunk);
    }

    static void stop() {
        MOVED.clear();
    }

    static void endTick(Recorder r, List<FlattenedChunk> followed) {
        long start = System.nanoTime(), before = copies;
        debt = Math.min(EVERY, debt + 1);
        if (!r.roomForLight()) {
            waits++;
            return;
        }
        for (int turns = Math.min(debt, 4); turns > 0; turns--, debt--) {
            phase = (phase + 1) % EVERY;
            for (int i = phase; i < followed.size(); i += EVERY) look(r, followed.get(i));
        }
        for (FlattenedChunk c : MOVED) if (Chunks.since(c) >= 0) look(r, c);
        MOVED.clear();
        looks++;
        long took = System.nanoTime() - start;
        nanos += took;
        if (copies > before) worst = Math.max(worst, took);
    }

    private static int who(byte[] marks) {
        int by = 0;
        for (int i = 0; i < 3; i++) {
            if (marks[HALVES + i] == 0) continue;
            marks[HALVES + i] = 0;
            by |= 1 << i;
        }
        return by;
    }

    private static void look(Recorder r, FlattenedChunk chunk) {
        byte[] marks = ((Followed) chunk).blackbox$marks();
        int by = who(marks);
        if (by == 0) return;
        // Whoever writes marks the half first, then himself. If he did it while we took him away, his half has to be seen
        // below; without the fence one time in a thousand it was not, and nobody would have looked here again.
        VarHandle.fullFence();
        long wanted = 0;
        for (int i = 0; i < HALVES; i++) {
            if (marks[i] == 0) continue;
            marks[i] = 0;
            wanted |= 1L << i;
        }
        copy(r, chunk, by, wanted);
    }

    /** All of it. @param by what is known of who wrote it, besides the marks */
    static void whole(Recorder r, FlattenedChunk chunk, int by) {
        long start = System.nanoTime();
        byte[] marks = ((Followed) chunk).blackbox$marks();
        by |= who(marks);
        java.util.Arrays.fill(marks, 0, HALVES, (byte) 0);
        copy(r, chunk, by, -1);
        nanos += System.nanoTime() - start;
    }

    private static void copy(Recorder r, FlattenedChunk chunk, int by, long wanted) {
        VarHandle.fullFence(); // first the marks are gone, then it is read: what is written meanwhile leaves a new mark
        LightCopy copy = r.lightCopy();
        copy.begin(chunk.x, chunk.z, by);
        for (int i = 0; i < chunk.sections.length; i++) {
            ChunkSection section = chunk.sections[i];
            if (section == null) continue;
            int y = chunk.world.sectionIndexToCoord(i);
            if (wanted != -1 && (wanted >> half(y, false) & 3) != 0) Renders.lit(chunk.x, y, chunk.z);
            if ((wanted >> half(y, false) & 1) != 0) {
                copy.half(y, false, section.getLightArray(LightType.BLOCK).data);
                halves++;
            }
            if ((wanted >> half(y, true) & 1) != 0) {
                copy.half(y, true, section.getLightArray(LightType.SKY).data);
                halves++;
            }
        }
        copies++;
        r.light(copy);
    }

    // ---- the hour and the weather

    static void sky(Recorder r, World world) {
        WorldAccess of = (WorldAccess) world;
        SKY.time = world.getTime();
        SKY.rain = of.blackbox$rain();
        SKY.thunder = of.blackbox$thunder();
        SKY.darkness = world.ambientDarkness;
        SKY.flash = world.lightningTicksLeft;
        SKY.difficulty = world.difficulty;
        r.sky(SKY);
    }

    static String price() {
        return String.format(Locale.ROOT, "Light: %.1f us a tick for looking at the marks and copying, at worst %.0f; %d copies, %d halves of sections; %d ticks without a look, the disk was behind",
                nanos / 1e3 / Math.max(1, looks), worst / 1e3, copies, halves, waits);
    }
}
