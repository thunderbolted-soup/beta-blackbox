package testkit;

import net.minecraft.client.Minecraft;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Locale;

/**
 * -Dtestkit.measure=FROM,TO with any scenario: every frame and every tick between these two ticks, then the game stops.
 * For the game with the mod against the game without it (tools/measure.py), so it asks nothing of the mod that is not there.
 * -Dtestkit.recording=off: the mod is there and records nothing.
 */
final class Measure {
    private static final String RANGE = System.getProperty("testkit.measure");
    static final boolean ON = RANGE != null;
    private static final int FROM = ON ? Integer.parseInt(RANGE.split(",")[0]) : 0, TO = ON ? Integer.parseInt(RANGE.split(",")[1]) : 0;
    private static final long[] FRAMES = new long[ON ? 1_000_000 : 0];
    private static final long[] TICKS = new long[ON ? 100_000 : 0];
    private static final long[] HEAP = new long[ON ? 10_000 : 0];
    private static int frames, ticks, heaps;
    private static boolean running;
    private static long started, cpu, allocated, collections, collecting, behind;
    private static Object recorder;
    private static Method behindMethod;
    private static boolean noMod;

    private Measure() {
    }

    static void tick(int t, Minecraft mc) {
        if (!ON) return;
        if (t == 5 && System.getProperty("testkit.recording", "on").equals("off")) Scenario.set("recording", false);
        if (t == FROM) {
            running = true;
            started = System.nanoTime();
            cpu = os().getProcessCpuTime();
            allocated = threads().getTotalThreadAllocatedBytes();
            collections = collections(false);
            collecting = collections(true);
        }
        if (running && t % 20 == 0 && heaps < HEAP.length) HEAP[heaps++] = used();
        if (running) behind = Math.max(behind, behind());
        if (t == TO) {
            running = false;
            report(t);
            mc.scheduleStop();
        }
    }

    static void frame(long nanos) {
        if (running && frames < FRAMES.length) FRAMES[frames++] = nanos;
    }

    static void ticked(long nanos) {
        if (running && ticks < TICKS.length) TICKS[ticks++] = nanos;
    }

    private static com.sun.management.OperatingSystemMXBean os() {
        return (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
    }

    private static com.sun.management.ThreadMXBean threads() {
        return (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    }

    private static long collections(boolean time) {
        long sum = 0;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) sum += time ? gc.getCollectionTime() : gc.getCollectionCount();
        return sum;
    }

    private static long used() {
        Runtime r = Runtime.getRuntime();
        return r.totalMemory() - r.freeMemory();
    }

    /** Bytes of the recording that wait for the disk; 0 without the mod. */
    private static long behind() {
        if (noMod) return 0;
        try {
            if (behindMethod == null) {
                recorder = Class.forName("blackbox.mod.Blackbox").getMethod("recorder").invoke(null);
                behindMethod = recorder.getClass().getMethod("behind");
            }
            return (long) behindMethod.invoke(recorder);
        } catch (Exception e) {
            noMod = true; // asking again every tick costs the game without the mod a failed class search each time
            return 0;
        }
    }

    private static String times(String name, long[] values, int count) {
        long[] sorted = Arrays.copyOf(values, count);
        Arrays.sort(sorted);
        long sum = 0;
        int over50 = 0;
        for (long v : sorted) {
            sum += v;
            if (v > 50_000_000) over50++;
        }
        return String.format(Locale.ROOT, "%1$s_n=%2$d %1$s_mean=%3$.4f %1$s_median=%4$.4f %1$s_p99=%5$.4f %1$s_p999=%6$.4f %1$s_max=%7$.3f %1$s_over50=%8$d",
                name, count, sum / 1e6 / count, sorted[count / 2] / 1e6, sorted[(int) (count * 0.99)] / 1e6, sorted[(int) (count * 0.999)] / 1e6, sorted[count - 1] / 1e6, over50);
    }

    private static void report(int t) {
        double wall = (System.nanoTime() - started) / 1e9;
        double cores = (os().getProcessCpuTime() - cpu) / 1e9 / wall;
        double alloc = (threads().getTotalThreadAllocatedBytes() - allocated) / wall / (1 << 20);
        long count = collections(false) - collections, time = collections(true) - collecting;
        long[] heap = Arrays.copyOf(HEAP, heaps);
        Arrays.sort(heap);
        System.gc();
        long live = used();
        Scenario.say("measure " + times("tick", TICKS, ticks) + " " + times("frame", FRAMES, frames) + String.format(Locale.ROOT,
                " wall=%.2f fps=%.1f tps=%.2f cores=%.2f alloc_mbs=%.1f gc_n=%d gc_ms=%d heap_median_mb=%d heap_max_mb=%d live_mb=%d behind_max=%d",
                wall, frames / wall, ticks / wall, cores, alloc, count, time, heap.length > 0 ? heap[heap.length / 2] >> 20 : 0,
                heap.length > 0 ? heap[heap.length - 1] >> 20 : 0, live >> 20, behind));
        if (behindMethod != null) {
            Scenario.say("measure gaps=" + Scenario.recorder("gaps") + " lost=" + Scenario.recorder("lostInAll") + " active=" + Scenario.recorder("active"));
        }
    }
}
