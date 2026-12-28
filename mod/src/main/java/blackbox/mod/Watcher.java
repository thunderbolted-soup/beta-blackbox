package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Strays;
import com.sun.management.GarbageCollectionNotificationInfo;

import javax.management.NotificationEmitter;
import javax.management.openmbean.CompositeData;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Looks at the program from a thread of its own, once a second: memory, pauses of the garbage collector, who is busy.
 * The game thread only takes what is ready. Knows nothing of the world.
 */
final class Watcher {
    private static final int LIMIT = 500;
    private static final long PAUSE_MS = 20;

    private record News(Event event, long nanos) {
    }

    private static final Queue<News> NEWS = new ConcurrentLinkedQueue<>();
    private static final java.util.concurrent.atomic.AtomicInteger WAITING = new java.util.concurrent.atomic.AtomicInteger(), DROPPED = new java.util.concurrent.atomic.AtomicInteger();
    private static volatile long paused, pausedAt;
    private static volatile boolean wanted;

    private Watcher() {
    }

    static void start() {
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            // ZGC and Shenandoah have one bean for the work beside the game and one for the pauses
            if (gc.getName().contains("Cycles") || gc.getName().contains("Concurrent") || !(gc instanceof NotificationEmitter)) continue;
            ((NotificationEmitter) gc).addNotificationListener((n, x) -> {
                if (!n.getType().equals(GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION)) return;
                GarbageCollectionNotificationInfo info = GarbageCollectionNotificationInfo.from((CompositeData) n.getUserData());
                long ms = info.getGcInfo().getDuration();
                if (ms <= 0) return;
                paused = ms;
                pausedAt = System.nanoTime();
                if (ms >= PAUSE_MS) tell(new Event(Level.WARN, "system", "gc_pause", "game").with("ms", ms).with("collector", info.getGcName().replace(' ', '_'))
                        .with("why", info.getGcCause()).with("freedMb", (used(info.getGcInfo().getMemoryUsageBeforeGc()) - used(info.getGcInfo().getMemoryUsageAfterGc())) >> 20));
            }, null, null);
        }
        Thread t = new Thread(Watcher::run, "Blackbox watcher");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static long used(Map<String, java.lang.management.MemoryUsage> pools) {
        long sum = 0;
        for (Map.Entry<String, java.lang.management.MemoryUsage> p : pools.entrySet()) {
            if (!p.getKey().contains("Meta") && !p.getKey().contains("Code") && !p.getKey().contains("Class")) sum += p.getValue().getUsed();
        }
        return sum;
    }

    /** Milliseconds of the last pause, if it was within the last half a second. */
    static long pausedLately() {
        return System.nanoTime() - pausedAt < 500_000_000 ? paused : 0;
    }

    /** From any thread. */
    static void tell(Event e) {
        if (WAITING.get() >= LIMIT) {
            DROPPED.incrementAndGet();
            return;
        }
        WAITING.incrementAndGet();
        NEWS.add(new News(e, System.nanoTime()));
    }

    /** On the game thread: the news gets the number of this tick, "ago" says how old it is. */
    static void beginTick() {
        wanted = Blackbox.wants(Category.SYSTEM, Level.DEBUG);
        for (News n; (n = NEWS.poll()) != null; ) {
            WAITING.decrementAndGet();
            long ago = (System.nanoTime() - n.nanos) / 1_000_000;
            if (ago > 2000 && n.event.name.equals("gc_pause")) continue; // from before the game was up
            if (ago >= 50) n.event.with("agoMs", ago);
            Causes.write(n.event);
        }
        int dropped = DROPPED.getAndSet(0);
        if (dropped > 0) Causes.write(new Event(Level.WARN, "system", "log_flood", "game").with("lost", dropped));
    }

    // ---- the thread

    private static void run() {
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        boolean cpu = threads.isThreadCpuTimeSupported() && threads.isThreadCpuTimeEnabled();
        Map<Long, Long> before = new HashMap<>();
        long at = System.nanoTime();
        try {
            while (true) {
                Thread.sleep(1000);
                Journal.repeated();
                if (!wanted) {
                    before.clear();
                    continue;
                }
                long now = System.nanoTime();
                Map<Long, Long> spent = new HashMap<>();
                TreeMap<String, Double> busy = new TreeMap<>();
                long[] ids = threads.getAllThreadIds();
                if (cpu) for (long id : ids) {
                    long t = threads.getThreadCpuTime(id);
                    spent.put(id, t);
                    double share = before.containsKey(id) ? 100.0 * (t - before.get(id)) / (now - at) : 0;
                    if (share < 1) continue;
                    ThreadInfo info = threads.getThreadInfo(id);
                    if (info != null) busy.merge(Strays.kind(info.getThreadName()), share, Double::sum);
                }
                boolean first = before.isEmpty();
                before = spent;
                at = now;
                if (first) continue;
                StringBuilder who = new StringBuilder();
                busy.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue(), a.getValue())).limit(6)
                        .forEach(e -> who.append(who.length() == 0 ? "" : ",").append(Personal.clean(e.getKey())).append(':').append(String.format(Locale.ROOT, "%.0f%%", e.getValue())));
                Runtime r = Runtime.getRuntime();
                tell(new Event(Level.DEBUG, "system", "memory", "game").with("usedMb", r.totalMemory() - r.freeMemory() >> 20).with("heapMb", r.totalMemory() >> 20)
                        .with("maxMb", r.maxMemory() >> 20).with("outsideMb", ManagementFactory.getMemoryMXBean().getNonHeapMemoryUsage().getUsed() >> 20)
                        .with("threads", ids.length).with("busy", who.length() == 0 ? "none" : who));
            }
        } catch (InterruptedException e) {
            // nobody does that
        } catch (Throwable t) {
            Blackbox.missing("memory and threads", t);
        }
    }
}
