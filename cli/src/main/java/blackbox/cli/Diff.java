package blackbox.cli;

import blackbox.core.*;

import java.nio.file.*;
import java.util.*;

/**
 * bbx diff: where two runs of one scenario part, docs/adr/0040. Numbers are compared bit by bit, there is no tolerance: a
 * small difference is an answer too. What does not come out the same when one game does it twice is told apart.
 */
final class Diff {
    /** Of an entity, whatever both recorders write. */
    static final String[] ENTITY = {"x", "y", "z", "vx", "vy", "vz", "yaw", "pitch", "fall", "hp", "fire", "ground", "wet", "riding", "vehicle", "body", "hurt", "death"};
    private static final String[] HIT = {"cause", "by", "asked", "dealt", "hpBefore", "hp", "amount"};
    private static final int SHOWN = 12;
    /** How long a recording surely holds its DEBUG events: longer only if something made it save a moment on the way. */
    private static final int DETAIL_TICKS = 60 * 20;

    private Diff() {
    }

    /** One recording, on the clock of its scenario. */
    static final class Side {
        final String label;
        final Recording r;
        final Map<String, Object> scenario;
        /** Its tick is the tick of the scenario plus this. */
        final long shift, first, last;
        private final Seek seek;
        private final Map<Integer, String> names = new HashMap<>();
        private final Map<String, Integer> counts = new HashMap<>();
        private final Map<Long, List<Event>> events = new HashMap<>();
        final Map<Long, char[]> chunks = new HashMap<>();
        private final Map<Integer, Character> codes = new HashMap<>();
        private final Map<Character, String> words = new HashMap<>(Map.of((char) 0, "air"));
        /** What the last tick did to the world. */
        final Set<Long> fresh = new LinkedHashSet<>();
        final List<int[]> touched = new ArrayList<>();
        final Map<String, EntityTick> there = new TreeMap<>();

        Side(String label, Recording r) {
            this.label = label;
            this.r = r;
            Event head = null, step = null;
            for (Event e : r.events) {
                if (!e.category.equals("system")) continue;
                if (e.name.equals("scenario")) head = e;
                if (e.name.equals("step") && step == null) step = e;
            }
            if (head == null || step == null) throw new Main.Usage(label + " is not a run of a scenario, or its beginning is not in the recording: two games are only comparable when they were led the same way. See: bbx run");
            scenario = head.fields;
            scenario.putIfAbsent("world", "new");
            first = (Long) step.fields.get("at");
            shift = step.tick - first;
            last = r.lastTick() - shift;
            seek = Seek.toAsk(r);
            for (Event e : r.events) events.computeIfAbsent(e.tick, t -> new ArrayList<>()).add(e);
        }

        List<Event> events(long at) {
            return events.getOrDefault(at + shift, List.of());
        }

        PlayerTick player(long at) {
            return seek.at(at + shift).player();
        }

        SkyTick sky(long at) {
            return seek.at(at + shift).sky();
        }

        /** zombie/3: the third one that this recording has seen. Numbers of the game shift when a mod makes one more. */
        String name(String who) {
            int hash = who.indexOf('#');
            if (hash < 0) return who;
            String kind = who.substring(0, hash);
            if (kind.equals("player")) return kind;
            int id = Integer.parseInt(who.substring(hash + 1));
            return names.computeIfAbsent(id, i -> kind + "/" + counts.merge(kind, 1, Integer::sum));
        }

        /** The recording says itself that it lost rows of the player, of entities or changes of blocks then: the disk was too slow. */
        boolean lost(long at, String what) {
            long tick = at + shift;
            for (Event e : r.events) {
                if (e.name.equals("gap") && e.fields.get(what) instanceof Number n && n.longValue() > 0
                        && e.fields.get("from") instanceof Number from && e.fields.get("to") instanceof Number to && from.longValue() <= tick && tick <= to.longValue()) return true;
            }
            return false;
        }

        /** So far from the player and no further is looked at, in blocks; endless without --near. */
        double near = Double.POSITIVE_INFINITY;
        private PlayerTick me;

        boolean near(double x, double y, double z) {
            return near == Double.POSITIVE_INFINITY || me != null && Math.max(Math.abs(x - me.x), Math.max(Math.abs(y - me.feetY), Math.abs(z - me.z))) <= near;
        }

        /** Has to be asked for every tick in turn. Without entities nobody is met: one that only one side could meet would be followed by it alone. */
        void go(long at, boolean world, boolean entities, Map<String, Character> odd) {
            there.clear();
            PlayerTick now = player(at);
            if (now != null) me = now;
            List<EntityTick> all = new ArrayList<>();
            if (entities) for (Actor a : seek.at(at + shift).entities().there()) if (names.containsKey(a.now.id) || near(a.now.x, a.now.y, a.now.z)) all.add(a.now);
            all.sort(Comparator.comparingInt(e -> e.id));
            for (EntityTick e : all) there.put(name(e.who), e);
            fresh.clear();
            touched.clear();
            if (!world) return;
            Replay w = seek.world();
            w.tell(new Replay.Sink() {
                @Override
                public void chunk(int x, int z) {
                    char[] cells = new char[128 * 256];
                    int[][] sections = w.open(x, z);
                    for (int s = 0; s < 8; s++) if (sections[s] != null) for (int i = 0; i < 4096; i++) cells[s << 12 | i] = code(w, sections[s][i], odd);
                    chunks.put(key(x, z), cells);
                    fresh.add(key(x, z));
                }

                @Override
                public void gone(int x, int z) {
                    chunks.remove(key(x, z));
                }

                @Override
                public void block(int x, int y, int z, int cell) {
                    if (y > 127) return;
                    char[] cells = chunks.get(key(x >> 4, z >> 4));
                    if (cells == null) return;
                    cells[y << 8 | (z & 15) << 4 | x & 15] = code(w, cell, odd);
                    touched.add(new int[]{x, y, z});
                }
            });
        }

        /** The old number and the metadata; what has no old number gets one behind them. */
        private char code(Replay w, int cell, Map<String, Character> odd) {
            Character known = codes.get(cell);
            if (known != null) return known;
            int state = cell >> 4, meta = cell & 15;
            char code = 0;
            if (state > 0) {
                String name = state <= w.names().size() ? w.names().get(state - 1) : "?" + state;
                String number = name.substring(name.lastIndexOf(' ') + 1);
                if (number.matches("\\d+") && Integer.parseInt(number) < 256) code = (char) (Integer.parseInt(number) << 4 | meta);
                else code = odd.computeIfAbsent(name + ":" + meta, k -> (char) (4096 + odd.size()));
            }
            codes.put(cell, code);
            if (state > 0 && state <= w.names().size()) words.put(code, w.names().get(state - 1).replaceFirst("^minecraft:", "").replaceFirst(" .*", "") + (meta == 0 ? "" : ":" + meta));
            return code;
        }

        String word(char code) {
            return words.getOrDefault(code, "?" + (int) code);
        }
    }

    static long key(int x, int z) {
        return (long) x << 32 | z & 0xffffffffL;
    }

    /** One field that is not the same: where it began. */
    static final class Found {
        final String who, field;
        final long at;
        final Object a, b;
        long ticks;

        Found(String who, String field, long at, Object a, Object b) {
            this.who = who;
            this.field = field;
            this.at = at;
            this.a = a;
            this.b = b;
        }

        String kind() {
            return kind(who, field);
        }

        static String kind(String who, String field) {
            int slash = who.indexOf('/');
            return (slash < 0 ? who : who.substring(0, slash)) + "." + field;
        }

        String values(String left, String right) {
            String s = left + " " + show(a) + ", " + right + " " + show(b);
            if (a instanceof Number x && b instanceof Number y && !(a instanceof Boolean)) {
                double d = y.doubleValue() - x.doubleValue();
                if (d != 0) s += ", difference " + (d == Math.rint(d) && Math.abs(d) < 1e15 ? Long.toString((long) d) : String.format(Locale.ROOT, "%.3g", d));
            }
            return s;
        }

        private static String show(Object v) {
            return v == null ? "nothing" : v instanceof Double d && d == Math.rint(d) && Math.abs(d) < 1e15 ? Long.toString(d.longValue()) : v.toString();
        }
    }

    static final class Result {
        final Side a, b;
        /** By kind and field, in the order in which they began. */
        final Map<String, Found> found = new LinkedHashMap<>();
        /** Everything that differs in the first tick in which anything does. */
        final List<Found> first = new ArrayList<>();
        long from, to;
        final Set<Long> known = new HashSet<>();
        int commonChunks, unlikeChunks;
        long blocksAtStart;
        /** Each of those chunks: x, z, how many of its blocks differ without water and lava, how many with, the first of the former. */
        final List<Object> unlikeAt = new ArrayList<>();
        String firstBlock;
        /** The land as both have it in the end, only chunks that have all their neighbours, so that nothing more grows into them. */
        int landChunks, landFlows;
        /** Those of them that differ in more than water and lava: x, z, how many blocks, how many with water and lava, the first. */
        final List<List<Object>> landUnlike = new ArrayList<>();
        /** stone, air: how many blocks are the one here and the other there. */
        final Map<String, Integer> unlike = new HashMap<>();
        long rows;

        Result(Side a, Side b) {
            this.a = a;
            this.b = b;
        }

        void differs(String who, String field, long at, Object x, Object y) {
            if (first.isEmpty() || first.get(0).at == at) first.add(new Found(who, field, at, x, y));
            found.computeIfAbsent(Found.kind(who, field), k -> new Found(who, field, at, x, y)).ticks++;
        }
    }

    static boolean same(Object a, Object b) {
        return Objects.equals(a, b); // Double and Float compare their bits
    }

    private static final Map<String, java.lang.reflect.Field> FIELDS = new HashMap<>();

    static Object value(EntityTick e, String field, Side side) {
        if (field.equals("vehicle")) return e.vehicle < 0 ? "none" : side.names.getOrDefault(e.vehicle, "player");
        try {
            java.lang.reflect.Field f = FIELDS.computeIfAbsent(field, k -> {
                try {
                    return EntityTick.class.getField(k);
                } catch (NoSuchFieldException x) {
                    throw new IllegalStateException(x);
                }
            });
            return f.get(e);
        } catch (IllegalAccessException x) {
            throw new IllegalStateException(x);
        }
    }

    static Result compare(Side a, Side b) {
        for (String what : List.of("name", "seed", "world")) {
            if (!Objects.equals(a.scenario.get(what), b.scenario.get(what))) {
                throw new Main.Usage("not comparable: " + (what.equals("name") ? "scenario" : what) + " " + a.scenario.get(what) + " in " + a.label + ", " + b.scenario.get(what) + " in " + b.label);
            }
        }
        Result out = new Result(a, b);
        Map<String, Character> odd = new HashMap<>();
        out.from = Math.min(a.first, b.first);
        out.to = Math.min(a.last, b.last);
        for (long at = out.from; at <= out.to; at++) {
            boolean entities = !a.lost(at, "entities") && !b.lost(at, "entities");
            a.go(at, true, entities, odd);
            b.go(at, true, entities, odd);
            events(out, at);
            if (!a.lost(at, "ticks") && !b.lost(at, "ticks")) player(out, at);
            sky(out, at);
            if (entities) entities(out, at);
            blocks(out, at);
        }
        if (a.last != b.last) {
            boolean shorter = a.last < b.last;
            out.differs("recording", "end", out.to + 1, shorter ? "ends here" : "goes on", shorter ? "goes on" : "ends here");
        }
        land(out);
        return out;
    }

    /** Damage and the steps themselves; other events are not written by both sides. */
    private static void events(Result out, long at) {
        for (String kind : List.of("system.step", "damage.hit", "damage.rejected", "damage.heal", "damage.death")) {
            if (kind.equals("damage.rejected") && at <= out.to - DETAIL_TICKS) continue; // DEBUG: one side may no longer have it
            List<String> x = told(out.a, at, kind), y = told(out.b, at, kind);
            for (int i = 0; i < Math.max(x.size(), y.size()); i++) {
                String p = i < x.size() ? x.get(i) : null, q = i < y.size() ? y.get(i) : null;
                if (!Objects.equals(p, q)) out.differs(kind.startsWith("system") ? "scenario" : "damage", kind.substring(kind.indexOf('.') + 1), at, p, q);
            }
        }
    }

    private static List<String> told(Side s, long at, String kind) {
        List<String> all = new ArrayList<>();
        for (Event e : s.events(at)) {
            if (!(e.category + "." + e.name).equals(kind)) continue;
            StringBuilder t = new StringBuilder(s.name(e.who));
            for (String f : kind.startsWith("system") ? new String[]{"what"} : HIT) {
                Object v = e.fields.get(f);
                if (v != null) t.append(' ').append(f).append('=').append(f.equals("by") ? s.name(v.toString()) : Event.show(v));
            }
            all.add(t.toString());
        }
        return all;
    }

    private static void player(Result out, long at) {
        PlayerTick p = out.a.player(at), q = out.b.player(at);
        if (p == null || q == null) {
            if (p != q) out.differs("player", "row", at, p == null ? "lost" : "there", q == null ? "lost" : "there");
            return;
        }
        out.rows++;
        for (String f : PlayerTick.FIELDS) if (!f.equals("frame") && !same(p.get(f), q.get(f))) out.differs("player", f, at, p.get(f), q.get(f));
    }

    private static void sky(Result out, long at) {
        SkyTick p = out.a.sky(at), q = out.b.sky(at);
        if (p == null || q == null) return;
        Object[][] all = {{"time", p.time, q.time}, {"rain", p.rain, q.rain}, {"thunder", p.thunder, q.thunder}, {"darkness", p.darkness, q.darkness}, {"flash", p.flash, q.flash}, {"difficulty", p.difficulty, q.difficulty}};
        for (Object[] f : all) if (!same(f[1], f[2])) out.differs("sky", (String) f[0], at, f[1], f[2]);
    }

    private static void entities(Result out, long at) {
        Set<String> all = new TreeSet<>(out.a.there.keySet());
        all.addAll(out.b.there.keySet());
        for (String who : all) {
            EntityTick p = out.a.there.get(who), q = out.b.there.get(who);
            if (p == null || q == null) {
                out.differs(who, "there", at, p == null ? "no" : "yes", q == null ? "no" : "yes");
                continue;
            }
            out.rows++;
            if (p.mask(q) == 0) continue;
            for (String f : ENTITY) {
                Object x = value(p, f, out.a), y = value(q, f, out.b);
                if (!same(x, y)) out.differs(who, f, at, x, y);
            }
        }
    }

    /** Water and lava, 8 to 11: they flow on while the chunk waits for its copy. */
    private static boolean fluid(char code) {
        return code >> 4 >= 8 && code >> 4 <= 11;
    }

    /** Of one chunk: x, z, how many blocks differ without water and lava, how many with, the first of the former. */
    private static List<Object> unlike(Side a, Side b, long key, char[] x, char[] y) {
        int flows = 0, stands = 0;
        String one = "";
        for (int i = 0; i < x.length; i++) {
            if (x[i] == y[i]) continue;
            if (fluid(x[i]) || fluid(y[i])) flows++;
            else if (stands++ == 0) one = "(" + ((int) (key >> 32) << 4 | i & 15) + "," + (i >> 8) + "," + ((int) key << 4 | i >> 4 & 15) + ") " + a.word(x[i]) + "/" + b.word(y[i]);
        }
        return List.of((int) (key >> 32), (int) key, stands, flows, one);
    }

    private static void land(Result out) {
        for (long key : new TreeSet<>(out.known)) {
            boolean whole = true;
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
                long k = key((int) (key >> 32) + i, (int) key + j);
                whole &= out.a.chunks.containsKey(k) && out.b.chunks.containsKey(k);
            }
            if (!whole) continue;
            out.landChunks++;
            char[] x = out.a.chunks.get(key), y = out.b.chunks.get(key);
            if (Arrays.equals(x, y)) continue;
            List<Object> unlike = unlike(out.a, out.b, key, x, y);
            if ((Integer) unlike.get(2) == 0) out.landFlows++;
            else out.landUnlike.add(unlike);
        }
    }

    /** Land that is other than it was in the first game when both first knew it, water and lava aside: the first such block. */
    private static void land(Result out, long at, long key, char[] x, char[] y) {
        for (int i = 0; i < x.length; i++) {
            if (x[i] == y[i] || fluid(x[i]) || fluid(y[i])) continue;
            int bx = (int) (key >> 32) << 4 | i & 15, by = i >> 8, bz = (int) key << 4 | i >> 4 & 15;
            if (!out.a.near(bx, by, bz) && !out.b.near(bx, by, bz)) continue;
            String place = " at (" + bx + "," + by + "," + bz + ")";
            out.differs("chunk/" + (int) (key >> 32) + "," + (int) key, "land", at, out.a.word(x[i]) + place, out.b.word(y[i]) + place);
            return;
        }
    }

    private static void blocks(Result out, long at) {
        Side a = out.a, b = out.b;
        Set<Long> fresh = new LinkedHashSet<>(a.fresh);
        fresh.addAll(b.fresh);
        for (long key : fresh) {
            char[] x = a.chunks.get(key), y = b.chunks.get(key);
            if (x == null || y == null || !out.known.add(key)) continue;
            out.commonChunks++;
            if (Arrays.equals(x, y)) continue;
            out.unlikeChunks++;
            out.unlikeAt.add(unlike(a, b, key, x, y));
            land(out, at, key, x, y);
            for (int i = 0; i < x.length; i++) {
                if (x[i] == y[i]) continue;
                out.blocksAtStart++;
                out.unlike.merge(a.word(x[i]).replaceFirst(":.*", "") + "/" + b.word(y[i]).replaceFirst(":.*", ""), 1, Integer::sum);
                if (out.firstBlock != null) continue;
                int bx = (int) (key >> 32) << 4 | i & 15, by = i >> 8, bz = (int) key << 4 | i >> 4 & 15;
                out.firstBlock = "(" + bx + "," + by + "," + bz + ") is " + a.word(x[i]) + " in " + a.label + ", " + b.word(y[i]) + " in " + b.label;
            }
        }
        Set<List<Integer>> places = new LinkedHashSet<>();
        for (Side s : List.of(a, b)) for (int[] p : s.touched) places.add(List.of(p[0], p[1], p[2]));
        for (List<Integer> p : places) {
            int x = p.get(0), y = p.get(1), z = p.get(2);
            long key = key(x >> 4, z >> 4);
            char[] m = a.chunks.get(key), n = b.chunks.get(key);
            if (m == null || n == null || fresh.contains(key) || !a.near(x, y, z) && !b.near(x, y, z)) continue;
            int i = y << 8 | (z & 15) << 4 | x & 15;
            if (m[i] != n[i]) out.differs("block", "stands", at, a.word(m[i]) + " at (" + x + "," + y + "," + z + ")", b.word(n[i]) + " at (" + x + "," + y + "," + z + ")");
        }
    }

    // ---- the command

    /** A recording, or the folder of a run: then the moment that was saved at its end. */
    static Side open(String label, String path, double near) throws Exception {
        Path p = Path.of(path);
        if (Files.isDirectory(p.resolve("blackbox")) || Files.isDirectory(p.resolve("moments"))) {
            p = Main.ending(p);
            if (p == null) throw new Main.Usage("the run in " + path + " did not come to its end: no moment 'end' in it");
        }
        if (!Files.exists(p)) throw new Main.Usage("no such recording: " + path);
        Side s = new Side(label, Main.read(p));
        s.near = near;
        return s;
    }

    static String label(String path) {
        Path p = Path.of(path).toAbsolutePath().normalize();
        return p.getFileName().toString().replaceFirst("\\.bbx$", "");
    }

    /**
     * One pair. Real is what nobody can explain; intended has its row in docs/expected.tsv; later began after something intended
     * and may have come of it, so it says nothing; idle are the rows that did not come true; noise is what one of the two does not
     * even repeat with itself.
     */
    record Judged(Result r, List<Found> real, Map<Found, Intended.Row> intended, List<Found> later, List<Intended.Row> idle, List<Found> noise, boolean twice) {
        boolean same() {
            return real.isEmpty() && later.isEmpty();
        }
    }

    private static Map<String, Found> own(String[] twins, double near) throws Exception {
        Map<String, Found> own = new HashMap<>();
        for (int i = 1; i < twins.length; i++) {
            compare(open(label(twins[0]), twins[0], near), open(label(twins[i]), twins[i], near)).found.forEach((k, f) -> own.merge(k, f, (x, y) -> x.at <= y.at ? x : y));
        }
        return own;
    }

    static Judged judge(String left, String right, double near, Intended expected) throws Exception {
        String[] a = left.split("\\+"), b = right.split("\\+");
        Map<String, Found> own = own(a, near);
        own(b, near).forEach((k, f) -> own.merge(k, f, (x, y) -> x.at <= y.at ? x : y));
        Result r = compare(open(label(a[0]), a[0], near), open(label(b[0]), b[0], near));
        List<Found> real = new ArrayList<>(), noise = new ArrayList<>();
        for (Found f : r.found.values()) (own.containsKey(f.kind()) && own.get(f.kind()).at <= f.at ? noise : real).add(f);
        List<Intended.Row> rows = expected.of(r.a, r.b), idle = new ArrayList<>(rows);
        Map<Found, Intended.Row> intended = new LinkedHashMap<>();
        for (Found f : real) {
            Intended.Row row = Intended.match(rows, f);
            if (row != null) intended.put(f, row);
        }
        idle.removeAll(intended.values());
        real.removeAll(intended.keySet());
        long since = intended.keySet().stream().mapToLong(f -> f.at).min().orElse(Long.MAX_VALUE);
        List<Found> later = new ArrayList<>(real.stream().filter(f -> f.at >= since).toList());
        real.removeAll(later);
        return new Judged(r, real, intended, later, idle, noise, a.length > 1 && b.length > 1);
    }

    static int show(List<String> files, Map<String, String> opt, Page page, boolean json) throws Exception {
        if (files.size() < 2 || files.size() > 3) throw new Main.Usage("diff needs two recordings of one scenario, or folders of runs; with three the first is the plain game. FILE+FILE is one game twice: what is not the same there is not a difference between games");
        double near = opt.containsKey("near") ? Main.number(opt, "near", 0) : Double.POSITIVE_INFINITY;
        Intended expected = Intended.read(opt.get("expected"));
        Judged one = judge(files.get(0), files.get(1), near, expected), two = files.size() == 3 ? judge(files.get(0), files.get(2), near, expected) : null;
        boolean same = one.same() && (two == null || two.same());
        if (json) {
            Main.out.println(Json.write(two == null ? map(one) : List.of(map(one), map(two))));
            return same ? 0 : 3;
        }
        if (two == null) tell(one, page);
        else levels(one, two, page);
        return same ? 0 : 3;
    }

    /** Three games: does it already part with the loader and StationAPI, or only with the mods on top? */
    private static void levels(Judged base, Judged pack, Page page) {
        String a = base.r.a.label, b = base.r.b.label, c = pack.r.b.label;
        page.row("scenario " + base.r.a.scenario.get("name") + ": " + a + " against " + b + " and " + c);
        for (Judged j : List.of(base, pack)) for (Side s : List.of(j.r.a, j.r.b)) if (s != pack.r.a) {
            s.r.problems.forEach(p -> page.row("NOTE: " + s.label + ": " + p));
            lost(s, page);
        }
        page.row("");
        if (base.same() && pack.same()) page.row((base.intended.isEmpty() && pack.intended.isEmpty() ? "ALL THREE THE SAME, bit by bit" : "NOTHING BUT WHAT IS INTENDED")
                + (base.noise.isEmpty() && pack.noise.isEmpty() ? "" : "; but see what does not repeat"));
        Map<String, Found[]> all = new LinkedHashMap<>();
        for (Found f : base.real) all.computeIfAbsent(f.kind(), k -> new Found[2])[0] = f;
        for (Found f : pack.real) all.computeIfAbsent(f.kind(), k -> new Found[2])[1] = f;
        List<Map.Entry<String, Found[]>> rows = new ArrayList<>(all.entrySet());
        rows.sort(Comparator.comparingLong(e -> Math.min(e.getValue()[0] == null ? Long.MAX_VALUE : e.getValue()[0].at, e.getValue()[1] == null ? Long.MAX_VALUE : e.getValue()[1].at)));
        for (Map.Entry<String, Found[]> e : rows) {
            Found x = e.getValue()[0], y = e.getValue()[1];
            if (x != null) page.row("  t=" + x.at + " " + e.getKey() + ", already in " + b + ": " + x.values(a, b) + (y == null ? "; NOT in " + c : y.at == x.at && same(x.b, y.b) ? "; the same in " + c : "; in " + c + " t=" + y.at + ": " + y.values(a, c)));
            else page.row("  t=" + y.at + " " + e.getKey() + ", only in " + c + ": " + y.values(a, c));
        }
        for (Judged j : List.of(base, pack)) intended(j, page);
        for (Judged j : List.of(base, pack)) {
            if (!j.noise.isEmpty()) page.row("not repeatable, so not judged, in " + j.r.b.label + ": " + String.join(" ", j.noise.stream().map(Found::kind).toList()));
        }
        for (Judged j : List.of(base, pack)) {
            page.row(chunks(j.r));
            land(j.r, page);
        }
    }

    private static Map<String, Object> map(Judged j) {
        return Main.ordered("scenario", j.r.a.scenario.get("name"), "a", j.r.a.label, "b", j.r.b.label, "from", j.r.from, "to", j.r.to, "same", j.same(),
                "first", j.r.first.stream().map(Diff::map).toList(), "differs", j.real.stream().map(Diff::map).toList(),
                "intended", j.intended.entrySet().stream().map(e -> { Map<String, Object> m = map(e.getKey()); m.put("mod", e.getValue().mod); m.put("why", e.getValue().why); return m; }).toList(),
                "afterIntended", j.later.stream().map(Diff::map).toList(), "expectedInVain", j.idle.stream().map(Object::toString).toList(), "notRepeatable", j.noise.stream().map(Diff::map).toList(),
                "chunks", j.r.commonChunks, "chunksUnlike", j.r.unlikeChunks, "firstBlock", j.r.firstBlock, "chunksUnlikeAt", j.r.unlikeAt,
                "land", j.r.landChunks, "landOnlyFluidsUnlike", j.r.landFlows, "landUnlikeAt", j.r.landUnlike);
    }

    private static String chunks(Result r) {
        return r.commonChunks == 0 ? "no chunk is known in both" : "chunks of " + r.a.label + " and " + r.b.label + " as each was first known in both: " + (r.commonChunks - r.unlikeChunks) + " of " + r.commonChunks + " the same block by block"
                + (r.unlikeChunks == 0 ? "" : ", " + r.blocksAtStart + " blocks differ in the others: " + String.join(", ", r.unlike.entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(6).map(e -> e.getValue() + " " + e.getKey()).toList()) + "; the first: " + r.firstBlock);
    }

    /** The same land? By chunks, as it was in the end. */
    private static void land(Result r, Page page) {
        if (r.landChunks == 0) return;
        page.row("in the end, chunks with all their neighbours: " + r.landChunks + ", " + (r.landChunks - r.landFlows - r.landUnlike.size()) + " the same block by block, " + r.landFlows + " differ only in water and lava, " + r.landUnlike.size() + " in other blocks" + (r.landUnlike.isEmpty() ? "" : ":"));
        r.landUnlike.sort(Comparator.comparingInt(c -> -(Integer) c.get(2)));
        for (List<Object> c : r.landUnlike.subList(0, Math.min(SHOWN, r.landUnlike.size()))) page.row("  chunk " + c.get(0) + "," + c.get(1) + ": " + c.get(2) + " blocks, the first at " + c.get(4) + " (" + r.a.label + "/" + r.b.label + ")");
        if (r.landUnlike.size() > SHOWN) page.row("  and " + (r.landUnlike.size() - SHOWN) + " more, --json has them all");
    }

    private static Map<String, Object> map(Found f) {
        return Main.ordered("who", f.who, "field", f.field, "at", f.at, "a", f.a, "b", f.b, "ticks", f.ticks);
    }

    /** What is meant to be, and what can no longer be told because of it. */
    private static void intended(Judged j, Page page) {
        String a = j.r.a.label, b = j.r.b.label;
        if (!j.intended.isEmpty()) {
            page.row("");
            page.row("as intended in " + b + ", docs/expected.tsv:");
            j.intended.forEach((f, row) -> page.row("  t=" + f.at + " " + f.kind() + ": " + f.values(a, b) + ". " + row.mod + ": " + row.why));
        }
        if (!j.later.isEmpty()) {
            page.row("");
            page.row("began after that, so it may have come of it and cannot be judged; to know, divide the scenario:");
            for (Found f : j.later) page.row("  t=" + f.at + " " + f.kind() + " (" + f.who + "): " + f.values(a, b) + "; " + f.ticks + " times");
        }
        if (!j.idle.isEmpty()) {
            page.row("");
            page.row("expected in " + b + ", but it did not happen; either the mod has changed or the row is wrong:");
            for (Intended.Row row : j.idle) page.row("  " + row);
        }
    }

    private static void lost(Side s, Page page) {
        for (Event e : s.r.events) if (e.name.equals("gap")) page.row("NOTE: " + s.label + ": " + Main.gap(e) + "; what is lost is not compared there");
    }

    /** What a move decides about the player. */
    private static final Set<String> MOVED = Set.of("x", "y", "z", "feetY", "vx", "vy", "vz", "fall", "ground", "hitWall");

    /** What stood in the way of the player on each side, and the boxes that only one of them had. Both write them only when they change. */
    static List<String> obstacles(Result r, long at) {
        List<String> rows = new ArrayList<>();
        List<Set<String>> boxes = new ArrayList<>();
        for (Side s : List.of(r.a, r.b)) {
            String by = null, around = null;
            for (Event e : s.r.events) {
                if (e.tick > at + s.shift || !e.category.equals("move") || !e.who.startsWith("player")) continue;
                if (e.name.equals("step")) by = e.fields.get("by") + (e.tick == at + s.shift ? "" : ", the same since t=" + (e.tick - s.shift));
                if (e.name.equals("boxes")) around = String.valueOf(e.fields.get("boxes"));
            }
            if (by == null || around == null) return List.of();
            rows.add("the player was stopped in " + s.label + " by " + by);
            boxes.add(new LinkedHashSet<>(List.of(around.split(" "))));
        }
        for (int i = 0; i < 2; i++) {
            Set<String> only = new LinkedHashSet<>(boxes.get(i));
            only.removeAll(boxes.get(1 - i));
            if (!only.isEmpty() && !only.equals(Set.of("none"))) rows.add("boxes around him only in " + (i == 0 ? r.a : r.b).label + ": " + String.join(" ", only.stream().limit(SHOWN).toList()));
        }
        return rows;
    }

    private static void tell(Judged j, Page page) {
        Result r = j.r;
        List<Found> real = j.real, noise = j.noise;
        String a = r.a.label, b = r.b.label;
        page.row("scenario " + r.a.scenario.get("name") + ", seed " + r.a.scenario.get("seed") + ", ticks " + r.from + ".." + r.to + " of it; tick t of the scenario is t+" + r.a.shift + " in " + a + " and t+" + r.b.shift + " in " + b);
        if (!Objects.equals(r.a.scenario.get("print"), r.b.scenario.get("print"))) page.row("NOTE: the file of the scenario was not the same for both");
        for (Side s : List.of(r.a, r.b)) {
            if (!Boolean.TRUE.equals(s.scenario.get("inStep"))) page.row("NOTE: chance and time were not led in " + s.label);
            s.r.problems.forEach(p -> page.row("NOTE: " + s.label + ": " + p));
        }
        for (Side s : List.of(r.a, r.b)) lost(s, page);
        page.row("");
        if (real.isEmpty() && !j.intended.isEmpty()) page.row(j.later.isEmpty() ? "NOTHING BUT WHAT IS INTENDED" : "NO UNEXPECTED DIFFERENCE before the intended one; after it nothing is certain");
        else if (real.isEmpty()) page.row("THE SAME, bit by bit: " + r.rows + " rows of the player and of entities, damage, hour, weather, every changed block" + (noise.isEmpty() ? "" : "; but see what does not repeat"));
        else {
            long at = real.get(0).at;
            List<Found> now = r.first.stream().filter(f -> f.at == at && real.stream().anyMatch(x -> x.kind().equals(f.kind()))).toList();
            if (now.isEmpty()) now = real.stream().filter(f -> f.at == at).toList();
            page.row("FIRST DIFFERENCE at tick " + at + " of the scenario (" + a + " t=" + (at + r.a.shift) + ", " + b + " t=" + (at + r.b.shift) + ")");
            for (Found f : now.subList(0, Math.min(SHOWN, now.size()))) page.row("  " + f.who + "." + f.field + ": " + f.values(a, b));
            if (now.size() > SHOWN) page.row("  and " + (now.size() - SHOWN) + " more in this tick");
            for (Side s : List.of(r.a, r.b)) {
                List<Event> marked = s.events(at).stream().filter(e -> e.fields.get("mods") instanceof String m && !m.equals("none") && e.who.startsWith("player")).toList();
                for (Event e : marked.subList(0, Math.min(3, marked.size()))) page.row("  mods had a hand in it there: " + Graph.brief(e));
            }
            if (now.stream().anyMatch(f -> f.who.equals("player") && MOVED.contains(f.field))) for (String row : obstacles(r, at)) page.row("  " + row);
            page.row("");
            page.row("all that differs, by its first tick:");
            for (Found f : real) page.row("  t=" + f.at + " " + f.kind() + " (" + f.who + "): " + f.values(a, b) + "; " + f.ticks + " times");
        }
        intended(j, page);
        if (!noise.isEmpty()) {
            page.row("");
            page.row("does not come out the same when one game does it twice, so it says nothing about the two:");
            for (Found f : noise) page.row("  t=" + f.at + " " + f.kind() + ": " + f.values(a, b));
        }
        page.row("");
        page.row(chunks(r));
        land(r, page);
        page.row("not compared: light, what is in chests, frames, how a mob looks (swing, fuse, age, look), events other than damage, refused damage older than the last minute"
                + (j.twice ? "" : ". Neither was it seen whether each game repeats itself: give FILE+FILE for that"));
    }
}
