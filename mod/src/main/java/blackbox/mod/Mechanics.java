package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import net.minecraft.block.*;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import net.minecraft.world.WorldProperties;
import net.minecraft.world.BlockEvent;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.feature.*;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * What the world does by itself, beside the blocks that change, {@link BlockChanges}: ticks that were put off, the weather,
 * furnaces, new land, saving, and who asks for random numbers.
 */
public final class Mechanics {
    private Mechanics() {
    }

    // ---- what kind of a thing a block belongs to

    private static final String[] KINDS = new String[256];
    private static final boolean[] KNOWN = new boolean[256];

    /** By the block that is there now, or that was there when it is air. Null: nothing that acts by itself. */
    static String kind(int now, int was) {
        String kind = kind(now);
        return kind != null || now != 0 ? kind : kind(was);
    }

    private static String kind(int id) {
        if (id <= 0 || id >= KINDS.length) return null;
        if (!KNOWN[id]) {
            KNOWN[id] = true;
            KINDS[id] = kind(Block.BLOCKS[id]);
        }
        return KINDS[id];
    }

    private static String kind(Block b) {
        if (b == null) return null;
        if (b instanceof LiquidBlock) return "fluid";
        if (b instanceof FireBlock) return "fire";
        if (b instanceof RedstoneWireBlock || b instanceof RedstoneTorchBlock || b instanceof RepeaterBlock || b instanceof LeverBlock || b instanceof ButtonBlock || b instanceof PressurePlateBlock
                || b instanceof DoorBlock || b instanceof TrapdoorBlock || b instanceof RailBlock || b instanceof PistonBlock || b instanceof PistonHeadBlock || b instanceof PistonExtensionBlock
                || b instanceof DispenserBlock || b instanceof NoteBlock || b instanceof TntBlock) return "redstone";
        if (b instanceof PlantBlock || b instanceof SugarCaneBlock || b instanceof CactusBlock || b instanceof LeavesBlock || b instanceof GrassBlock) return "plant";
        if (b instanceof SandBlock) return "falling"; // gravel too
        if (b instanceof FarmlandBlock) return "soil";
        if (b instanceof SnowyBlock || b instanceof IceBlock) return "weather";
        if (b instanceof FurnaceBlock) return "furnace";
        return null;
    }

    // ---- ticks of blocks

    /** Somebody wants the block to be calculated later. */
    public static void scheduled(World world, int x, int y, int z, int id, int after) {
        if (Chunks.decorating > 0 || !Blackbox.wants(Category.WORLD, Level.TRACE, x, y, z)) return;
        Blackbox.observe(() -> Causes.record(new Event(Level.TRACE, "world", "schedule", Who.block(id) + "@(" + x + "," + y + "," + z + ")").with("after", after)));
    }

    /** What was put off is done now, inside what asked for it. */
    public static void due(World world, BlockEvent tick) {
        if (!Blackbox.wants(Category.WORLD, Level.TRACE, tick.x, tick.y, tick.z)) return;
        Blackbox.observe(() -> Causes.record(new Event(Level.TRACE, "world", "scheduled_tick", Who.block(world, tick.x, tick.y, tick.z)).with("late", world.getTime() - tick.ticks)));
    }

    /** Since this tick more blocks want to be calculated than the game does in one, or -1; and the last tick when it was so. */
    private static long fullSince = -1, fullAt, latest;

    /** The game does a thousand at most in a tick; what is left over runs late, and machines and water with it. */
    public static void queue(World world, TreeSet<?> left) {
        if (!Blackbox.live()) return;
        boolean full = !left.isEmpty() && ((BlockEvent) left.first()).ticks <= world.getTime();
        long now = Blackbox.recorder().tick();
        if (full) {
            fullAt = now;
            latest = Math.max(latest, world.getTime() - ((BlockEvent) left.first()).ticks);
        }
        if (full ? fullSince >= 0 : fullSince < 0 || now - fullAt < 20) return; // it comes and goes
        Blackbox.observe(() -> {
            Event e = new Event(Level.INFO, "world", full ? "queue_full" : "queue_done", "world").with("left", left.size());
            if (!full) e.with("ticks", fullAt - fullSince + 1).with("late", latest);
            latest = 0;
            fullSince = full ? now : -1;
            Causes.write(e);
        });
    }

    // ---- the weather and the night

    private static boolean raining, thundering, known;

    /** @param why who has just had the chance to change it */
    public static void weather(World world, String why) {
        if (world != Blackbox.world() || !Blackbox.live()) return;
        WorldProperties p = world.getProperties();
        boolean rain = p.getRaining(), thunder = p.getThundering();
        if (known && rain == raining && thunder == thundering) return;
        if (known) Blackbox.observe(() -> {
            if (rain != raining) Causes.record(new Event(Level.INFO, "world", "weather", "world").with("did", rain ? "rain" : "rain_over").with("why", why));
            if (thunder != thundering) Causes.record(new Event(Level.INFO, "world", "weather", "world").with("did", thunder ? "thunder" : "thunder_over").with("why", why).with("rain", rain));
        });
        raining = rain;
        thundering = thunder;
        known = true;
    }

    /** Everybody has slept enough. Returns a mark for {@link Causes#leave}. */
    public static int morning(World world) {
        int[] mark = {-1};
        Blackbox.observe(() -> mark[0] = Causes.event(Causes.record(new Event(Level.INFO, "world", "night_skipped", "world").with("time", world.getTime()).because(Link.Kind.LATER, Interactions.asleep()))));
        return mark[0];
    }

    // ---- furnaces

    /** The player, or somebody on their behalf, has put something in or taken it out. */
    static void filled(FurnaceBlockEntity furnace, long event) {
        ((Born) furnace).blackbox$born(event);
    }

    private static Event furnace(FurnaceBlockEntity f, String did) {
        Event e = new Event(Level.INFO, "world", "furnace", Who.block(f)).with("did", did);
        return e.because(Link.Kind.STATE, ((Born) f).blackbox$born(), "contents");
    }

    /** The fire is about to be lit or to go out. @param ready there is something to cook and room for it, only fuel was missing. Returns what to give back to {@link #lit}. */
    public static Object lights(FurnaceBlockEntity f, boolean lit, boolean ready) {
        Causes.Open[] open = {null};
        Blackbox.observe(() -> {
            Event e = furnace(f, lit ? "lit" : "out").with("cooks", Who.item(f.getStack(0))).with("fuelLeft", Who.item(f.getStack(1)));
            if (!lit) e.with("why", f.getStack(0) == null ? "nothing_to_cook" : !ready ? "cannot_cook" : f.getStack(1) == null ? "no_fuel" : "not_fuel"); // cannot_cook: the result is full or of another kind, or there is no recipe
            open[0] = Causes.open(e);
        });
        return open[0];
    }

    public static void lit(Object lights) {
        if (lights != null) Blackbox.observe(() -> Causes.close((Causes.Open) lights));
    }

    public static void cooked(FurnaceBlockEntity f) {
        Blackbox.observe(() -> Causes.record(furnace(f, "cooked").with("made", Who.item(f.getStack(2))).with("left", Who.item(f.getStack(0)))));
    }

    /** It took a piece of fuel while it burned on. */
    public static void fuelled(FurnaceBlockEntity f, int ticks) {
        Blackbox.observe(() -> Causes.record(furnace(f, "fuel").with("ticks", ticks).with("left", Who.item(f.getStack(1)))));
    }

    // ---- land

    /** For every chunk that is being loaded: one that is decorated can load others inside of it. */
    private static boolean[] fromDisk = new boolean[8];
    private static int loading;
    /** Decorating that went on inside of the chunk that is being loaded. */
    private static long decoratingNanos;

    public static void read(Chunk chunk) {
        if (loading > 0 && Blackbox.live()) fromDisk[loading - 1] = chunk != null;
    }

    /** Returns what to give back to {@link #chunk}, or -1. */
    public static long chunkBegins() {
        if (!Blackbox.live()) return -1;
        if (loading == fromDisk.length) fromDisk = java.util.Arrays.copyOf(fromDisk, loading * 2);
        fromDisk[loading++] = false;
        return System.nanoTime() - decoratingNanos;
    }

    public static void chunk(int x, int z, long began) {
        if (began < 0 || loading == 0) return;
        boolean read = fromDisk[--loading];
        if (!Blackbox.wants(Category.WORLD, Level.DEBUG, x << 4, 64, z << 4)) return;
        long took = System.nanoTime() - decoratingNanos - began;
        String did = read ? "loaded" : "made";
        // Who asked is always "game": the nearest class on the way here that could be named is the ChunkCache that this hook is
        // part of. So the stack, which cost more than everything else here, is not looked at.
        Blackbox.observe(() -> Causes.record(new Event(Level.DEBUG, "world", "chunk", "chunk@(" + x + "," + z + ")").with("did", did).with("us", took / 1000).with("for", "game")));
    }

    static void unloaded(Chunk c) {
        if (Blackbox.wants(Category.WORLD, Level.DEBUG, c.x << 4, 64, c.z << 4)) {
            Blackbox.observe(() -> Causes.record(new Event(Level.DEBUG, "world", "chunk", "chunk@(" + c.x + "," + c.z + ")").with("did", "unloaded")));
        }
    }

    private static final class Land {
        final Map<String, int[]> made = new LinkedHashMap<>();
        final List<String> places = new ArrayList<>();
        final long began = System.nanoTime(), before = decoratingNanos;
    }

    private static final java.util.ArrayDeque<Land> LANDS = new java.util.ArrayDeque<>();

    public static void decorates() {
        LANDS.push(new Land());
    }

    public static void decorated(int x, int z) {
        Land land = LANDS.pop();
        long all = System.nanoTime() - land.began, own = all - (decoratingNanos - land.before);
        decoratingNanos = land.before + all;
        if (!Blackbox.wants(Category.WORLD, Level.DEBUG, x << 4, 64, z << 4)) return;
        Blackbox.observe(() -> {
            StringBuilder made = new StringBuilder();
            land.made.forEach((what, n) -> made.append(made.length() == 0 ? "" : " ").append(what).append('*').append(n[0]));
            Event e = new Event(Level.DEBUG, "world", "decorated", "chunk@(" + x + "," + z + ")").with("us", own / 1000).with("made", made);
            if (!land.places.isEmpty()) e.with("rare", String.join(" ", land.places));
            Causes.record(e);
        });
    }

    private static final Map<Class<?>, String> FEATURES = new HashMap<>();
    private static final Map<Class<?>, Field> BLOCK_OF = new HashMap<>();

    static {
        FEATURES.put(OreFeature.class, "ore");
        FEATURES.put(ClayOreFeature.class, "clay");
        FEATURES.put(LakeFeature.class, "lake");
        FEATURES.put(SpringFeature.class, "spring");
        FEATURES.put(NetherLavaSpringFeature.class, "spring");
        FEATURES.put(DungeonFeature.class, "dungeon");
        FEATURES.put(PlantPatchFeature.class, "plants");
        FEATURES.put(GrassPatchFeature.class, "plants");
        FEATURES.put(DeadBushPatchFeature.class, "plants");
        FEATURES.put(SugarCanePatchFeature.class, "sugar_cane");
        FEATURES.put(PumpkinPatchFeature.class, "pumpkins");
        FEATURES.put(CactusPatchFeature.class, "cactus");
        FEATURES.put(NetherFirePatchFeature.class, "fire");
        FEATURES.put(GlowstoneClusterFeature.class, "glowstone");
        FEATURES.put(GlowstoneClusterRareFeature.class, "glowstone");
        FEATURES.put(OakTreeFeature.class, "oak");
        FEATURES.put(LargeOakTreeFeature.class, "large_oak");
        FEATURES.put(BirchTreeFeature.class, "birch");
        FEATURES.put(PineTreeFeature.class, "pine");
        FEATURES.put(SpruceTreeFeature.class, "spruce");
    }

    /** One vein, tree or lake of new land has been tried. */
    public static void feature(Feature f, boolean done, int x, int y, int z) {
        if (!done || LANDS.isEmpty() || !Blackbox.live()) return;
        String kind = FEATURES.get(f.getClass());
        if (kind == null) kind = "other";
        int block = block(f);
        String what = kind.equals("ore") || kind.equals("plants") ? Who.block(block) : block > 0 && !kind.equals("clay") ? kind + "_" + Who.block(block) : kind;
        Land land = LANDS.peek();
        land.made.computeIfAbsent(what, k -> new int[1])[0]++;
        if ((kind.equals("dungeon") || kind.equals("lake") || kind.equals("other")) && land.places.size() < 20) land.places.add(what + "@(" + x + "," + y + "," + z + ")");
    }

    /** The first number that it was made with is that of its block; the names of the fields are others in every build. */
    private static int block(Feature f) {
        try {
            Field field = BLOCK_OF.get(f.getClass());
            if (field == null && !BLOCK_OF.containsKey(f.getClass())) {
                for (Field any : f.getClass().getDeclaredFields()) {
                    if (field != null || any.getType() != int.class || Modifier.isStatic(any.getModifiers())) continue;
                    any.setAccessible(true);
                    field = any;
                }
                if (f instanceof LargeOakTreeFeature) field = null;
                BLOCK_OF.put(f.getClass(), field);
            }
            return field == null ? 0 : field.getInt(f);
        } catch (IllegalAccessException e) {
            return 0;
        }
    }

    // ---- saving

    private static int written;

    /** One chunk goes to the disk. */
    public static void writes() {
        written++;
    }

    /** Returns what to give back to {@link #saved}. */
    public static long saves() {
        written = 0;
        return System.nanoTime();
    }

    public static void savedInMenu(long began) {
        if (written > 0) saved(false, began);
    }

    public static void saved(boolean all, long began) {
        double ms = (System.nanoTime() - began) / 1e6;
        int chunks = written;
        if (!all && ms < 50 && !Blackbox.wants(Category.WORLD, Level.DEBUG)) return;
        Blackbox.watch(() -> Causes.record(new Event(all || ms >= 50 ? Level.INFO : Level.DEBUG, "world", "save", "world").with("all", all).with("chunks", chunks).with("ms", ms)));
    }

    // ---- random numbers

    private static final StackWalker WALKER = StackWalker.getInstance();
    private static final Map<String, long[]> DRAWS = new LinkedHashMap<>();

    /** Somebody has got a random number. Up to thousands of times a tick: one comparison unless it is asked for. */
    static void drawn(String from, long value) {
        if (Blackbox.wantsTrace(Category.WORLD)) draw(from, value);
    }

    public static void drawnByMath(double number) {
        if (Blackbox.wantsTrace(Category.WORLD)) draw("Math.random", (long) (number * (1L << 31)));
    }

    private static void draw(String from, long value) {
        Entity who = Causes.current();
        if (!Blackbox.wants(Category.WORLD, Level.TRACE, who)) return;
        String by = WALKER.walk(s -> s.filter(f -> !f.getClassName().startsWith("java.") && !f.getClassName().startsWith("blackbox.") && !f.getMethodName().contains("$blackbox$"))
                .findFirst().map(f -> f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName()).orElse("unknown"));
        long[] d = DRAWS.computeIfAbsent((from.equals("entity") && who != null ? Who.entity(who) : from) + " " + by, k -> new long[]{0, value, 0});
        d[0]++;
        d[2] = value;
    }

    // ---- ticks of the game

    static void endTick(World world) {
        weather(world, "other");
        if (DRAWS.isEmpty()) return;
        DRAWS.forEach((key, d) -> {
            int cut = key.indexOf(' ');
            Causes.write(new Event(Level.TRACE, "world", "random", key.substring(0, cut)).with("by", key.substring(cut + 1)).with("times", d[0]).with("first", d[1]).with("last", d[2]));
        });
        DRAWS.clear();
    }

    /** Another world. */
    static void forget() {
        known = false;
        fullSince = -1;
        DRAWS.clear();
        LANDS.clear();
        loading = 0;
    }
}
