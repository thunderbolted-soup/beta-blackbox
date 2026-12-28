package blackbox.mod.viewer;

/** Where the time of a frame goes while a recording is watched. {@link #worst} is asked by tests, and by whoever looks for a jerk. */
public final class Pace {
    static final int READ = 0, DIFFER = 1, BLOCKS = 2, CONTENTS = 3, PEOPLE = 4, CHUNKS = 5, WORLD = 6;
    private static final String[] NAMES = {"read", "differ", "blocks", "contents", "people", "chunks", "world"};
    private static final long[] now = new long[NAMES.length], then = new long[NAMES.length];
    private static long began, longest, building, changing;
    private static int built, changed, blocks;
    /** Of the longest frame: the parts of the game itself, and the time of the processor: the rest of it is waiting. */
    private static long[] worst = new long[0];
    private static long processor, used;
    private static final java.lang.management.ThreadMXBean THREADS = java.lang.management.ManagementFactory.getThreadMXBean();

    private Pace() {
    }

    /** @return the clock, for the next part */
    static long took(int part, long since) {
        long clock = System.nanoTime();
        now[part] += clock - since;
        return clock;
    }

    static void frame() {
        long clock = System.nanoTime(), took = clock - began;
        long busy = THREADS.isCurrentThreadCpuTimeSupported() ? THREADS.getCurrentThreadCpuTime() : 0;
        if (began != 0 && took > longest) {
            longest = took;
            used = busy - processor;
            worst = blackbox.mod.Machine.laps();
            System.arraycopy(now, 0, then, 0, now.length);
        }
        java.util.Arrays.fill(now, 0);
        began = clock;
        processor = busy;
    }

    /** One chunk was put into the world. */
    static void built(long nanos) {
        built++;
        building += nanos;
    }

    /** So many blocks of one chunk were changed. */
    static void changed(int count, long nanos) {
        changed++;
        blocks += count;
        changing += nanos;
    }

    static void left() {
        began = longest = 0;
    }

    /** The longest frame since the last time this was asked, in milliseconds, and what of it was ours; the rest is the game that draws. */
    public static String worst() {
        StringBuilder s = new StringBuilder().append(longest / 100_000 / 10.0).append(" ms:");
        for (int i = 0; i < then.length; i++) s.append(' ').append(NAMES[i]).append(' ').append(then[i] / 100_000 / 10.0);
        if (built > 0) s.append("; ").append(built).append(" chunks at ").append(building / built / 1000).append(" us");
        if (changed > 0) s.append("; changes ").append(changed).append(" times at ").append(changing / changed / 1000).append(" us, ").append(blocks / changed).append(" blocks each");
        s.append("; of the game:");
        for (int i = 0; i < worst.length; i++) if (worst[i] >= 1_000_000) s.append(' ').append(blackbox.mod.Machine.Part.values()[i].name().toLowerCase(java.util.Locale.ROOT)).append(' ').append(worst[i] / 100_000 / 10.0);
        s.append("; processor ").append(used / 100_000 / 10.0);
        longest = building = changing = 0;
        built = changed = blocks = 0;
        return s.toString();
    }
}
