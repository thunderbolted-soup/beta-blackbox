package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import net.minecraft.block.Block;
import net.minecraft.world.World;

import java.util.Arrays;

/**
 * An event for every block that changes: INFO when the player or an explosion did it, together with what fell over because
 * of it in the same moment, DEBUG for the rest. The event is a scope for whatever the change brings about, and the
 * neighbours that are told of it afterwards are told inside of it: so a piston leads to the wire beside it, that one to the
 * wire before it, and so on to the lever. The making of new land passes by.
 */
public final class BlockChanges {
    /** Who is changing blocks right now. Set only while an action of theirs runs. */
    private static String by;

    // changes that have begun and not ended: taking a block away can take away others
    private static int[] before = new int[8 * 5];
    private static Causes.Open[] open = new Causes.Open[8];
    /** What was going on around it, as {@link #root} has it. */
    private static long[] outside = new long[8];
    private static int depth;

    // the last change of a place, those that share a slot push each other out
    private static final int PLACES = 1 << 14;
    private static final long[] PLACE = new long[PLACES], EVENT = new long[PLACES], TICK = new long[PLACES];

    // detailed events, and for each the nearest thing around it that is on the disk whatever happens
    private static final int DETAILS = 1 << 16;
    private static final long[] DETAIL = new long[DETAILS], ROOT = new long[DETAILS];

    private BlockChanges() {
    }

    /** Returns what to give back to {@link #acted}. */
    public static String acts(String who) {
        String outer = by;
        by = Blackbox.live() ? who : null;
        return outer;
    }

    public static void acted(String outer) {
        by = outer;
    }

    /** What the game is busy with when nobody acts: a scheduled tick of a block, a piston, the weather. */
    private static String doing;

    /** Returns what to give back to {@link #did}. */
    public static String does(String what) {
        String outer = doing;
        doing = what;
        return outer;
    }

    public static void did(String outer) {
        doing = outer;
    }

    /** In one word how a block comes to be changed now. */
    static String how() {
        if (by != null) return by.equals("explosion") ? by : "player";
        net.minecraft.entity.Entity entity = Causes.current();
        return entity != null ? Who.kind(entity) : doing != null ? doing : "other";
    }

    /** The player whose action runs, "explosion", or null: the game does it by itself. */
    static String actor() {
        return by;
    }

    static String me() {
        return Blackbox.game().player == null ? null : Who.entity(Blackbox.game().player);
    }

    /** For the actions of the player, which begin in the interface. */
    public static String iAct() {
        return acts(Blackbox.live() ? me() : null);
    }

    static void beginTick() {
        by = doing = null;
        while (depth > 0) open[--depth] = null;
        told = 0;
    }

    /** Before a block is written. Loads no chunk that the write itself would not load. */
    public static void begin(World world, int x, int y, int z) {
        if (by == null && !Blackbox.wants(Category.WORLD, Level.DEBUG, x, y, z) || Chunks.decorating > 0 || !Blackbox.live()) return;
        if (depth == open.length) {
            before = Arrays.copyOf(before, depth * 10);
            open = Arrays.copyOf(open, depth * 2);
            outside = Arrays.copyOf(outside, depth * 2);
        }
        boolean there = world.isPosLoaded(x, y, z);
        int at = depth * 5, id = there ? world.getBlockId(x, y, z) : -1, meta = there ? world.getBlockMeta(x, y, z) : 0;
        boolean again = depth > 0 && before[at - 5] == x && before[at - 4] == y && before[at - 3] == z && before[at - 2] == id && before[at - 1] == meta;
        before[at] = x;
        before[at + 1] = y;
        before[at + 2] = z;
        before[at + 3] = id;
        before[at + 4] = meta;
        outside[depth] = again ? outside[depth - 1] : root(Causes.now());
        open[depth++] = again || !there ? null : open(x, y, z); // again: one way to write leads through another
    }

    private static Causes.Open open(int x, int y, int z) {
        Event e = new Event(by != null ? Level.INFO : Level.DEBUG, "world", "block", null);
        // that its time has come by chance is said by "by" already
        return by == null && "random_tick".equals(doing) && Interactions.isTicked(x, y, z) ? Causes.openAlone(e) : Causes.open(e);
    }

    public static void end(World world, int x, int y, int z) {
        if (depth == 0 || !Blackbox.live()) return;
        if (Chunks.decorating > 0) return;
        // a write that was called off by another mod never got here
        for (int d = depth - 1; d >= 0; d--) {
            int at = d * 5;
            if (before[at] != x || before[at + 1] != y || before[at + 2] != z) continue;
            for (int late = depth - 1; late > d; late--) open[late] = null;
            Causes.Open o = open[d];
            open[d] = null;
            depth = d;
            if (o != null) ended(o, world, x, y, z, before[at + 3], before[at + 4], outside[d]);
            return;
        }
    }

    private static void ended(Causes.Open o, World world, int x, int y, int z, int id, int meta, long outside) {
        int nowId = world.getBlockId(x, y, z), nowMeta = world.getBlockMeta(x, y, z);
        if (id == nowId && meta == nowMeta) {
            Causes.drop(o);
            return;
        }
        Blackbox.observe(() -> {
            Event e = o.event;
            boolean mine = e.level == Level.INFO;
            e.who = Who.block(world, x, y, z);
            e.with("was", name(id, meta)).with("now", name(nowId, nowMeta)).with("by", mine ? by : how());
            String kind = Mechanics.kind(nowId, id);
            if (kind != null) e.with("kind", kind);
            Causes.close(o);
            if (!mine) detail(e.id, outside);
            int slot = slot(x, y, z);
            PLACE[slot] = place(x, y, z);
            EVENT[slot] = e.id;
            TICK[slot] = Blackbox.recorder().tick();
        });
    }

    /** This event is not on the disk in the ordinary way; what is there instead is this one, around it. */
    static void detail(long id, long around) {
        if (id <= 0) return;
        DETAIL[(int) id & DETAILS - 1] = id;
        ROOT[(int) id & DETAILS - 1] = around;
    }

    /** What to write beside a block, on the disk for as long as the black box reaches: this event, or the nearest one around it. */
    static long root(long id) {
        return id > 0 && DETAIL[(int) id & DETAILS - 1] == id ? ROOT[(int) id & DETAILS - 1] : id;
    }

    /** The same for a block that is being written now. */
    static long rootAt(int x, int y, int z) {
        int at = depth * 5 - 5;
        return depth > 0 && before[at] == x && before[at + 1] == y && before[at + 2] == z ? outside[depth - 1] : root(Causes.now());
    }

    private static long place(int x, int y, int z) {
        return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | y & 0xFFF;
    }

    private static int slot(int x, int y, int z) {
        return (x * 31 + z) * 31 + y & PLACES - 1;
    }

    /** The event of the last change of this place, or 0 when it is not known. */
    static long last(int x, int y, int z) {
        int slot = slot(x, y, z);
        return PLACE[slot] == place(x, y, z) ? EVENT[slot] : 0;
    }

    /** What has just changed under the feet, or 0: the floor may have been taken away from there. */
    static long lastUnder(net.minecraft.entity.Entity e) {
        return lastIn(e, 0, -0.2, 0, 2, null);
    }

    /** What has brought here the blocks of this kind that the entity touches, or 0. */
    static long lastTouched(net.minecraft.entity.Entity e, java.util.function.Predicate<Block> which) {
        return lastIn(e, 0.1, -0.1, e.boundingBox.maxY - e.boundingBox.minY, Long.MAX_VALUE, which);
    }

    /** The latest change around its box, from so much above its feet to so much, not longer ago than these ticks. */
    private static long lastIn(net.minecraft.entity.Entity e, double aside, double from, double to, long ticks, java.util.function.Predicate<Block> which) {
        long last = 0;
        for (int x = floor(e.boundingBox.minX - aside); x <= floor(e.boundingBox.maxX + aside); x++) {
            for (int z = floor(e.boundingBox.minZ - aside); z <= floor(e.boundingBox.maxZ + aside); z++) {
                for (int y = floor(e.boundingBox.minY + from); y <= floor(e.boundingBox.minY + to); y++) {
                    if (Blackbox.recorder().tick() - TICK[slot(x, y, z)] > ticks) continue;
                    if (which != null && (!e.world.isPosLoaded(x, y, z) || !which.test(Block.BLOCKS[e.world.getBlockId(x, y, z)]))) continue;
                    last = Math.max(last, last(x, y, z));
                }
            }
        }
        return last;
    }

    private static int floor(double n) {
        return (int) Math.floor(n);
    }

    /** The same when it was in this tick. */
    private static long justNow(int x, int y, int z) {
        int slot = slot(x, y, z);
        return PLACE[slot] == place(x, y, z) && TICK[slot] == Blackbox.recorder().tick() ? EVENT[slot] : 0;
    }

    static void forget() {
        Arrays.fill(EVENT, 0);
    }

    // ---- telling the neighbours

    private static int[] tells = new int[16];
    private static int told;

    /** The neighbours of this place are told that it has changed: what they do is because of that change. The number is that of the block that tells. */
    public static void tells(World world, int x, int y, int z, int id) {
        if (!Blackbox.live()) return;
        if (told == tells.length) tells = Arrays.copyOf(tells, told * 2);
        long change = justNow(x, y, z);
        if (change == 0 && !changing(world, x, y, z, id)) change = beside(world, x, y, z, id);
        tells[told++] = change == 0 || change == Causes.now() ? -1 : Causes.event(change);
    }

    public static void toldAll() {
        if (told > 0 && Blackbox.live()) Causes.leave(tells[--told]);
    }

    /** A torch tells the neighbours while it is being put there: then it is this change, not that of another torch beside the same stone. */
    private static boolean changing(World world, int x, int y, int z, int id) {
        if (depth == 0 || open[depth - 1] == null || Causes.now() != open[depth - 1].event.id) return false;
        int at = depth * 5 - 5, bx = before[at], by = before[at + 1], bz = before[at + 2];
        return Math.abs(bx - x) + Math.abs(by - y) + Math.abs(bz - z) == 1 && (before[at + 3] == id || world.getBlockId(bx, by, bz) == id); // a wire beside it speaks for itself
    }

    /** A lever tells also the neighbours of what it hangs on, a wire those of all its neighbours: nothing has changed there, it was the one beside. */
    private static long beside(World world, int x, int y, int z, int id) {
        long last = 0;
        for (int side = 0; side < 6; side++) {
            int bx = x + (side == 0 ? -1 : side == 1 ? 1 : 0), by = y + (side == 2 ? -1 : side == 3 ? 1 : 0), bz = z + (side == 4 ? -1 : side == 5 ? 1 : 0);
            long change = justNow(bx, by, bz);
            if (change > last && world.getBlockId(bx, by, bz) == id) last = change;
        }
        return last;
    }

    /** A wire is about to look at its power because the one beside it has changed. Returns a mark for {@link Causes#leave}. */
    public static int wire(int x, int y, int z, int fromX, int fromY, int fromZ) {
        if (x == fromX && y == fromY && z == fromZ || !Blackbox.live()) return -1;
        return Causes.event(justNow(fromX, fromY, fromZ));
    }

    private static final String[] NAMES = new String[256 * 16];

    /** By the old number and the metadata; made once. */
    static String name(int id, int meta) {
        int at = id << 4 | meta & 15;
        String known = at < NAMES.length ? NAMES[at] : null;
        if (known != null) return known;
        Block block = Block.BLOCKS[id];
        String name = id == 0 || block == null ? "air" : (block instanceof net.minecraft.block.FlowingLiquidBlock ? "flowing_" : "") + Who.name(block) + (meta == 0 ? "" : ":" + meta);
        if (at < NAMES.length) NAMES[at] = name;
        return name;
    }
}
