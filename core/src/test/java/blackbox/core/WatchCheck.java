package blackbox.core;

import java.nio.file.Path;
import java.util.*;

/**
 * Not a test of its own: goes through real recordings. What a watcher was told on the way from the beginning, tick after
 * tick, has to be what he is told when he jumps.
 *
 * java -cp core/build/classes/java/main:core/build/classes/java/test blackbox.core.WatchCheck JUMPS FILE...   whole recordings against {@link Reel}; with -Dalone=yes the reel against itself
 */
public final class WatchCheck {
    /** Keeps the world as the viewer does, only from what it is told. */
    static final class Eyes implements Replay.Sink {
        final Replay replay;
        final Map<Long, int[][]> blocks = new HashMap<>();
        final Map<Long, Map<Integer, byte[]>> lights = new HashMap<>();
        final Map<Long, String> tiles = new HashMap<>();
        final Map<Long, Integer> hashes = new HashMap<>();
        Integer dimension;

        Eyes(Replay replay) {
            this.replay = replay;
        }

        @Override
        public void chunk(int x, int z) {
            long key = Blocks.key(x, z);
            int[][] cells = new int[16][], from = replay.open(x, z);
            for (int i = 0; i < 16; i++) cells[i] = from[i] == null ? null : from[i].clone();
            blocks.put(key, cells);
            Map<Integer, byte[]> l = new TreeMap<>();
            if (replay.lit(x, z)) for (int slot = -2; slot < 34; slot++) {
                byte[] b = replay.light(x, slot >> 1, z, (slot & 1) != 0);
                if (b != null) l.put(slot, b);
            }
            lights.put(key, l);
            hashes.remove(key);
        }

        @Override
        public void gone(int x, int z) {
            if (blocks.remove(Blocks.key(x, z)) == null) throw new IllegalStateException("gone twice");
            lights.remove(Blocks.key(x, z));
            hashes.remove(Blocks.key(x, z));
        }

        @Override
        public void block(int x, int y, int z, int cell) {
            int[][] c = blocks.get(Blocks.key(x >> 4, z >> 4));
            if (c[y >> 4] == null) c[y >> 4] = new int[4096];
            c[y >> 4][(y & 15) << 8 | (z & 15) << 4 | x & 15] = cell;
            hashes.remove(Blocks.key(x >> 4, z >> 4));
        }

        @Override
        public void light(int x, int y, int z, boolean sky) {
            byte[] now = replay.light(x, y, z, sky);
            Map<Integer, byte[]> l = lights.get(Blocks.key(x, z));
            if (now == null) l.remove(y * 2 + (sky ? 1 : 0));
            else l.put(y * 2 + (sky ? 1 : 0), now);
            hashes.remove(Blocks.key(x, z));
        }

        @Override
        public void content(int x, int y, int z, BlockContent now) {
            if (now == null) tiles.remove(Tile.key(x, y, z));
            else tiles.put(Tile.key(x, y, z), now.type + now.holds + now.nbt);
        }

        final List<long[]> later = new ArrayList<>();
        boolean lazy;

        @Override
        public boolean later(int x, int z) {
            if (lazy) later.add(new long[]{x, z});
            return lazy;
        }

        void look() {
            if (!Objects.equals(dimension, replay.dimension())) {
                replay.forget();
                blocks.clear();
                lights.clear();
                tiles.clear();
                hashes.clear();
                dimension = replay.dimension();
            }
            later.clear();
            replay.tell(this);
            Collections.shuffle(later, new Random(later.size()));
            for (long[] c : later) if (blocks.containsKey(Blocks.key((int) c[0], (int) c[1]))) replay.compare((int) c[0], (int) c[1], this);
        }

        /** Of the light and the blocks apart, for it is good to know which. */
        long[] hash() {
            long b = 0, l = 0, t = 0;
            for (Map.Entry<Long, int[][]> e : blocks.entrySet()) {
                Integer h = hashes.get(e.getKey());
                if (h == null) {
                    h = 1;
                    for (int[] s : e.getValue()) h = h * 31 + (s == null || Arrays.stream(s).allMatch(c -> c == 0) ? 0 : Arrays.hashCode(s));
                    for (Map.Entry<Integer, byte[]> x : lights.get(e.getKey()).entrySet()) h = h * 31 + x.getKey() * 7 + Arrays.hashCode(x.getValue());
                    hashes.put(e.getKey(), h);
                }
                b += (e.getKey() * 0x9E3779B97F4A7C15L ^ h) * 0xC2B2AE3D27D4EB4FL;
                l += lights.get(e.getKey()).size();
            }
            for (Map.Entry<Long, String> e : tiles.entrySet()) t += (e.getKey() * 0x9E3779B97F4A7C15L ^ e.getValue().hashCode()) * 0xC2B2AE3D27D4EB4FL;
            return new long[]{b, l, t, blocks.size()};
        }
    }

    static long people(Crowd crowd) {
        long sum = 0;
        for (Actor a : crowd.there()) {
            EntityTick n = a.now, w = a.was;
            sum += (Objects.hash(a.who, a.age, a.legs, a.legsWas, a.step, a.wave, a.waveWas, a.spread, a.spreadWas, a.side, n.x, n.y, n.z, n.yaw, n.pitch, n.hp, n.look, w.x, w.y, w.z, w.tick, n.tick) * 0x9E3779B97F4A7C15L) ^ a.id;
        }
        return sum;
    }

    static String at(Seek seek, Eyes eyes, long tick) {
        seek.at(tick).world();
        eyes.look();
        SkyTick sky = seek.sky();
        return Arrays.toString(eyes.hash()) + " people " + seek.entities().there().size() + " " + people(seek.entities()) + " " + seek.world().dimension() + " " + seek.world().seed()
                + " " + (sky == null ? null : sky.time + "/" + sky.rain + "/" + sky.flash);
    }

    /** @param every how far the one that comes from the beginning goes at once */
    static int check(String name, Seek plain, Seek jumping, long first, long last, int jumps, int every) {
        Random dice = new Random(3);
        TreeSet<Long> ticks = new TreeSet<>(List.of(first, last));
        for (int i = 0; i < jumps / 2; i++) ticks.add(first + (long) (dice.nextDouble() * (last - first + 1)));
        Map<Long, String> real = new HashMap<>();
        Eyes eyes = new Eyes(plain.world());
        for (long t = first; t <= last; t++) {
            if (ticks.contains(t)) real.put(t, at(plain, eyes, t));
            else if (t % every == 0) {
                plain.at(t).world();
                if (every < 50) eyes.look();
                else plain.entities();
            }
        }
        List<Long> order = new ArrayList<>(ticks);
        Collections.shuffle(order, dice);
        int wrong = 0;
        Eyes other = new Eyes(jumping.world());
        other.lazy = true;
        for (long t : order) for (int step = 0; step < 2; step++) {
            if (step == 1) at(jumping, other, Math.max(first, t - dice.nextInt(30))); // a few steps back, and there again
            String is = at(jumping, other, t);
            if (!is.equals(real.get(t)) && wrong++ < 5) System.out.println("  tick " + t + "\n    is     " + is + "\n    was    " + real.get(t));
        }
        System.out.println((wrong == 0 ? "ok     " : "WRONG  ") + name + ": ticks " + first + ".." + last + ", " + order.size() * 2 + " jumps, " + wrong + " other");
        return wrong;
    }

    private static String told(List<BlockChange> all) {
        StringBuilder s = new StringBuilder();
        for (BlockChange c : all) s.append(c.x).append(',').append(c.y).append(',').append(c.z).append(c.was).append(c.now).append(c.how).append(c.event).append(' ');
        return s.toString();
    }

    /** How long somebody who watches waits. */
    private static void pace(Seek seek, Recording of, Reel reel) {
        Replay.Sink nobody = new Replay.Sink() {
            @Override
            public void chunk(int x, int z) {
            }

            @Override
            public void gone(int x, int z) {
            }

            @Override
            public boolean later(int x, int z) {
                return true;
            }

            @Override
            public void block(int x, int y, int z, int cell) {
            }
        };
        long first = of.firstTick(), last = of.lastTick(), most = 0;
        Random dice = new Random(9);
        long[] tick = {first};
        String[] names = {"jumps", "steps back", "steps on"};
        for (int kind = 0; kind < 3; kind++) {
            int n = kind == 0 ? 200 : 3000;
            double[] took = new double[n];
            for (int i = 0; i < n; i++) {
                tick[0] = kind == 0 ? first + (long) (dice.nextDouble() * (last - first + 1)) : Math.max(first, Math.min(last, tick[0] + (kind == 1 ? -1 : 1)));
                long clock = System.nanoTime();
                seek.at(tick[0]).world().tell(nobody);
                seek.entities();
                took[i] = (System.nanoTime() - clock) / 1e6;
                most = Math.max(most, Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory());
            }
            Arrays.sort(took);
            System.out.printf(Locale.ROOT, "  %s: usual %.1f ms, 95%% %.1f, worst %.1f%n", names[kind], took[n / 2], took[n * 95 / 100], took[n - 1]);
        }
        for (int i = 0; i < 3; i++) System.gc();
        if (reel != null) System.out.println("  after that " + (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory() >> 20) + " MB, " + (reel.inMemory() >> 20) + " of them of the file");
    }

    public static void main(String[] args) throws Exception {
        int wrong = 0;
        for (String f : Arrays.asList(args).subList(1, args.length)) {
            boolean alone = System.getProperty("alone") != null;
            long clock = System.nanoTime();
            Reel reel = Reel.open(Path.of(f), new Reel.Progress());
            double opened = (System.nanoTime() - clock) / 1e9;
            Recording b = reel.recording;
            Set<Integer> dims = new TreeSet<>();
            for (PlayerTick p : b.players) dims.add(p.dimension);
            System.out.println(Path.of(f).getFileName() + ": dimensions " + dims + ", holes " + b.holes().size() + ", world " + reel.world() + ", opened in " + opened + ", problems " + b.problems.size() + (b.problems.isEmpty() ? "" : " " + b.problems.get(0)));
            for (int i = 0; i < 3; i++) System.gc();
            System.out.println("  " + (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory() >> 20) + " MB used, " + (reel.inMemory() >> 20) + " of them of the file");
            if (System.getProperty("pace") != null) alone = false;
            else if (!alone) {
                Recording a = Recording.open(Path.of(f));
                for (String p : a.problems) if (!b.problems.contains(p)) System.out.println("  only the whole one says: " + p + (wrong++ < 0 ? "" : ""));
                for (String p : b.problems) if (!a.problems.contains(p)) System.out.println("  only the reel says: " + p + (wrong++ < 0 ? "" : ""));
                if (a.events.size() != b.events.size() || a.players.size() != b.players.size() || a.looks.size() != b.looks.size() || a.skies.size() != b.skies.size() || !a.world.names.equals(b.world.names) || a.world.empty() == reel.world()) System.out.println("  WRONG numbers " + wrong++);
                wrong += check(f, Seek.toWatch(a), reel.seek(), a.firstTick(), a.lastTick(), Integer.parseInt(args[0]), 7);
                System.out.println("  read whole:");
                pace(Seek.toWatch(a), a, null);
                Map<Long, List<BlockChange>> changes = new HashMap<>();
                for (BlockChange c : a.blocks) if (!"decorated".equals(c.how)) changes.computeIfAbsent(c.tick, t -> new ArrayList<>()).add(c);
                int other = 0;
                for (long t = a.lastTick(); t >= a.firstTick(); t--) other += told(changes.getOrDefault(t, List.of())).equals(told(reel.changes(t))) ? 0 : 1;
                System.out.println("  " + changes.size() + " ticks with changed blocks, " + other + " other");
                wrong += other;
            } else {
                Reel second = Reel.open(Path.of(f), new Reel.Progress());
                second.onlyFromTheBeginning();
                wrong += check(f, second.seek(), reel.seek(), b.firstTick(), b.lastTick(), Integer.parseInt(args[0]), 50);
                second.close();
            }
            pace(reel.seek(), b, reel);
            reel.close();
        }
        System.out.println(wrong + " wrong");
    }
}
