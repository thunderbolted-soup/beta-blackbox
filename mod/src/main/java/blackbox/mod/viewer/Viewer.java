package blackbox.mod.viewer;

import blackbox.core.BlockContent;
import blackbox.core.Event;
import blackbox.core.PlayerTick;
import blackbox.core.Recording;
import blackbox.core.Reel;
import blackbox.core.Replay;
import blackbox.core.Seek;
import blackbox.core.SkyTick;
import blackbox.mod.viewer.mixin.GameRendererAccess;
import blackbox.mod.viewer.mixin.WorldRendererAccess;
import net.minecraft.client.InteractionManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.Tessellator;
import net.minecraft.entity.Entity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Shows one recording inside the game: docs/adr/0030. Everything here runs on the game thread. The time of a recording
 * is counted in its ticks; between two of them the player glides, as in the game, and the blocks are those of the later one.
 */
public final class Viewer {
    enum View { EYES, BEHIND, FREE }

    static final Logger LOG = LoggerFactory.getLogger("Blackbox viewer");
    static final float[] SPEEDS = {0.1F, 0.25F, 0.5F, 1, 2, 4, 8};
    /** A recording opens so many ticks before what it was saved for. */
    private static final int BEFORE = 60;
    /** For the blocks of the world, in a frame. */
    private static final long LOADING = 14_000_000;

    private static Viewer now;

    private final Minecraft mc;
    private final Screen back;
    private final InteractionManager handsBefore;
    private final boolean thirdPersonBefore, hiddenBefore;
    private final Reel reel;
    private final Recording recording;
    private final Replay replay;
    /** The tick everything is at, and the blocks there. */
    private final Seek seek;
    private final States states;
    final Track track;
    private final Blows blows;
    private final Layers layers;
    final Echo echo;
    final long first, last;
    private final long damage;

    private Scene scene;
    private Cast cast;
    private Puppet me;
    private Eye eye;
    private Integer dimension;
    private long seed;
    private ViewerScreen screen;
    /** Why it has to end with the next frame: in the middle of one nobody can leave. */
    private Throwable failed;

    View view = View.EYES;
    boolean playing;
    float speed = 1;
    private double time;
    /** Somebody draws the bar of time: every frame is another tick, and there will be one more in a moment. */
    boolean dragged;
    /** The tick that is on the screen, and how far the player has come to it from the one before. */
    private long shown = Long.MIN_VALUE;
    private float part = 1;
    private long lastFrame;
    /** How many matrices there are while entities are drawn, asked once in a frame. */
    private int depth;

    private Viewer(Minecraft mc, Screen back, Reel reel) {
        this.mc = mc;
        this.back = back;
        this.reel = reel;
        recording = reel.recording;
        seek = reel.seek();
        replay = seek.world();
        states = new States(replay.names());
        track = new Track(recording);
        blows = new Blows(recording, track, seek);
        layers = new Layers(reel, track);
        echo = new Echo(mc, recording);
        first = recording.firstTick();
        last = recording.lastTick();
        damage = recording.problems.stream().filter(p -> !p.startsWith("too much") && !p.endsWith("are missing")).count();
        time = first;
        handsBefore = mc.interactionManager;
        thirdPersonBefore = mc.options.thirdPerson;
        hiddenBefore = mc.options.hideHud;
        mc.options.hideHud = false;
    }

    // ---- for the hooks

    /** A recording is on the screen, or is just being put there or taken away. */
    public static boolean on() {
        return now != null;
    }

    /** The hand and the item in it belong to the eyes of the player only. */
    public static boolean hand() {
        return now == null || now.view == View.EYES;
    }

    public static float frame(float partial) {
        if (now == null || now.scene == null || now.lost()) return partial;
        try {
            if (now.failed == null) return now.nextFrame();
        } catch (RuntimeException | Error e) {
            now.fail(e);
        }
        Viewer v = now;
        v.close();
        if (v.back instanceof RecordingsScreen) ((RecordingsScreen) v.back).say("blackbox.recordings.stopped");
        return partial;
    }

    /** A recording that cannot be shown is no reason to close the game. */
    void fail(Throwable why) {
        if (failed != null) return;
        LOG.error("The recording cannot be shown any further, at tick {}", shown, why);
        failed = why;
    }

    /**
     * Somebody else has put another world in the place of ours, or none: the game does so when memory runs out. Then the
     * viewer is over, and what is on the screen now is not touched.
     */
    private boolean lost() {
        if (mc.world == scene.world) return false;
        LOG.warn("The recording was taken off the screen by somebody else");
        letGo();
        return true;
    }

    /** Draws an entity in the middle of a frame. One that cannot be drawn is a box from then on. */
    public static void draw(Entity entity, Runnable original) {
        Viewer v = now;
        if (v == null || v.cast == null) {
            original.run();
            return;
        }
        if (v.depth == 0) v.depth = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH);
        try {
            original.run();
        } catch (RuntimeException | LinkageError | StackOverflowError e) {
            if (!v.cast.broken(entity, e)) throw e;
            v.tidy();
        }
    }

    public static void layers() {
        Viewer v = now;
        if (v == null || v.scene == null || v.layers == null) return;
        net.minecraft.entity.LivingEntity c = v.mc.camera;
        try {
            v.layers.draw(v.scene.world, v.shown, v.part, c.lastTickX + (c.x - c.lastTickX) * v.part, c.lastTickY + (c.y - c.lastTickY) * v.part, c.lastTickZ + (c.z - c.lastTickZ) * v.part);
        } catch (RuntimeException | LinkageError e) { // the rest can be watched without them
            LOG.error("The layers cannot be drawn at tick {}, they are off now", v.shown, e);
            Layers.ON.clear();
            v.tidy();
        }
    }

    /** What the layers have to say in words; the block is the one under the pointer. */
    java.util.List<String> said(double right, double up) {
        HitResult hit = Layers.ON.contains(Layers.Layer.CHANGES) ? new Pointer(scene.world, mc.camera, part, right, up).block : null;
        return layers.words(scene.world, shown, hit == null ? null : new int[]{hit.blockX, hit.blockY, hit.blockZ});
    }

    /** Whoever failed has left the drawing in the middle. */
    void tidy() {
        try {
            Tessellator.INSTANCE.draw();
        } catch (IllegalStateException e) {
            // it had not begun
        }
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        for (int left = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH) - depth; left > 0; left--) GL11.glPopMatrix();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDepthMask(true);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glColor4f(1, 1, 1, 1);
    }

    public static void tick() {
        if (now == null || now.scene == null || now.lost()) return;
        if (now.mc.currentScreen == null && now.screen != null) now.mc.setScreen(now.screen); // closed by a key of some mod: there is no other way out
        now.nextTick();
    }

    // ---- coming and going

    static void open(Minecraft mc, Screen back, Reel reel, Happenings happenings, Marks marks, String name) {
        Viewer v = new Viewer(mc, back, reel);
        now = v;
        Culling.rest();
        try {
            mc.interactionManager = new Hands(mc);
            v.time = Math.max(v.beginning(), marks.why() == null ? v.first : marks.why().tick() - BEFORE);
            v.show((long) v.time);
            v.screen = new ViewerScreen(v, happenings, marks, name);
            mc.setScreen(v.screen);
        } catch (RuntimeException | Error e) {
            v.close();
            throw e;
        }
    }

    /** In the first seconds of a game its world is still being copied: they are there, but one begins to watch behind them. */
    private long beginning() {
        long tick = first;
        while (seek.at(tick).world().size() < 250 && tick < Math.min(last, first + 200)) tick += 10;
        return Math.min(last, tick);
    }

    /** Everything as it was before, and back to where we came from. */
    void close() {
        try {
            if (mc.world != null) mc.setWorld(null);
        } finally {
            try {
                mc.setScreen(back); // still as one who watches: the game writes its statistics at every change of the screen
            } finally {
                letGo();
            }
        }
    }

    /** Nothing of ours stays in the game. */
    private void letGo() {
        if (mc.player instanceof Puppet) mc.player = null;
        if (mc.camera instanceof Eye || mc.camera instanceof Puppet) mc.camera = mc.player;
        if (mc.interactionManager instanceof Hands) mc.interactionManager = handsBefore;
        mc.options.thirdPerson = thirdPersonBefore;
        mc.options.hideHud = hiddenBefore;
        mc.paused = false;
        Culling.goOn();
        Pace.left();
        echo.hush();
        try {
            reel.close();
        } catch (java.io.IOException e) {
            LOG.warn("The recording cannot be closed", e);
        }
        scene = null;
        now = null;
    }

    /** The recording is in another world from here on: the game gets a new one. */
    private void enter(int dimension) {
        this.dimension = dimension;
        seed = seed();
        ReplayWorld world = new ReplayWorld(dimension, seed);
        scene = new Scene(world, replay, states);
        mc.player = null;
        mc.setWorld(world, "");
        me = (Puppet) mc.player;
        cast = new Cast(world, me, states.missing);
        Eye before = eye;
        eye = new Eye(world);
        if (before != null) eye.look(before.x, before.y, before.z, before.yaw, before.pitch);
        look(view);
    }

    private long seed() {
        Long known = replay.seed();
        if (known != null) return known;
        for (Event e : recording.events) if (e.category.equals("world") && e.name.equals("open") && e.fields.get("seed") instanceof Number n) return n.longValue();
        return 0;
    }

    /** For old recordings, by the last time the world was opened: a night that was slept through is not seen. */
    private long clock(long tick) {
        Event last = null;
        for (Event e : recording.events) if (e.category.equals("world") && e.name.equals("open") && (last == null || e.tick <= tick)) last = e;
        return last != null && last.fields.get("time") instanceof Number n ? Math.max(0, n.longValue() + tick - last.tick) : 6000;
    }

    // ---- time

    /** The tick on the screen. */
    long shown() {
        return shown;
    }

    double time() {
        return time;
    }

    void go(double to) {
        time = Math.max(first, Math.min(last, to));
    }

    /** The tick one has gone to is there at once, and not with the next frame. */
    void now() {
        long tick = (long) Math.ceil(time);
        part = (float) (time - tick + 1);
        if (tick != shown) show(tick);
    }

    void step(int ticks) {
        playing = false;
        go(shown + ticks);
    }

    void play(boolean on) {
        playing = on;
        if (on && time >= last) time = first;
        if (!on) time = shown;
    }

    void faster(int by) {
        int i = 0;
        while (i < SPEEDS.length - 1 && SPEEDS[i] < speed) i++;
        speed = SPEEDS[Math.max(0, Math.min(SPEEDS.length - 1, i + by))];
    }

    private float nextFrame() {
        Pace.frame();
        long clock = System.nanoTime();
        double passed = Math.min(0.25, (clock - lastFrame) / 1e9);
        lastFrame = clock;
        if (playing) {
            time += passed * 20 * speed;
            if (time >= last) {
                time = last;
                playing = false;
            }
        }
        long tick = (long) Math.ceil(time);
        part = (float) (time - tick + 1);
        if (tick != shown) show(tick);
        echo.follow(shown, playing, speed);
        scene.work(mc.camera.x, mc.camera.z, dragged ? LOADING / 2 : LOADING);
        me.findBed();
        depth = 0;
        return part;
    }

    /** Puts the world and the player to the end of a tick. */
    private void show(long tick) {
        shown = tick;
        long clock = System.nanoTime();
        seek.at(tick).world();
        PlayerTick row = track.empty() ? null : track.at(tick);
        int there = replay.dimension() != null ? replay.dimension() : row != null ? row.dimension : 0;
        if (dimension == null || dimension != there || seed != seed()) {
            clock = Pace.took(Pace.READ, clock);
            enter(there);
            Pace.took(Pace.WORLD, clock);
        } else Pace.took(Pace.READ, clock);
        scene.follow(tick);
        clock = System.nanoTime();
        SkyTick sky = seek.sky(), before = recording.skyAt(tick - 1);
        if (sky == null) scene.world.clock(clock(tick));
        else scene.world.sky(before == null ? sky : before, sky);
        ((WorldRendererAccess) mc.worldRenderer).blackbox$ticks((int) tick); // the clouds
        if (row != null) track.pose(me, tick, states.missing);
        me.damagedSwingDir = blows.side(tick);
        cast.follow(seek.entities(), tick);
        if (sky != null) scene.world.lightningTicksLeft = sky.flash;
        weather();
        Pace.took(Pace.PEOPLE, clock);
    }

    /** Twenty times a second whatever the speed is: what the picture needs, but no time of the recording. */
    private void nextTick() {
        mc.gameRenderer.updateCamera();
        weather();
        if (playing) mc.textureManager.tick();
    }

    /** The drops fall by the time of the recording, and stand still with it. */
    private void weather() {
        ((GameRendererAccess) mc.gameRenderer).blackbox$ticks((int) shown);
    }

    // ---- the camera

    void look(View view) {
        if (view == View.FREE && this.view != View.FREE && me != null) {
            float yaw = me.prevYaw + (me.yaw - me.prevYaw) * part, pitch = me.prevPitch + (me.pitch - me.prevPitch) * part;
            double x = me.prevX + (me.x - me.prevX) * part, y = me.prevY + (me.y - me.prevY) * part, z = me.prevZ + (me.z - me.prevZ) * part;
            if (this.view == View.BEHIND) { // begins where the picture was taken from
                double[] back = direction(yaw, pitch, -4);
                x += back[0];
                y += back[1];
                z += back[2];
            }
            eye.look(x, y, z, yaw, pitch);
        }
        this.view = view;
        mc.options.thirdPerson = view == View.BEHIND;
        mc.camera = view == View.FREE ? eye : me;
    }

    static double[] direction(double yaw, double pitch, double far) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new double[]{-Math.sin(y) * Math.cos(p) * far, -Math.sin(p) * far, Math.cos(y) * Math.cos(p) * far};
    }

    void turn(float yaw, float pitch) {
        if (view != View.FREE) look(View.FREE);
        eye.look(eye.x, eye.y, eye.z, eye.yaw + yaw, Math.max(-90, Math.min(90, eye.pitch + pitch)));
    }

    /** In blocks: to the right, up, and where the camera looks, but level, as one flies in the game. */
    void fly(double right, double up, double ahead) {
        if (view != View.FREE) look(View.FREE);
        double y = Math.toRadians(eye.yaw), sin = Math.sin(y), cos = Math.cos(y);
        eye.look(eye.x - right * cos - ahead * sin, eye.y + up, eye.z - right * sin + ahead * cos, eye.yaw, eye.pitch);
    }

    void put(double x, double y, double z, float yaw, float pitch) {
        if (view != View.FREE) look(View.FREE);
        eye.look(x, y, z, yaw, pitch);
    }

    // ---- for the screen

    /** How many chunks have still to come. */
    int waiting() {
        return scene == null ? 0 : scene.waiting();
    }

    /** The same of those around the camera: without them there is nothing to look at. */
    int waitingNear() {
        return scene == null ? 0 : scene.waiting((int) Math.floor(mc.camera.x) >> 4, (int) Math.floor(mc.camera.z) >> 4, 3);
    }

    /** The place of the player is in the recording at this tick. */
    boolean known() {
        return track.empty() || replay.knows((int) Math.floor(track.at(shown).x) >> 4, (int) Math.floor(track.at(shown).z) >> 4);
    }

    /** Ticks that were lost while recording: first and last of each hole. */
    java.util.List<long[]> holes() {
        return recording.holes();
    }

    /** The one that this tick is in, or null. */
    long[] hole() {
        for (long[] h : recording.holes()) if (h[0] <= shown && shown <= h[1]) return h;
        return null;
    }

    /** The light around the camera was not recorded. */
    boolean guessed() {
        return !scene.lit((int) Math.floor(mc.camera.x) >> 4, (int) Math.floor(mc.camera.z) >> 4);
    }

    /** Entities that are shown as boxes. */
    java.util.Set<String> strangers() {
        return cast.strangers();
    }

    /** Somebody under the pointer. */
    record Pointed(String who, double x, double y) {
    }

    /** From the middle of the picture to its edges -1 to 1. Null when there is nobody. */
    Pointed pointed(double right, double up) {
        Pointer p = new Pointer(scene.world, mc.camera, part, right, up);
        Entity best = null;
        String who = null;
        double nearest = Double.MAX_VALUE;
        for (Cast.Member m : cast.members()) {
            double far = p.meets(between(m.entity));
            if (far < 0 || far >= nearest) continue;
            nearest = far;
            best = m.entity;
            who = m.who;
        }
        if (view != View.EYES && !track.empty()) {
            double far = p.meets(between(me));
            if (far >= 0 && far < nearest) {
                best = me;
                who = track.who(shown);
            }
        }
        if (best == null) return null;
        Box box = between(best);
        double[] at = p.project((box.minX + box.maxX) / 2, box.maxY + 0.2, (box.minZ + box.maxZ) / 2);
        return at == null ? null : new Pointed(who, at[0], at[1]);
    }

    /** From the middle of the picture to its edges -1 to 1, or null when it is behind the camera. */
    double[] project(double[] at) {
        return new Pointer(scene.world, mc.camera, part, 0, 0).project(at[0], at[1], at[2]);
    }

    /** Null when nothing is known to be in it. */
    BlockContent content(int x, int y, int z) {
        return replay.content(x, y, z);
    }

    int block(int x, int y, int z) {
        return scene.world.getBlockId(x, y, z);
    }

    /** What is in the block under the pointer, or null. */
    Inside inside(double right, double up) {
        HitResult hit = new Pointer(scene.world, mc.camera, part, right, up).block;
        return hit == null || content(hit.blockX, hit.blockY, hit.blockZ) == null ? null : new Inside(this, hit.blockX, hit.blockY, hit.blockZ);
    }

    /** Its box where it is drawn, on its way from the tick before. */
    private Box between(Entity e) {
        double left = 1 - part;
        return e.boundingBox.offset((e.lastTickX - e.x) * left, (e.lastTickY - e.y) * left, (e.lastTickZ - e.z) * left);
    }

    /** How many pieces of the file could not be read. */
    long damage() {
        return damage;
    }

    java.util.Set<String> missing() {
        return states.missing;
    }
}
