package blackbox.agent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Chance and the clock of a game that has to go the same way twice, docs/adr/0040. Every place that makes a new Random gets
 * a number of its own from the seed, the name of the place and how often it has been there: one more particle does not move
 * the zombies. The names are those of biny, so the plain game and the modded one draw the same.
 */
public final class Dice {
    private static final Map<String, int[]> COUNTS = new HashMap<>();
    private static final Map<String, Random> STREAMS = new HashMap<>();
    /** What was made before the scenario began: it begins anew with it. */
    private static List<Object[]> early = new ArrayList<>();
    private static long seed;
    static Names names;
    static Thread game;
    static long ticks;
    /** World.<init>#1:200000, or #1:1300-1315:200000 for those ticks, writes down who draws these numbers: two games part where another one asks. */
    static String traced;
    static Draws draws;

    private Dice() {
    }

    /** A Random has just been made here; the one that comes back takes its place. */
    public static Random seed(Random made, String where) {
        synchronized (COUNTS) {
            String place = place(where);
            int count = COUNTS.computeIfAbsent(place, k -> new int[1])[0]++;
            if (traced != null && traced.startsWith(place + "#" + count + ":")) made = draws = new Draws(traced.substring(traced.indexOf(':') + 1));
            made.setSeed(mix(place, count));
            if (early != null) early.add(new Object[]{made, place, count});
            return made;
        }
    }

    /** This one takes the place of the last one made there, so it begins like that one. */
    public static Random instead(Random made, String where) {
        synchronized (COUNTS) {
            COUNTS.get(place(where))[0]--;
            return seed(made, where);
        }
    }

    /** That of an entity: the tenth zombie is the tenth zombie, whatever else has got a number since. */
    public static Random seed(Random made, Object entity) {
        return seed(made, "Entity " + names.known(entity.getClass()));
    }

    /** Math.random(), from numbers that this place shares with no other. */
    public static double next(String where) {
        synchronized (COUNTS) {
            String place = place(where);
            return STREAMS.computeIfAbsent(place, k -> new Random(mix(k, -1))).nextDouble();
        }
    }

    /** The time of day in Minecraft.tick: a click is thrown away when the last tick was long ago. */
    public static long clock() {
        return 1_000_000_000_000L + ticks * 50;
    }

    /** Other threads draw from their own numbers, or their pace would show in ours. */
    private static String place(String where) {
        return game == null || Thread.currentThread() == game ? where : where + " @other";
    }

    static void begin(long number) {
        synchronized (COUNTS) {
            seed = number;
            STREAMS.clear();
            if (early != null) for (Object[] e : early) ((Random) e[0]).setSeed(mix((String) e[1], (Integer) e[2]));
            early = null;
        }
    }

    /** How often each place was asked: two games that differ here differ in who asks. */
    static String told() {
        synchronized (COUNTS) {
            StringBuilder s = new StringBuilder();
            for (Map.Entry<String, int[]> e : new TreeMap<>(COUNTS).entrySet()) s.append("new\t").append(e.getKey()).append('\t').append(e.getValue()[0]).append('\n');
            return s.toString();
        }
    }

    static long mix(String place, int count) {
        long h = 0xcbf29ce484222325L ^ seed;
        for (int i = 0; i < place.length(); i++) h = (h ^ place.charAt(i)) * 0x100000001b3L;
        h += (count + 2) * 0x9e3779b97f4a7c15L;
        h = (h ^ h >>> 30) * 0xbf58476d1ce4e5b9L;
        h = (h ^ h >>> 27) * 0x94d049bb133111ebL;
        return h ^ h >>> 31;
    }
}
