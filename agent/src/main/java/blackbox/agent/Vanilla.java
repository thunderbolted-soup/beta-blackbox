package blackbox.agent;

import blackbox.core.Category;
import blackbox.core.EntityTick;
import blackbox.core.Event;
import blackbox.core.FrameTick;
import blackbox.core.Level;
import blackbox.core.Link;
import blackbox.core.PlayerTick;
import blackbox.core.Recorder;
import blackbox.core.Settings;
import blackbox.core.SkyTick;

import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The plain game's side of the recording: what the mod does in the modded one, in the same rows and events. */
final class Vanilla implements Drive.Teller {
    /** In blocks, as in the mod. */
    private static final double NEAR = 272;

    private final Names names;
    private final Path dir;
    private final Steps steps;

    /** Fields and methods of the game, looked up in the first tick: before that its classes must not be loaded. */
    private Access of;
    private Recorder recorder;
    private Ground ground;
    private Obstacles obstacles;
    private Object mc, world, player;
    private Thread gameThread;
    private boolean recordingTick;
    private long spent;
    private int healing;
    private double askX, askY, askZ;

    private final PlayerTick row = new PlayerTick();
    private final EntityTick entity = new EntityTick();
    private final SkyTick sky = new SkyTick();
    private final FrameTick frame = new FrameTick();
    private Map<Object, EntityTick.Track> tracks = new IdentityHashMap<>();

    /** Why damage would happen now; the innermost is first. */
    private final Deque<Hooks.At> reasons = new ArrayDeque<>();
    private final Deque<Hit> hits = new ArrayDeque<>();
    /** The event that put the player where they are, until they stand on the ground again. */
    private long placed;

    private static final class Hit {
        Object victim;
        Event event;
        int before, reached = -1, asked, depth = 1;
    }

    Vanilla(Names names, Path dir, Steps steps) {
        this.names = names;
        this.dir = dir;
        this.steps = steps;
    }

    void enter(Hooks.At at, Object self, Object[] args) throws Exception {
        if (at == Hooks.At.TICK) {
            beginTick(self);
            return;
        }
        if (Thread.currentThread() != gameThread) return;
        switch (at) {
            case CLOSED:
                close();
                break;
            case FRAME:
                frame((Float) args[0]);
                break;
            case DAMAGE:
                if (recordingTick) hit(self, args[0], (Integer) args[1]);
                break;
            case HEAL:
                healing = of.health.getInt(self);
                break;
            case MOVE:
                if (self != player) break;
                askX += (Double) args[0];
                askY += (Double) args[1];
                askZ += (Double) args[2];
                if (recordingTick && recorder.settings().levels.memory(Category.MOVE).compareTo(Level.DEBUG) >= 0) obstacles.begin(world, player, (Double) args[0], (Double) args[1], (Double) args[2]);
                break;
            case DECORATE:
                if (ground != null) ground.decorating++;
                break;
            case BLOCK:
                break;
            default:
                reasons.push(at);
        }
    }

    void leave(Hooks.At at, Object self, Object[] args, Object result) throws Exception {
        if (Thread.currentThread() != gameThread) return;
        switch (at) {
            case TICK:
                endTick();
                break;
            case CLOSED:
            case FRAME:
                break;
            case MOVE:
                if (self == player && recordingTick) obstacles.end(player, who(player));
                break;
            case HEAL:
                int hp = of.health.getInt(self);
                if (recordingTick && hp != healing) recorder.event(new Event(Level.INFO, "damage", "heal", who(self)).with("amount", args[0]).with("hpBefore", healing).with("hp", hp));
                break;
            case DAMAGE:
                if (!hits.isEmpty()) struck(self, Boolean.TRUE.equals(result));
                break;
            case DECORATE:
                if (ground != null) ground.decorating--;
                break;
            case BLOCK:
                if (ground != null) ground.changed(self, (Integer) args[0], (Integer) args[1], (Integer) args[2]);
                break;
            default:
                reasons.pop();
        }
    }

    // ---- ticks

    private void beginTick(Object game) throws Exception {
        long start = System.nanoTime();
        if (of == null) {
            of = new Access(names);
            mc = game;
            gameThread = Thread.currentThread();
            Map<String, Object> passport = new LinkedHashMap<>();
            passport.put("game", "b1.7.3");
            passport.put("side", "vanilla");
            passport.put("java", System.getProperty("java.version"));
            passport.put("startedMillis", System.currentTimeMillis());
            passport.put("scenario", steps.name);
            passport.put("seed", steps.seed);
            // what is not in this list was not looked at: "it did not happen" would be a lie
            passport.put("records", "player entities sky blocks damage.hit damage.rejected damage.heal damage.death move.step move.boxes system.scenario system.step frames");
            recorder = new Recorder(dir, passport, Settings.defaults(), t -> {
                Agent.say("FAILED, recording stopped: " + t);
                t.printStackTrace();
            });
            obstacles = new Obstacles(of, recorder, this);
        }
        Object now = of.mcWorld.get(mc);
        if (now != world) {
            if (world != null) recorder.worldClosed();
            world = now;
            player = null;
            tracks.clear();
            ground = now == null ? null : new Ground(of, recorder, now);
        }
        Object me = of.mcPlayer.get(mc);
        if (me != player) placed = 0;
        if (me != player) obstacles.meet();
        player = me;
        recordingTick = world != null && player != null && !of.mcPaused.getBoolean(mc);
        if (!recordingTick) return;
        recorder.beginTick();
        reasons.clear();
        hits.clear();
        askX = askY = askZ = 0;
        ground.beginTick(of.x.getDouble(player), of.z.getDouble(player));
        spent = System.nanoTime() - start;
    }

    private void endTick() throws Exception {
        if (!recordingTick) {
            if (recorder != null) recorder.flush();
            return;
        }
        long start = System.nanoTime();
        recordingTick = false;
        if (of.mcWorld.get(mc) != world || of.mcPlayer.get(mc) != player) {
            recorder.endTick();
            return;
        }
        if (of.onGround.getBoolean(player) && of.fall.getFloat(player) == 0) placed = 0;
        me();
        everybody();
        sky.time = (Long) of.getTime.invoke(world);
        sky.rain = of.rain.getFloat(world);
        sky.thunder = of.thunder.getFloat(world);
        sky.darkness = of.darkness.getInt(world);
        sky.flash = of.flash.getInt(world);
        sky.difficulty = of.difficulty.getInt(world);
        recorder.sky(sky);
        ground.endTick();
        recorder.endTick();
        if (!recorder.copiesTaken()) ground.again();
        recorder.spent(spent + System.nanoTime() - start); // without the hooks inside the tick
        ground.truth(recorder.tick());
    }

    private void me() throws Exception {
        row.x = of.x.getDouble(player);
        row.y = of.y.getDouble(player);
        row.z = of.z.getDouble(player);
        row.feetY = of.minY.getDouble(of.box.get(player));
        row.vx = of.vx.getDouble(player);
        row.vy = of.vy.getDouble(player);
        row.vz = of.vz.getDouble(player);
        row.askX = askX;
        row.askY = askY;
        row.askZ = askZ;
        row.yaw = of.yaw.getFloat(player);
        row.pitch = of.pitch.getFloat(player);
        row.fall = of.fall.getFloat(player);
        row.wet = of.wet.getBoolean(player);
        Object input = of.input.get(player);
        row.forward = input == null ? 0 : of.forward.getFloat(input);
        row.sideways = input == null ? 0 : of.sideways.getFloat(input);
        row.sneak = input != null && of.sneaking.getBoolean(input);
        row.jump = of.jumping.getBoolean(player);
        row.hp = of.health.getInt(player);
        row.air = of.air.getInt(player);
        row.fire = of.fire.getInt(player);
        Object inventory = of.inventory.get(player);
        row.slot = of.slot.getInt(inventory);
        Object held = of.selected.invoke(inventory);
        row.item = held == null ? 0 : of.itemId.getInt(held);
        row.dimension = of.dimensionId.getInt(player);
        row.ground = of.onGround.getBoolean(player);
        row.ladder = (Boolean) of.onLadder.invoke(player);
        row.hitWall = of.hitWall.getBoolean(player);
        row.riding = of.vehicle.get(player) != null;
        recorder.player(row);
    }

    private void everybody() throws Exception {
        if (!recorder.beginEntities()) return;
        Map<Object, EntityTick.Track> there = new IdentityHashMap<>();
        double x = of.x.getDouble(player), z = of.z.getDouble(player);
        for (Object e : ((List<?>) of.entities.get(world)).toArray()) {
            if (of.dead.getBoolean(e) || of.playerType.isInstance(e)) continue;
            if (Math.abs(of.x.getDouble(e) - x) <= NEAR && Math.abs(of.z.getDouble(e) - z) <= NEAR) entity(e, there);
        }
        for (Object e : ((List<?>) of.globalEntities.get(world)).toArray()) if (!of.dead.getBoolean(e)) entity(e, there);
        tracks = there;
        recorder.endEntities();
    }

    private void entity(Object e, Map<Object, EntityTick.Track> there) throws Exception {
        EntityTick.Track track = tracks.get(e);
        if (track == null) track = new EntityTick.Track();
        there.put(e, track);
        entity.id = of.id.getInt(e);
        entity.x = of.x.getDouble(e);
        entity.y = of.y.getDouble(e);
        entity.z = of.z.getDouble(e);
        entity.vx = (float) of.vx.getDouble(e);
        entity.vy = (float) of.vy.getDouble(e);
        entity.vz = (float) of.vz.getDouble(e);
        entity.yaw = of.yaw.getFloat(e);
        entity.pitch = of.pitch.getFloat(e);
        entity.fall = of.fall.getFloat(e);
        entity.fire = of.fire.getInt(e);
        entity.ground = of.onGround.getBoolean(e);
        entity.wet = of.wet.getBoolean(e);
        Object vehicle = of.vehicle.get(e);
        entity.riding = vehicle != null;
        entity.vehicle = vehicle == null ? -1 : of.id.getInt(vehicle);
        boolean living = of.livingType.isInstance(e);
        entity.hp = living ? Math.max(0, of.health.getInt(e)) : -1;
        entity.body = living ? of.bodyYaw.getFloat(e) : 0;
        entity.hurt = living ? of.hurtTime.getInt(e) : 0;
        entity.death = living ? of.deathTime.getInt(e) : 0;
        recorder.entity(track, recorder.name(kind(e)), entity);
    }

    private void frame(float partial) throws Exception {
        if (world == null || recorder == null) return;
        frame.nanos = System.nanoTime();
        frame.ticks = of.ticksThisFrame.getInt(of.mcTimer.get(mc));
        frame.partial = partial;
        frame.active = (Boolean) of.windowActive.invoke(null);
        Object screen = of.mcScreen.get(mc);
        frame.screen = screen == null ? "none" : screen.getClass().getName();
        recorder.frame(frame);
    }

    // ---- names

    /** The game has no name for these, or another one than the mod writes. */
    private static final Map<String, String> UNREGISTERED = new LinkedHashMap<>();

    static {
        UNREGISTERED.put("EggEntity", "egg");
        UNREGISTERED.put("FishingBobberEntity", "hook");
        UNREGISTERED.put("LightningEntity", "lightning");
        UNREGISTERED.put("FireballEntity", "fireball");
    }

    private String kind(Object e) throws Exception {
        if (of.playerType.isInstance(e)) return "player";
        String own = UNREGISTERED.get(names.readable(e.getClass()));
        if (own != null) return own;
        Object known = of.getId.invoke(null, e);
        return (known == null ? names.readable(e.getClass()) : known.toString()).toLowerCase(Locale.ROOT);
    }

    String who(Object e) throws Exception {
        return e == null ? "none" : kind(e) + "#" + of.id.getInt(e);
    }

    // ---- damage

    private void hit(Object victim, Object by, int asked) throws Exception {
        Hit outer = hits.peek();
        if (outer != null && outer.victim == victim) { // the player and some mobs pass their own part first
            outer.depth++;
            outer.reached = asked;
            return;
        }
        Hit h = new Hit();
        h.victim = victim;
        h.asked = asked;
        h.before = of.health.getInt(victim);
        h.event = new Event(Level.INFO, "damage", "hit", who(victim)).with("cause", reason(by, asked)).with("by", who(by)).with("asked", asked);
        h.event.id = recorder.reserve();
        if (victim == player && placed != 0 && reasons.peek() == Hooks.At.FALL) h.event.because(Link.Kind.STATE, placed, "position");
        hits.push(h);
    }

    private String reason(Object by, int asked) {
        Hooks.At at = reasons.peek();
        if (at != null) switch (at) {
            case FALL: return "fall";
            case LAVA: return "lava";
            case VOID: return "void";
            case CACTUS: return "cactus";
            case EXPLOSION: return "explosion";
            case BURNING: return "burning";
            case BREATH: return asked == 2 ? "drowning" : "suffocation"; // the only two in LivingEntity.baseTick
            case ARROW:
            case FIREBALL:
            case SNOWBALL:
            case EGG:
            case HOOK: return at.name().toLowerCase(Locale.ROOT);
            case FIRE: return reasons.contains(Hooks.At.LIGHTNING) ? "lightning" : "fire";
            default:
        }
        return by == null ? "unknown" : of.playerType.isInstance(by) ? "player_attack" : "mob_attack";
    }

    private void struck(Object victim, boolean accepted) throws Exception {
        Hit h = hits.peek();
        if (h.victim != victim || --h.depth > 0) return;
        hits.pop();
        int hp = of.health.getInt(victim);
        Event e = h.event;
        if (h.reached >= 0 && h.reached != h.asked) e.with("scaled", h.reached);
        e.with("dealt", h.before - hp).with("hpBefore", h.before).with("hp", hp);
        boolean me = victim == player;
        if (!accepted) {
            e.level = Level.DEBUG;
            e.name = "rejected";
        }
        if (me) e.with("fall", of.fall.getFloat(victim)).with("feetY", of.minY.getDouble(of.box.get(victim)));
        if (accepted && (me || "unknown".equals(e.fields.get("cause")))) e.with("stack", stack());
        e.vital = me && accepted;
        recorder.event(e);
        boolean died = h.before > 0 && hp <= 0;
        if (died) {
            Event death = new Event(Level.INFO, "damage", "death", e.who).because(Link.Kind.CALL, e.id).with("cause", e.fields.get("cause")).with("by", e.fields.get("by"));
            death.vital = me;
            recorder.event(death);
        }
        if (me && accepted) recorder.requestSave(died ? "death" : "damage");
    }

    private String stack() {
        StringBuilder s = new StringBuilder();
        int kept = 0;
        for (StackTraceElement f : new Throwable().getStackTrace()) {
            if (f.getClassName().startsWith("blackbox.") || f.getLineNumber() < 0) continue; // a watched method is there twice, its shell has no number
            if (kept++ == 24) break;
            s.append(kept > 1 ? " < " : "").append(names.readable(f));
        }
        return s.toString();
    }

    // ---- the scenario

    @Override
    public void scenario(Steps steps, boolean inStep) {
        Event e = new Event(Level.INFO, "system", "scenario", "scenario").with("name", steps.name).with("seed", steps.seed).with("world", steps.world).with("print", steps.print).with("inStep", inStep);
        e.vital = true;
        recorder.event(e);
    }

    @Override
    public long step(String what, long at) {
        Event e = new Event(Level.INFO, "system", "step", "scenario").with("what", what).with("at", at);
        e.vital = true;
        long id = recorder.event(e);
        ground.cause = id;
        return id;
    }

    @Override
    public void stepEnds() {
        ground.cause = 0;
    }

    @Override
    public void placed(long step) {
        placed = step;
    }

    @Override
    public void truth(int chunks) {
        ground.wanted = chunks;
    }

    @Override
    public void save(String why) {
        recorder.requestSave(why);
    }

    // ---- the end

    private void close() {
        if (recorder == null) return;
        Agent.say(String.format(Locale.ROOT, "%d ticks, %.0f us of recording at the ends of each", recorder.tick(), recorder.averageMicros()));
        recorder.close();
    }

    void failed(Hooks.At at, Throwable t) {
        Throwable root = t instanceof InvocationTargetException ? t.getCause() : t;
        if (recorder != null && Thread.currentThread() == gameThread) {
            recorder.event(new Event(Level.ERROR, "system", "hook_failed", "blackbox").with("hook", at.name().toLowerCase(Locale.ROOT)).with("error", root.getClass().getSimpleName()));
        }
    }
}
