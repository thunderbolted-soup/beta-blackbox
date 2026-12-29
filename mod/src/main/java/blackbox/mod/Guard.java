package blackbox.mod;

import blackbox.core.Strays;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.world.chunk.Chunk;
import org.slf4j.LoggerFactory;

import java.util.Arrays;

/**
 * Watches that only the game thread touches the game, see docs/adr/0009. It looks on and never steps in.
 *
 * <p>Hooks sit at the last point before the shared state, behind whatever other mods put in front of it. A mod that
 * leads its threads around that state never gets here, and one that stops doing so is noticed. What does get here and
 * is still harmless is told apart by the state of things, not by the version of a mod; the reasons are below.
 */
public final class Guard {
    private enum Spot {
        BLOCK("block", false, null),
        BLOCK_ENTITY("block_entity", false, null),
        SECTION("section", false, null),
        LIGHT("light", true, null),
        LIGHT_QUEUE("light_queue", true, null),
        TICK_QUEUE("tick_queue", false, null),
        ENTITY("entity", false, null),
        CHUNK_MAP("chunk_map", true, null),
        CHUNK_LOAD("chunk_load", false, null),
        RENDERERS("renderers", true, null),
        BOX_POOL("box_pool", true, null),
        VEC_POOL("vec_pool", true, null),
        COLLISIONS("collisions", true, null),
        BOUNDS("bounds", true, null),
        RANDOM("random", true, null),

        OWN_CHUNK("chunk", true, "the chunk is not in the world yet, no other thread can see it"),
        SHINEKO_LIGHT("light", true, "Shineko counts light in its own thread by design; two lights share a byte, so at worst one square "
                + "keeps a wrong light until the next update, blocks are not touched"),
        FIRST_SECTION("section", true, "the section that was made first stays and the other thread gets it too (a fix in Halite or StationAPI), nothing is lost"),
        LOCKED_RENDERERS("renderers", true, "the caller holds the lock that the game takes too"),
        OWN_BOUNDS("bounds", true, "a copy of the block that belongs to this thread, not the block of the game");

        final Strays.Spot spot;

        Spot(String name, boolean busy, String why) {
            spot = new Strays.Spot(name, busy, why);
        }
    }

    /** -Dblackbox.guard=everyone treats the game thread as a foreign one: thread_repeat then tells how often each spot is touched. */
    private static final boolean EVERYONE = "everyone".equals(System.getProperty("blackbox.guard"));
    private static final Strays STRAYS = new Strays(Arrays.stream(Spot.values()).map(s -> s.spot).toArray(Strays.Spot[]::new),
            f -> f.getClassName().startsWith("blackbox.") || f.getMethodName().contains("$blackbox$"));

    private static Thread game;
    private static boolean on;
    private static volatile Throwable broken;
    private static Class<?> shinekoThread;

    private Guard() {
    }

    // ---- game thread

    static void beginTick(boolean recording, long tick) {
        game = EVERYONE ? null : Thread.currentThread();
        if (on && broken != null) LoggerFactory.getLogger("Blackbox").error("The thread guard stopped, everything else goes on", broken);
        on = recording && broken == null;
        if (!on) return;
        STRAYS.tick = tick;
        STRAYS.tell(Guard::write);
    }

    /** The world is closing or the game is dying. */
    static void tellAll() {
        if (on) STRAYS.tellAll(Guard::write);
    }

    private static long write(blackbox.core.Event e, StackTraceElement[] stack) {
        if (stack != null) Blackbox.trace(e, stack);
        long id = Causes.write(e);
        if (e.name.equals("thread_violation")) Blackbox.autosave("thread");
        return id;
    }

    // ---- any thread

    /** This is all that the game thread pays for. */
    private static boolean foreign() {
        return Thread.currentThread() != game && on;
    }

    private static void seen(Spot spot, String detail) {
        try {
            STRAYS.look(spot.ordinal(), detail);
        } catch (Throwable t) {
            broken = t; // and not somebody else's thread
        }
    }

    private static boolean count(Spot spot) {
        return STRAYS.count(spot.ordinal());
    }

    private static void at(Spot spot, Chunk chunk, int x, int y, int z) {
        // Shineko only knows chunks from the map, so what it touches is never its own, loaded or not
        if (!chunk.loaded && !isShineko(Thread.currentThread())) spot = Spot.OWN_CHUNK;
        if (count(spot)) seen(spot, "(" + (chunk.x * 16 + x) + "," + y + "," + (chunk.z * 16 + z) + ")");
    }

    public static void block(Chunk chunk, int x, int y, int z) {
        if (foreign()) at(Spot.BLOCK, chunk, x, y, z);
    }

    public static void blockEntity(Chunk chunk, int x, int y, int z) {
        if (foreign()) at(Spot.BLOCK_ENTITY, chunk, x, y, z);
    }

    /**
     * A new section, made because something is written into it. Without the fix (in our Halite or in our StationAPI) a second thread making it
     * too loses what is in the first.
     */
    public static void section(Chunk chunk, int y) {
        if (foreign()) at(Sections.FIRST_STAYS ? Spot.FIRST_SECTION : Spot.SECTION, chunk, 0, y, 0);
    }

    /** Asked once, when a foreign thread first makes a section. The fix is a method that Halite adds to the chunk class,
     * or the handle that our fork of StationAPI stores a section with. */
    private static final class Sections {
        static final boolean FIRST_STAYS = look();

        private static boolean look() {
            try {
                for (var m : net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk.class.getDeclaredMethods()) {
                    if (m.getName().endsWith("$halite$keepFirstSection")) return true;
                }
                for (var f : net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk.class.getDeclaredFields()) {
                    if (f.getName().equals("SECTION") && f.getType() == java.lang.invoke.VarHandle.class) return true;
                }
            } catch (Throwable t) { // then it counts as dangerous
            }
            return false;
        }
    }

    public static void light(Chunk chunk, int x, int y, int z) {
        if (foreign()) at(isShineko(Thread.currentThread()) ? Spot.SHINEKO_LIGHT : Spot.LIGHT, chunk, x, y, z);
    }

    static boolean isShineko(Thread thread) {
        Class<?> type = thread.getClass();
        if (type == shinekoThread) return true;
        if (type == Thread.class || !type.getName().equals("net.danygames2014.shineko.thread.ShinekoLightThread")) return false;
        shinekoThread = type;
        return true;
    }

    public static void lightQueue(int x, int y, int z) {
        if (foreign() && count(Spot.LIGHT_QUEUE)) seen(Spot.LIGHT_QUEUE, "(" + x + "," + y + "," + z + ")");
    }

    public static void tickQueue(int x, int y, int z) {
        if (foreign() && count(Spot.TICK_QUEUE)) seen(Spot.TICK_QUEUE, "(" + x + "," + y + "," + z + ")");
    }

    public static void entity(Entity entity) {
        if (foreign() && count(Spot.ENTITY)) seen(Spot.ENTITY, entity == null ? null : entity.getClass().getSimpleName());
    }

    public static void chunkMap(int x, int z) {
        if (foreign() && count(Spot.CHUNK_MAP)) seen(Spot.CHUNK_MAP, "chunk(" + x + "," + z + ")");
    }

    public static void chunkLoad(int x, int z) {
        if (foreign() && count(Spot.CHUNK_LOAD)) seen(Spot.CHUNK_LOAD, "chunk(" + x + "," + z + ")");
    }

    public static void renderers(Object dispatcher, Class<?> type) {
        if (!foreign()) return;
        Spot spot = Thread.holdsLock(dispatcher) ? Spot.LOCKED_RENDERERS : Spot.RENDERERS;
        if (count(spot)) seen(spot, type.getSimpleName());
    }

    public static void boxPool() {
        if (foreign() && count(Spot.BOX_POOL)) seen(Spot.BOX_POOL, null);
    }

    public static void vecPool() {
        if (foreign() && count(Spot.VEC_POOL)) seen(Spot.VEC_POOL, null);
    }

    public static void collisions() {
        if (foreign() && count(Spot.COLLISIONS)) seen(Spot.COLLISIONS, null);
    }

    public static void bounds(Block block) {
        if (!foreign()) return;
        Spot spot = Block.BLOCKS[block.id] == block ? Spot.BOUNDS : Spot.OWN_BOUNDS;
        if (count(spot)) seen(spot, "block" + block.id);
    }

    static void random() {
        if (foreign() && count(Spot.RANDOM)) seen(Spot.RANDOM, null);
    }
}
