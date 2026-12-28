package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.DrawnFrame;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Culler;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the picture is made of. Halite keeps a mesh for every section of 16 blocks and builds it again on other threads when
 * it is told that something has changed there. Here is seen who told it, what the section was built from, and, some time
 * later, whether the world still is like that: a section that is not and that nobody is going to build again is a wrong
 * picture, a bright square in the dark. And which mobs were not drawn, and who decided that.
 */
public final class Renders {
    private Renders() {
    }

    // ---- why a section has to be built again. Game thread.

    private static String why;
    private static long cause;
    private static boolean lighting;

    /** The renderer is told that blocks from here to there look different. One call never leads through another. */
    public static void marks(String reason, int x, int y, int z, boolean one) {
        if (!Blackbox.live()) return;
        why = lighting && reason.equals("block") ? "light" : reason;
        cause = one && why.equals("block") ? BlockChanges.last(x, y, z) : 0;
    }

    public static void marked() {
        if (!Blackbox.live()) return;
        why = null;
        cause = 0;
    }

    public static boolean lights(boolean now) {
        boolean outer = lighting;
        if (Blackbox.live()) lighting = now;
        return outer;
    }

    public static void dirty(DrawnSection section) {
        if (!Blackbox.live()) return;
        DrawnSection.State s = section.blackbox$state();
        DrawnSection.State.Asked a = s.asked;
        if (a == null) {
            a = s.asked = new DrawnSection.State.Asked();
            a.since = Blackbox.recorder().tick();
        }
        a.marks++;
        if (a.why == null || a.cause == 0 && cause != 0) { // the light of a column is told before the block that let it in
            a.why = why == null ? "other" : why;
            a.cause = cause;
        }
    }

    /** Its blocks and light have been copied for another thread: what is asked from here on is for the next time. */
    public static void taken(DrawnSection section) {
        if (!Blackbox.live()) return;
        DrawnSection.State s = section.blackbox$state();
        s.building = s.asked == null ? new DrawnSection.State.Asked() : s.asked;
        s.asked = null;
        s.touched = s.blocks = false;
        SECTIONS.put(key(s.x, s.y, s.z), section); // what changes while it is being built must be seen as well
    }

    // ---- built

    /** From the threads that build, by the place of the section: it is built once at a time. */
    private static final Map<Long, Seen> SEEN = new ConcurrentHashMap<>();
    private static final ThreadLocal<Seen> WORK = new ThreadLocal<>();
    /** Asked for with every block that changes. This map mixes the key itself: the hash of a Long would not. */
    private static final Long2ObjectOpenHashMap<DrawnSection> SECTIONS = new Long2ObjectOpenHashMap<>();
    private static int quads;
    private static long built, compared, stale, spent, worst;

    private static long key(int x, int y, int z) {
        return ((long) x & 0xFFFFFF) << 40 | ((long) z & 0xFFFFFF) << 16 | y & 0xFFFF;
    }

    /** Asked by any thread: is it worth looking at all. */
    public static boolean wanted() {
        return Blackbox.collects(Category.RENDER, Level.DEBUG);
    }

    static void begins(Seen seen, long began) {
        seen.began = began;
        WORK.set(seen);
        SEEN.put(key(seen.x, seen.y, seen.z), seen);
    }

    /** A thread is about to build a section from these arrays. */
    public static void seen(int x, int y, int z, int[] ids, byte[] metas, byte[] light, int side, int margin, long tick) {
        long began = System.nanoTime();
        Seen seen = new Seen(x, y, z, ids, metas, light, side, margin);
        seen.tick = tick;
        begins(seen, began);
    }

    /** It is ready, but for what only the game thread can do. */
    public static void meshed() {
        Seen seen = WORK.get();
        if (seen == null) return;
        WORK.remove();
        seen.nanos = System.nanoTime() - seen.began;
        seen.done = true;
    }

    public static long tick() {
        return Blackbox.recorder() == null ? 0 : Blackbox.recorder().tick();
    }

    /** Vertices for this many sides are on their way to the card. */
    public static void mesh(int sides, Object mesh, Object section) {
        quads += sides;
        if (Blackbox.live() && Blackbox.wantsPlace(Category.RENDER)) Blackbox.observe(() -> Sides.take(mesh, ((DrawnSection) section).blackbox$state()));
    }

    public static void built(DrawnSection section) {
        DrawnSection.State s = section.blackbox$state();
        long key = key(s.x, s.y, s.z);
        Seen seen = SEEN.remove(key);
        int sides = quads;
        quads = 0;
        DrawnSection.State.Asked asked = s.building != null ? s.building : s.asked;
        if (s.building == null) s.asked = null; // built here and now, nothing can have come between
        s.building = null;
        if (!Blackbox.live() || !Blackbox.wants(Category.RENDER, Level.DEBUG)) {
            s.seen = null;
            Sides.drop();
            return;
        }
        long now = Blackbox.recorder().tick();
        boolean first = s.builtAt < 0, air = seen == null && sides == 0;
        if (!air || s.quads != 0) Blackbox.observe(() -> {
            Event e = new Event(Level.DEBUG, "render", "built", name(s)).with("why", first ? "new" : asked == null || asked.why == null ? "other" : asked.why);
            if (asked != null && asked.marks > 0) e.with("marks", asked.marks).with("waited", now - asked.since);
            e.with("sides", sides);
            if (seen != null) e.with("thread", seen.done ? "worker" : "game_after_error").with("us", seen.nanos / 1000).with("seen", seen.tick).with("sum", Integer.toHexString(seen.sum));
            else e.with("thread", "game");
            if (s.told) e.with("was", "stale");
            if (asked != null) e.because(Link.Kind.LATER, asked.cause);
            s.event = Causes.write(e);
            Sides.tell(s, seen);
        });
        built++;
        s.seen = seen;
        s.quads = sides;
        s.builtAt = now;
        s.suspect = s.told = false;
        if (seen != null && s.touched) look(section, s, now + LATER);
    }

    public static void gone(DrawnSection section) {
        DrawnSection.State s = section.blackbox$state();
        long key = key(s.x, s.y, s.z);
        SEEN.remove(key);
        if (SECTIONS.get(key) == section) SECTIONS.remove(key);
        s.seen = null;
        s.due = -1;
        s.asked = s.building = null;
    }

    static String name(DrawnSection.State s) {
        return "section@(" + s.x + "," + s.y + "," + s.z + ")";
    }

    // ---- compared with the world

    /** Light goes on for a while after a block, and the renderer builds only what is in sight, a few in a frame. */
    private static final int LATER = 40, MOST = 4096, TRIES = 512, NANOS = 200_000;
    private static final ArrayDeque<DrawnSection> QUEUE = new ArrayDeque<>();

    private static void look(DrawnSection section, DrawnSection.State s, long due) {
        boolean queued = s.due >= 0;
        s.due = due;
        if (queued) return;
        if (QUEUE.size() >= MOST) QUEUE.poll().blackbox$state().due = -1;
        QUEUE.add(section);
    }

    /** The light of half a section has been written, by whomever. */
    static void lit(int x, int y, int z) {
        if (SECTIONS.isEmpty()) return;
        changed(x, y, z, false);
        changed(x - 1, y, z, false);
        changed(x + 1, y, z, false);
        changed(x, y - 1, z, false);
        changed(x, y + 1, z, false);
        changed(x, y, z - 1, false);
        changed(x, y, z + 1, false);
    }

    /** A block has changed. */
    static void touched(int x, int y, int z) {
        if (!SECTIONS.isEmpty()) changed(x >> 4, y >> 4, z >> 4, true);
    }

    private static void changed(int x, int y, int z, boolean blocks) {
        DrawnSection section = SECTIONS.get(key(x, y, z));
        if (section == null) return;
        DrawnSection.State s = section.blackbox$state();
        s.touched = true;
        s.blocks |= blocks;
        if (s.seen != null) look(section, s, Blackbox.recorder().tick() + LATER);
    }

    static void endTick(World world) {
        long now = Blackbox.recorder().tick(), used = 0;
        for (int tries = Math.min(QUEUE.size(), TRIES); tries > 0 && used < NANOS; tries--) {
            DrawnSection section = QUEUE.poll();
            DrawnSection.State s = section.blackbox$state();
            if (s.due < 0) continue;
            if (s.due > now || section.blackbox$building()) {
                QUEUE.add(section);
                continue;
            }
            s.due = -1;
            // built anew since then; or it will be when it comes into sight, and what changes after that is looked at again
            if (s.seen == null || !s.touched || s.told || section.blackbox$dirty()) continue;
            long start = System.nanoTime();
            compare(world, section, s, now);
            long took = System.nanoTime() - start;
            compared++;
            used += took;
            spent += took;
            worst = Math.max(worst, took);
        }
    }

    private static void compare(World world, DrawnSection section, DrawnSection.State s, long now) {
        Seen.Difference d = s.seen.compare(world, s.blocks);
        if (d == null) {
            s.suspect = false;
            return;
        }
        if (!s.suspect) { // somebody may be writing just now, and tell the renderer when they are done
            s.suspect = true;
            look(section, s, now + LATER);
            return;
        }
        s.told = true;
        stale++;
        Event e = new Event(Level.WARN, "render", "stale", name(s)).with("what", d.blocks ? "blocks" : "light");
        if (d.blocks) e.with("layer", d.y);
        else e.with("at", "(" + d.x + "," + d.y + "," + d.z + ")").with("drawn", d.was).with("now", d.now).with("places", d.places);
        Causes.record(e.with("seen", s.seen.tick).with("age", now - s.builtAt).with("sum", Integer.toHexString(s.seen.sum)).because(Link.Kind.LATER, s.event));
    }

    // ---- entities that are not drawn

    private static boolean drawing;
    private static int drawnEntities, thereEntities;
    private static long lookedAt = -1, frameNumber;

    public static void entitiesBegin(boolean waits) {
        drawing = Blackbox.live();
        if (waits) drawing = false; // for two frames after it has begun anew the game draws nobody
        frameNumber++;
        drawnEntities = 0;
    }

    /** Its picture is being drawn: nobody has stopped it. */
    public static void drew(Entity e) {
        if (!drawing) return;
        drawnEntities++;
        Life.of(e).drawnIn = frameNumber;
    }

    /** Once in a tick everybody is asked why. */
    public static void entitiesEnd(World world, Vec3d from, Culler culler, Minecraft mc) {
        if (!drawing) return;
        drawing = false;
        thereEntities = world.getEntities().size();
        long now = Blackbox.recorder().tick();
        if (now == lookedAt || !Blackbox.wants(Category.RENDER, Level.DEBUG)) return;
        lookedAt = now;
        Blackbox.observe(() -> {
            for (Object o : world.getEntities()) {
                Entity e = (Entity) o;
                Life life = Life.of(e);
                String by = life.drawnIn == frameNumber ? null : who(e, from, culler, mc);
                if (java.util.Objects.equals(by, life.hiddenBy)) continue;
                Event told = new Event(Level.DEBUG, "render", by == null ? "shown" : "hidden", Who.entity(e));
                if (by != null) told.with("by", by).with("dist", Math.sqrt(e.getSquaredDistance(from.x, from.y, from.z)));
                if (life.hiddenBy != null) told.with(by == null ? "wasHiddenBy" : "was", life.hiddenBy).with("ticks", now - life.hiddenSince);
                life.hiddenBy = by;
                life.hiddenSince = now;
                Causes.write(told);
            }
        });
    }

    /** The same questions in the order in which the game and the mods ask them. */
    private static String who(Entity e, Vec3d from, Culler culler, Minecraft mc) {
        if (e == mc.camera && !mc.options.thirdPerson && !mc.camera.isSleeping()) return "first_person";
        if (!e.shouldRender(from)) return "distance";
        if (!e.ignoreFrustumCull && !culler.isVisible(e.boundingBox)) return "out_of_view";
        if (!e.world.isPosLoaded((int) Math.floor(e.x), Math.max(0, Math.min(127, (int) Math.floor(e.y))), (int) Math.floor(e.z))) return "no_chunk";
        try {
            if (HALITE_SEES != null && !e.ignoreFrustumCull) {
                Object halite = HALITE.invoke();
                if (halite != null && !(boolean) HALITE_SEES.invoke(halite, e.boundingBox)) return "halite";
            }
            if (CULLED != null && (boolean) CULLED.invoke((Object) e)) return "entityculling";
        } catch (Throwable t) {
            return "unknown";
        }
        return "unknown";
    }

    private static MethodHandle HALITE, HALITE_SEES, CULLED;
    private static final MethodHandle[] STATS = new MethodHandle[7];

    static {
        MethodHandles.Lookup l = MethodHandles.lookup();
        if (FabricLoader.getInstance().isModLoaded("halite")) try {
            Class<?> renderer = Class.forName("io.github.vinterus.halite.client.render.HaliteWorldRenderer"), stats = Class.forName("io.github.vinterus.halite.client.HaliteStats");
            HALITE = l.findStatic(renderer, "instance", MethodType.methodType(renderer));
            HALITE_SEES = l.findVirtual(renderer, "isEntityVisible", MethodType.methodType(boolean.class, net.minecraft.util.math.Box.class));
            String[] names = {"renderedSections", "visibleSections", "totalSections", "rebuildQueue", "inFlight", "builtThisFrame", "drawCalls"};
            for (int i = 0; i < names.length; i++) STATS[i] = l.findStaticGetter(stats, names[i], int.class);
        } catch (ReflectiveOperationException e) {
            HALITE_SEES = null;
            LoggerFactory.getLogger("Blackbox").warn("This Halite is another one than the recorder knows: {}", e.toString());
        }
        if (FabricLoader.getInstance().isModLoaded("entityculling")) try {
            Class<?> cullable = Class.forName("dev.tr7zw.entityculling.access.Cullable");
            CULLED = l.findVirtual(cullable, "isCulled", MethodType.methodType(boolean.class));
        } catch (ReflectiveOperationException e) {
            LoggerFactory.getLogger("Blackbox").warn("This EntityCulling is another one than the recorder knows: {}", e.toString());
        }
    }

    // ---- frames

    private static final DrawnFrame ROW = new DrawnFrame();

    /** Before the next frame gets its number. */
    static void frame(Minecraft mc) throws Throwable {
        if (STATS[6] != null) {
            ROW.sections = (int) STATS[0].invokeExact();
            ROW.visible = (int) STATS[1].invokeExact();
            ROW.loaded = (int) STATS[2].invokeExact();
            ROW.waiting = (int) STATS[3].invokeExact();
            ROW.building = (int) STATS[4].invokeExact();
            ROW.built = (int) STATS[5].invokeExact();
            ROW.drawCalls = (int) STATS[6].invokeExact();
        }
        ROW.entities = drawnEntities;
        ROW.entitiesInAll = thereEntities;
        ROW.blockEntities = mc.worldRenderer == null ? 0 : mc.worldRenderer.globalBlockEntities.size();
        Blackbox.recorder().drawn(ROW);
    }

    /** Another world: the renderer throws its sections away by itself. */
    static void forget() {
        for (DrawnSection s : QUEUE) s.blackbox$state().due = -1;
        QUEUE.clear();
        SECTIONS.clear();
        SEEN.clear();
        lookedAt = -1;
        why = null;
        cause = 0;
        lighting = false;
    }

    static String price() {
        return String.format(Locale.ROOT, "Render: %d sections built, %d compared with the world afterwards, %.1f us each, the longest %.0f us; %d of them stale", built, compared, spent / 1e3 / Math.max(1, compared), worst / 1e3, stale);
    }
}
