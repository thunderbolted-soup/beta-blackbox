package blackbox.core;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/**
 * Collects what threads other than the game's did to the game. They only count and sometimes leave a stack here; the
 * game thread turns that into events with {@link #tell}. Counts are exact. Stacks are samples where a spot is touched
 * often, so a rare second caller of a busy spot can be missed.
 */
public final class Strays {
    static final int REPEAT = 200, REMIND = 6000; // ticks; the reminder keeps a stack inside the ten minutes on disk
    private static final int MAX_PLACES = 200, KEY_FRAMES = 6, STEP = 4096;
    private static final long REST = 50_000_000;

    /** A piece of state that belongs to the game thread. */
    public static final class Spot {
        final String name;
        final boolean busy;
        final String why;

        /** @param why why it is harmless, or null when it is not */
        public Spot(String name, boolean busy, String why) {
            this.name = name;
            this.busy = busy;
            this.why = why;
        }
    }

    /** One caller: a spot, a kind of thread and the nearest frames. */
    private static final class Place {
        final Spot spot;
        final String thread, detail;
        final long tick;
        final StackTraceElement[] stack;
        final AtomicLong seen = new AtomicLong(1);
        long told, toldAt, event;

        Place(Spot spot, String thread, String detail, long tick, StackTraceElement[] stack) {
            this.spot = spot;
            this.thread = thread;
            this.detail = detail;
            this.tick = tick;
            this.stack = stack;
        }
    }

    /** Written by one thread only, read by the game thread. */
    private static final class Tally extends AtomicLong {
        final Spot spot;
        final String thread;
        final WeakReference<Thread> owner = new WeakReference<>(Thread.currentThread());
        long next = 1, looked;

        Tally(Spot spot, String thread) {
            this.spot = spot;
            this.thread = thread;
        }
    }

    private static final class Total {
        final List<Tally> live = new ArrayList<>();
        long ended, told, first;

        long sum() {
            long sum = ended;
            for (Tally t : live) sum += t.get();
            return sum;
        }
    }

    /** Writes an event together with the stack, on the game thread. Returns the number of the event. */
    public interface Teller {
        long tell(Event event, StackTraceElement[] stack);
    }

    private final Spot[] spots;
    private final Predicate<StackTraceElement> ours;
    private final ThreadLocal<Tally[]> mine;
    private final ConcurrentLinkedQueue<Tally> newTallies = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<Place> newPlaces = new ConcurrentLinkedQueue<>();
    private final ConcurrentHashMap<String, Place> places = new ConcurrentHashMap<>();
    /** The tick the game is in, for the other threads. */
    public volatile long tick;

    // game thread only
    private final Map<String, Total> totals = new HashMap<>();
    private long nextRepeat;

    /** @param ours frames of the recorder itself, left out of stacks */
    public Strays(Spot[] spots, Predicate<StackTraceElement> ours) {
        this.spots = spots;
        this.ours = ours;
        this.mine = ThreadLocal.withInitial(() -> new Tally[spots.length]);
    }

    // ---- other threads

    /** Counts one touch. True when it is worth calling {@link #look}. */
    public boolean count(int spot) {
        Tally[] tallies = mine.get();
        Tally t = tallies[spot];
        if (t == null) {
            t = tallies[spot] = new Tally(spots[spot], kind(Thread.currentThread().getName()));
            newTallies.add(t);
        }
        long n = t.get() + 1;
        t.lazySet(n);
        if (n < t.next) return false;
        if (spots[spot].why != null) {
            t.next = Long.MAX_VALUE;
            return true;
        }
        if (!spots[spot].busy && n < 256) {
            t.next = n + 1;
            return true;
        }
        t.next = n + Math.min(n, STEP);
        if (n < STEP) return true;
        long now = System.nanoTime();
        if (now - t.looked < REST) return false;
        t.looked = now;
        return true;
    }

    public void look(int spot, String detail) {
        List<StackTraceElement> kept = new ArrayList<>();
        for (StackTraceElement f : new Throwable().getStackTrace()) {
            if (!f.getClassName().equals(Strays.class.getName()) && !ours.test(f)) kept.add(f);
        }
        String thread = kind(Thread.currentThread().getName());
        StringBuilder key = new StringBuilder(spots[spot].name).append('|').append(spots[spot].why != null).append('|').append(thread);
        if (spots[spot].why == null) {
            for (int i = 0; i < Math.min(KEY_FRAMES, kept.size()); i++) {
                key.append('|').append(kept.get(i).getClassName()).append('.').append(kept.get(i).getMethodName());
            }
        }
        Place known = places.get(key.toString());
        if (known == null && places.size() < MAX_PLACES) {
            Place fresh = new Place(spots[spot], thread, detail, tick, kept.toArray(new StackTraceElement[0]));
            known = places.putIfAbsent(key.toString(), fresh);
            if (known == null) {
                newPlaces.add(fresh);
                return;
            }
        }
        if (known != null) known.seen.incrementAndGet();
    }

    /** Threads of one pool are one kind. What is in brackets goes: Shineko puts the date and the time zone there. */
    public static String kind(String name) {
        int bracket = name.indexOf('(');
        if (bracket > 0) name = name.substring(0, bracket);
        return name.trim().replaceAll("[-#\\s]*\\d+$", "").replaceAll("[\\s=]+", "_");
    }

    // ---- game thread

    /** Once per tick. */
    public void tell(Teller out) {
        for (Tally t; (t = newTallies.poll()) != null; ) {
            if (t.spot.why == null) totals.computeIfAbsent(t.spot.name + "|" + t.thread, k -> new Total()).live.add(t);
        }
        for (Place p; (p = newPlaces.poll()) != null; ) tell(p, out, false);
        if (tick < nextRepeat) return;
        nextRepeat = tick + REPEAT;
        repeat(out);
        for (Place p : places.values()) {
            if (p.spot.why == null && p.event != 0 && tick - p.toldAt >= REMIND && p.seen.get() > p.told) tell(p, out, true);
        }
    }

    /** There may be no next tick. */
    public void tellAll(Teller out) {
        nextRepeat = tick;
        tell(out);
    }

    private void tell(Place p, Teller out, boolean again) {
        p.told = p.seen.get();
        p.toldAt = tick;
        Event e = p.spot.why == null ? new Event(Level.ERROR, "system", "thread_violation", p.thread)
                : new Event(Level.DEBUG, "system", "thread_known", p.thread);
        e.with("what", p.spot.name);
        if (p.detail != null) e.with("at", p.detail);
        if (again) e.with("again", "e" + p.event);
        else if (p.tick != tick) e.with("seen", p.tick);
        if (p.spot.why != null) e.with("why", p.spot.why);
        long id = out.tell(e, p.stack);
        if (!again) p.event = id;
        if (p.spot.why != null) return;
        Total total = totals.computeIfAbsent(p.spot.name + "|" + p.thread, k -> new Total()); // its tally may come only with the next tick
        if (total.first != 0) return;
        total.first = id;
        total.told = 1; // this one
    }

    private void repeat(Teller out) {
        for (Map.Entry<String, Total> entry : totals.entrySet()) {
            Total t = entry.getValue();
            for (Iterator<Tally> i = t.live.iterator(); i.hasNext(); ) {
                Tally tally = i.next();
                Thread owner = tally.owner.get();
                if (owner != null && owner.isAlive()) continue;
                t.ended += tally.get();
                i.remove();
            }
            long sum = t.sum();
            if (sum <= t.told) continue;
            String[] spotAndThread = entry.getKey().split("\\|", 2);
            out.tell(new Event(Level.ERROR, "system", "thread_repeat", spotAndThread[1]).with("what", spotAndThread[0])
                    .with("times", sum - t.told).with("total", sum).with("first", "e" + t.first), null);
            t.told = sum;
        }
    }
}
