package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import blackbox.mod.mixin.PlayerStatsAccess;
import blackbox.mod.mixin.StatAccess;
import blackbox.mod.mixin.ToastAccess;
import net.minecraft.achievement.Achievement;
import net.minecraft.achievement.Achievements;
import net.minecraft.stat.PlayerStats;
import net.minecraft.stat.Stat;
import net.minecraft.stat.StatFormatter;
import net.modificationstation.stationapi.api.registry.StatRegistry;
import net.modificationstation.stationapi.api.util.Identifier;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.Pattern;

/** Achievements and statistics. The sum of "by" over all stat.up is the difference between the lists at both ends. */
public final class Statistics {
    /** What grows nearly every tick is told as one sum this often. */
    private static final int SUM_EVERY = 200;
    private static final int FIRST_ACHIEVEMENT = 5242880;
    private static final String[] ACHIEVEMENTS = {"openInventory", "mineWood", "buildWorkBench", "buildPickaxe", "buildFurnace",
            "acquireIron", "buildHoe", "makeBread", "bakeCake", "buildBetterPickaxe", "cookFish", "onARail", "buildSword", "killEnemy",
            "killCow", "flyPig"};
    private static final Map<Integer, String> PLAIN = Map.ofEntries(Map.entry(1000, "start_game"), Map.entry(1001, "create_world"),
            Map.entry(1002, "load_world"), Map.entry(1003, "join_multiplayer"), Map.entry(1004, "leave_game"),
            Map.entry(1100, "play_ticks"), Map.entry(2000, "walk_cm"), Map.entry(2001, "swim_cm"), Map.entry(2002, "fall_cm"),
            Map.entry(2003, "climb_cm"), Map.entry(2004, "fly_cm"), Map.entry(2005, "dive_cm"), Map.entry(2006, "minecart_cm"),
            Map.entry(2007, "boat_cm"), Map.entry(2008, "pig_cm"), Map.entry(2010, "jump"), Map.entry(2011, "drop"),
            Map.entry(2020, "damage_dealt"), Map.entry(2021, "damage_taken"), Map.entry(2022, "deaths"), Map.entry(2023, "mob_kills"),
            Map.entry(2024, "player_kills"), Map.entry(2025, "fish_caught"));

    private static final Map<Stat, String> NAMES = new IdentityHashMap<>();
    /** Grown since the last sum. */
    private static final Map<Stat, int[]> SUMS = new IdentityHashMap<>();
    /** Achievements refused lately: the tick of the event and how often since. */
    private static final Map<Stat, long[]> REFUSED = new IdentityHashMap<>();
    private static int sumTicks;

    private static Achievement shown;
    private static boolean hint;
    private static long toast, toastTick, hinted, got;

    private Statistics() {
    }

    private static String me() {
        return Blackbox.game().player == null ? "player" : Who.entity(Blackbox.game().player);
    }

    // ---- names: the game keeps only translated ones

    static String name(Stat stat) {
        return NAMES.computeIfAbsent(stat, s -> {
            int id = s.id, at = id & 0xFFFF;
            if (s instanceof Achievement) {
                int n = id - FIRST_ACHIEVEMENT;
                return "achievement." + (n >= 0 && n < ACHIEVEMENTS.length ? ACHIEVEMENTS[n] : given(s));
            }
            return switch (id >> 16) {
                case 256 -> "mine." + Who.kind(at);
                case 257 -> "craft." + Who.kind(at);
                case 258 -> "use." + Who.kind(at);
                case 259 -> "break." + Who.kind(at);
                default -> PLAIN.getOrDefault(id, given(s));
            };
        });
    }

    private static String given(Stat s) {
        Identifier id = StatRegistry.INSTANCE.getId(s);
        if (id != null) return id.toString();
        return s.stringId == null ? "id" + s.id : s.stringId.trim().replaceAll("[\\s=]+", "_") + ":" + s.id;
    }

    private static PlayerStats stats() {
        return Blackbox.game().stats;
    }

    // ---- growing

    /** End of PlayerStats.increment, which everything passes, also what other mods add. */
    public static void grew(PlayerStats stats, Stat stat, int by) {
        if (stat == null || by == 0 || !Blackbox.watching() || stats != stats()) return;
        StatFormatter format = ((StatAccess) stat).blackbox$formatter();
        boolean distance = format == Stat.DISTANCE_PROVIDER;
        boolean again = stat instanceof Achievement && stats.get(stat) != by;
        if (!distance && !again && format != Stat.TIME_PROVIDER) {
            Blackbox.watch(() -> Causes.record(up(stat, by)));
            return;
        }
        Blackbox.watch(() -> {
            SUMS.computeIfAbsent(stat, s -> new int[1])[0] += by;
            if (distance && Blackbox.wants(Category.STAT, Level.DEBUG))
                Causes.record(new Event(Level.DEBUG, "stat", "step", me()).with("stat", name(stat)).with("by", by));
            Cost.about("stat");
        });
    }

    private static Event up(Stat stat, int by) {
        return new Event(Level.INFO, "stat", "up", me()).with("stat", name(stat)).with("by", by).with("now", stats().get(stat));
    }

    private static void sum() {
        SUMS.forEach((stat, by) -> {
            if (by[0] != 0) Causes.write(up(stat, by[0]).with("over", sumTicks));
            by[0] = 0;
        });
        sumTicks = 0;
    }

    /** PlayerStats.tick(Map) puts whole numbers in place: the file has been read, or a server has answered. */
    public static void replaced(PlayerStats stats, Runnable original) {
        Map<Stat, Integer> before = Blackbox.watching() ? all(stats) : null;
        original.run();
        if (before != null) Blackbox.watch(() -> all(stats).forEach((stat, now) -> {
            int by = now - before.getOrDefault(stat, 0);
            if (by != 0) Causes.record(up(stat, by).with("how", "file"));
        }));
    }

    private static Map<Stat, Integer> all(PlayerStats stats) {
        Map<Stat, Integer> all = new IdentityHashMap<>();
        for (Map.Entry<?, ?> e : ((PlayerStatsAccess) stats).blackbox$stats().entrySet()) all.put((Stat) e.getKey(), (Integer) e.getValue());
        return all;
    }

    /** Everything there is, when a world opens and when it closes. */
    static void list(String when) {
        sum();
        StringBuilder have = new StringBuilder(), lack = new StringBuilder(), rest = new StringBuilder();
        for (Object o : Achievements.ACHIEVEMENTS) {
            StringBuilder to = stats().hasAchievement((Achievement) o) ? have : lack;
            to.append(to.length() == 0 ? "" : ",").append(name((Stat) o).substring("achievement.".length()));
        }
        Map<String, Integer> sorted = new TreeMap<>();
        all(stats()).forEach((stat, value) -> sorted.merge(name(stat), value, Integer::sum));
        sorted.forEach((name, value) -> rest.append(rest.length() == 0 ? "" : ",").append(name).append('=').append(value));
        Causes.record(new Event(Level.INFO, "stat", "list", me()).with("when", when).with("have", have.length() == 0 ? "none" : have)
                .with("lack", lack.length() == 0 ? "none" : lack).with("stats", rest.length() == 0 ? "none" : rest));
    }

    // ---- achievements

    /** ClientPlayerEntity.increaseStat. The game refuses an achievement without the one before it and says nothing. */
    public static void asked(Stat stat, Runnable original) {
        if (!(stat instanceof Achievement) || !Blackbox.live()) {
            original.run();
            return;
        }
        Achievement a = (Achievement) stat;
        boolean had = stats().hasAchievement(a);
        long[] refused = REFUSED.get(a);
        if (!had && refused != null && Blackbox.recorder().tick() - refused[0] < SUM_EVERY) { // most likely it will be again
            original.run();
            if (stats().hasAchievement(a)) Blackbox.observe(() -> got = Causes.record(new Event(Level.INFO, "stat", "achievement.get", me()).with("what", bare(a))));
            else refused[1]++;
            return;
        }
        Causes.Open[] open = {null};
        if (!had) Blackbox.observe(() -> open[0] = Causes.open(new Event(Level.INFO, "stat", "achievement.get", me()).with("what", bare(a))));
        try {
            original.run();
        } finally {
            if (open[0] != null) Blackbox.observe(() -> {
                if (stats().hasAchievement(a)) got = Causes.close(open[0]);
                else {
                    Causes.drop(open[0]);
                    refused(a);
                }
            });
        }
    }

    private static String bare(Achievement a) {
        return name(a).substring("achievement.".length());
    }

    /** Some are asked for again in every tick, a long ride for example. */
    private static void refused(Achievement a) {
        long tick = Blackbox.recorder().tick();
        long[] last = REFUSED.computeIfAbsent(a, k -> new long[]{-SUM_EVERY, 0});
        if (tick - last[0] < SUM_EVERY) {
            last[1]++;
            return;
        }
        StringBuilder needs = new StringBuilder();
        for (Achievement p = a.parent; p != null && !stats().hasAchievement(p); p = p.parent)
            needs.append(needs.length() == 0 ? "" : ",").append(bare(p));
        Event e = new Event(Level.INFO, "stat", "achievement.blocked", me()).with("what", bare(a))
                .with("needs", needs.length() == 0 ? "a_mod_allows" : needs);
        if (last[1] > 0) e.with("before", last[1]);
        last[0] = tick;
        last[1] = 0;
        Causes.record(e);
    }

    /** AchievementToast.set and setTutorial. The game sets the hint anew in every tick until the inventory is opened. */
    public static void toast(Achievement a, boolean isHint) {
        if (a == null) return;
        hinted = Blackbox.live() ? Blackbox.recorder().tick() : 0;
        if (a == shown && hint && isHint) return;
        Blackbox.observe(() -> {
            if (shown != null) toastEnd("another");
            shown = a;
            hint = isHint;
            toastTick = Blackbox.recorder().tick();
            toast = Causes.record(new Event(Level.INFO, "stat", "toast", "game").with("what", bare(a)).with("kind", isHint ? "hint" : "got"));
        });
    }

    private static void toastEnd(String how) {
        Causes.record(new Event(Level.INFO, "stat", "toast_end", "game").with("what", bare(shown)).with("how", how)
                .with("ticks", Blackbox.recorder().tick() - toastTick).because(Link.Kind.LATER, toast).because(Link.Kind.LATER, hint ? got : 0));
        shown = null;
    }

    static void beginTick() {
        tellFiles();
        if (shown != null) {
            long since = ((ToastAccess) Blackbox.game().toast).blackbox$startTime();
            // a hint is set anew as long as it is true, then slides out; the game never calls it finished
            if (hint ? Blackbox.recorder().tick() - hinted > 2 : since == 0 || System.currentTimeMillis() - since > 3000) toastEnd("time");
        }
        if (++sumTicks >= SUM_EVERY) sum();
    }

    static void forget() {
        shown = null;
        REFUSED.clear();
    }

    // ---- the file: its name is the name of the player, so it is never told. Read and written on other threads.

    private record FileNote(boolean read, String which, int entries, String wrong, long nanos, boolean game) {
    }

    private static final Queue<FileNote> FILES = new ConcurrentLinkedQueue<>();
    private static final Pattern ENTRY = Pattern.compile("\\{\\s*\"\\d+\"\\s*:");
    private static final ThreadLocal<String> WRONG = new ThreadLocal<>();
    private static boolean savedBefore;

    /** What PlayerStats.deserialize made of the text. It forgives broken text silently and gives less than there was. */
    public static void understood(String text, Map<?, ?> result) {
        WRONG.set(result == null ? "checksum" : result.isEmpty() && (!text.contains("stats-change") || ENTRY.matcher(text).find()) ? "syntax" : null);
    }

    public static void file(boolean read, java.io.File file, Map<?, ?> stats, Throwable error, long start) {
        String name = file.getName(), wrong = error != null ? error.getClass().getSimpleName() : read ? WRONG.get() : null;
        WRONG.remove();
        if (read && stats == null && wrong == null) wrong = "unreadable";
        String which = (name.contains("_unsent.") ? "unsent" : "main") + (name.endsWith(".old") ? ".old" : name.endsWith(".tmp") ? ".tmp" : "");
        if (FILES.size() < 100) FILES.add(new FileNote(read, which, stats == null ? 0 : stats.size(), wrong, System.nanoTime() - start,
                Thread.currentThread() == Blackbox.gameThread()));
    }

    private static void tellFiles() {
        for (FileNote f; (f = FILES.poll()) != null; ) {
            // it is saved every five seconds: the first time is news, the rest is detail
            Level level = f.wrong != null ? Level.WARN : f.read || !savedBefore ? Level.INFO : Level.DEBUG;
            savedBefore |= !f.read;
            Event e = new Event(level, "stat", "file", "game").with("did", f.wrong != null ? "broken" : f.read ? "read" : "saved")
                    .with("which", f.which).with("entries", f.entries).with("ms", f.nanos / 1e6).with("thread", f.game ? "game" : "own");
            if (f.wrong != null) e.with("while", f.read ? "reading" : "saving").with("why", f.wrong);
            Causes.record(e);
        }
    }
}
