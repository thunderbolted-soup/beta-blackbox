package blackbox.mod;

import blackbox.core.*;
import blackbox.mod.mixin.EntityAccess;
import blackbox.mod.mixin.LivingEntityAccess;
import blackbox.mod.mixin.MinecraftAccess;
import blackbox.mod.mixin.WorldAccess;
import blackbox.mod.screen.Page;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.util.ScreenScaler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.crash.CrashReport;
import net.minecraft.world.World;
import org.lwjgl.opengl.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Joins the game to the recorder. Every method here runs on the game thread and must not change the game. */
public final class Blackbox {
    private static final Logger LOG = LoggerFactory.getLogger("Blackbox");
    private static final PlayerTick ROW = new PlayerTick();
    private static final FrameTick FRAME = new FrameTick();

    private static Recorder recorder;
    /** What the user wants. {@link Recorder#settings} is the same but for the categories that {@link Faults} has switched off. */
    private static Settings chosen;
    private static World world;
    private static Thread gameThread;
    /**
     * live: events may be recorded, also between ticks. recordingTick: we are inside a recorded tick.
     * watching: live, or in the menus without a world.
     */
    private static boolean live, recordingTick, watching;
    private static double askX, askY, askZ;
    private static long hookNanos, messageUntil, caughtUp = -20;
    private static int caughtTicks;
    private static String message;
    /** The message is about trouble: it is shown even if the user wants no messages. */
    private static boolean needed;

    private Blackbox() {
    }

    public static Recorder recorder() {
        return recorder;
    }

    private static boolean on() {
        return recorder != null && recorder.active();
    }

    /** False on every thread but the game's: Halite and Shineko calculate in the background. */
    static boolean live() {
        return live && recorder.active() && Thread.currentThread() == gameThread;
    }

    /** Like {@link #live}, but also true in the menus: input, screens and the window are recorded there too. */
    static boolean watching() {
        return watching && recorder.active() && Thread.currentThread() == gameThread;
    }

    /** How detailed each category has to be, as numbers of levels; -1 while nothing is recorded. */
    private static final int[] WANTED = new int[Category.values().length];
    private static boolean narrow;
    private static int onlyEntity;
    private static double within;

    private static Levels wantedBy;

    private static void want(boolean live, Levels levels) {
        Levels by = live ? levels : null;
        if (by == wantedBy && WANTED[0] != 0) return;
        wantedBy = by;
        for (Category c : Category.values()) WANTED[c.ordinal()] = live ? levels.collected(c).ordinal() : -1;
        narrow = levels.narrow();
        onlyEntity = levels.entity;
        within = levels.radius * levels.radius;
    }

    /**
     * Whether anybody wants an event like this, on the disk or in memory. Ask before making anything: a "no" costs one
     * comparison, on any thread. TRACE without a place or an entity is wanted only when it is not narrowed.
     */
    public static boolean wants(Category category, Level level) {
        return level.ordinal() <= WANTED[category.ordinal()] && Thread.currentThread() == gameThread && (level != Level.TRACE || !narrow);
    }

    /** Whether TRACE of this is on at all, for whomever. */
    static boolean wantsTrace(Category category) {
        return WANTED[category.ordinal()] >= Level.TRACE.ordinal() && Thread.currentThread() == gameThread;
    }

    /** Whether TRACE is on around the player and nowhere else: what would be too much for a whole world is told there. */
    static boolean wantsPlace(Category category) {
        return wantsTrace(category) && within > 0;
    }

    /** For the threads that build the picture: whether it would be recorded, as far as they can know. */
    static boolean collects(Category category, Level level) {
        return level.ordinal() <= WANTED[category.ordinal()];
    }

    static World world() {
        return world;
    }

    public static boolean wants(Category category, Level level, Entity who) {
        if (level.ordinal() > WANTED[category.ordinal()] || Thread.currentThread() != gameThread) return false;
        return level != Level.TRACE || !narrow || who != null && (who.id == onlyEntity || near(who.x, who.y, who.z));
    }

    public static boolean wants(Category category, Level level, double x, double y, double z) {
        if (level.ordinal() > WANTED[category.ordinal()] || Thread.currentThread() != gameThread) return false;
        return level != Level.TRACE || !narrow || near(x, y, z);
    }

    private static boolean near(double x, double y, double z) {
        Entity me = game().player;
        if (within == 0 || me == null) return false;
        double dx = x - me.x, dy = y - me.boundingBox.minY, dz = z - me.z; // its y is that of the eyes
        return dx * dx + dy * dy + dz * dz <= within;
    }

    static Thread gameThread() {
        return gameThread;
    }

    /** Something of a mod or of Java is not as expected: that part is not recorded, everything else is. */
    static void missing(String what, Throwable why) {
        LOG.warn("Not recorded: {} ({})", what, why.toString());
        Watcher.tell(new Event(Level.WARN, "system", "not_recorded", "blackbox").with("what", what).with("why", why.getClass().getSimpleName()));
    }

    static Minecraft game() {
        return MinecraftAccess.blackbox$instance();
    }

    /** Runs a hook: counted in the price, and a failure costs what it would have told, not the game. */
    static void observe(Runnable look) {
        if (live()) run(look);
    }

    /** The same for what also happens in the menus. */
    static void watch(Runnable look) {
        if (watching()) run(look);
    }

    private static boolean counting;

    /** For a hook that is too frequent for {@link #observe} and has counted its time itself. */
    static void spent(long nanos, String category) {
        if (counting) return;
        hookNanos += nanos;
        Cost.about(category);
        Cost.add(nanos);
    }

    private static void run(Runnable look) {
        if (Faults.skips(look)) return;
        boolean inner = counting; // a hook inside a hook: its time is already in the outer one
        long start = inner ? 0 : System.nanoTime();
        counting = true;
        try {
            look.run();
        } catch (Throwable t) {
            Faults.failed(t, null, look);
        } finally {
            counting = inner;
        }
        if (inner) return;
        long took = System.nanoTime() - start;
        hookNanos += took;
        Cost.add(took);
    }

    /** A piece of the work of every tick. When it fails, the others go on. False: it has failed, or its category is off. */
    private static boolean part(Category category, Runnable work) {
        if (Faults.off(category)) return false;
        try {
            work.run();
            return true;
        } catch (Throwable t) {
            Faults.failed(t, category, null);
            return false;
        }
    }

    // ---- ticks and frames

    public static void beginTick(Minecraft mc) {
        long start = System.nanoTime();
        try {
            if (recorder == null) {
                start();
                start = System.nanoTime(); // starting up is not the price of a tick
            }
            Settings now = Config.current(chosen, mc.currentScreen instanceof Page);
            if (Faults.beginTick() | now != chosen) {
                chosen = now;
                changed(recorder.settings(), now.with(Faults.limit(now.levels)));
            }
            if (mc.world != world) worldChanged(mc.world);
            gameThread = Thread.currentThread();
            live = on() && world != null && mc.player != null && !world.isRemote;
            watching = on() && (world == null || !world.isRemote);
            recordingTick = live && !mc.paused;
            want(live, recorder.settings().levels);
            Causes.beginTick();
            part(Category.INPUT, Inputs::beginTick);
            if (watching) {
                Watcher.beginTick();
                part(Category.SYSTEM, Machine::beginTick);
                part(Category.STAT, Statistics::beginTick);
            }
            if (!live) Chunks.stop();
            else if (!part(Category.WORLD, () -> Chunks.beginTick(world, mc.player))) Chunks.leave(world);
            part(Category.SYSTEM, () -> Guard.beginTick(on() && (world == null || !world.isRemote), recorder.tick()));
            if (recordingTick) {
                recorder.beginTick();
                askX = askY = askZ = 0;
                part(Category.MOVE, () -> Movement.beginTick(mc.player));
                part(Category.INTERACT, Interactions::beginTick);
                part(Category.WORLD, BlockChanges::beginTick);
                part(Category.INTERACT, () -> Inventories.beginTick(mc.player));
                part(Category.SOUND, () -> Sounds.beginTick(world));
                part(Category.RENDER, Effects::beginTick);
            }
            String trouble = recorder.takeTrouble();
            if (trouble != null) LOG.warn("Recording goes on, but {}", withoutPaths(trouble));
            String saved = recorder.takeSaved();
            if (saved != null) {
                newest = saved;
                LOG.info("Saved {}", saved);
                show(saved.contains("_demo") ? "blackbox.hud.demoSaved" : "blackbox.hud.saved");
            }
        } catch (Throwable t) {
            Faults.failed(t, null, null);
        }
        hookNanos += System.nanoTime() - start;
    }

    public static void endTick(Minecraft mc) {
        long start = System.nanoTime();
        try {
            if (recordingTick && mc.player != null && mc.world == world) {
                part(Category.INTERACT, Inventories::endTick);
                part(Category.INTERACT, () -> Interactions.endTick(mc));
                part(Category.MOVE, () -> Movement.endTick(mc.player));
                long mark = System.nanoTime();
                part(Category.MOVE, () -> Surroundings.endTick(mc.player));
                mark = Cost.part("move", mark);
                part(Category.RENDER, Effects::endTick);
                Cost.part("render", mark);
                part(Category.FIELD, () -> Fields.endTick(mc));
                there(mc);
            } else if (recordingTick && mc.player != null) { // through a portal, or back from the dead: at its end the tick is in the other world
                worldChanged(mc.world);
                if (!mc.world.isRemote) {
                    if (!part(Category.WORLD, () -> Chunks.beginTick(world, mc.player))) Chunks.leave(world);
                    there(mc);
                }
            } else if (watching()) {
                recorder.flush();
            }
        } catch (Throwable t) {
            Faults.failed(t, null, null);
        }
        if (recordingTick) {
            long rest = System.nanoTime() - start;
            recorder.spent(hookNanos + rest);
            Cost.tick(hookNanos + rest);
        }
        recordingTick = false;
        hookNanos = 0;
    }

    /** How everything is at the end of the tick. */
    private static void there(Minecraft mc) {
        fill(mc.player);
        recorder.player(ROW);
        long mark = System.nanoTime();
        if (!part(Category.ENTITY, () -> Herd.endTick(world))) recorder.nobody();
        mark = Cost.part("entity", mark);
        part(Category.WORLD, () -> Lights.sky(recorder, world));
        part(Category.WORLD, () -> Mechanics.endTick(world));
        mark = System.nanoTime();
        part(Category.RENDER, () -> Renders.endTick(world));
        mark = Cost.part("render", mark);
        if (!part(Category.WORLD, Chunks::endTick)) Chunks.again(world);
        Cost.part("world", mark);
        recorder.endTick();
        if (!recorder.copiesTaken()) Chunks.again(world);
    }

    private static void fill(ClientPlayerEntity p) {
        ROW.x = p.x;
        ROW.y = p.y;
        ROW.z = p.z;
        ROW.feetY = p.boundingBox.minY;
        ROW.vx = p.velocityX;
        ROW.vy = p.velocityY;
        ROW.vz = p.velocityZ;
        ROW.askX = askX;
        ROW.askY = askY;
        ROW.askZ = askZ;
        ROW.yaw = p.yaw;
        ROW.pitch = p.pitch;
        ROW.fall = ((EntityAccess) p).blackbox$fallDistance();
        ROW.wet = ((EntityAccess) p).blackbox$inWater();
        ROW.forward = p.input == null ? 0 : p.input.movementForward;
        ROW.sideways = p.input == null ? 0 : p.input.movementSideways;
        ROW.jump = ((LivingEntityAccess) p).blackbox$jumping();
        ROW.sneak = p.input != null && p.input.sneaking;
        ROW.hp = p.health;
        ROW.air = p.air;
        ROW.fire = p.fireTicks;
        ROW.slot = p.inventory.selectedSlot;
        ItemStack held = p.inventory.getSelectedItem();
        ROW.item = held == null ? 0 : held.itemId;
        ROW.dimension = p.dimensionId;
        ROW.ground = p.onGround;
        ROW.ladder = p.isOnLadder();
        ROW.hitWall = p.horizontalCollision;
        ROW.riding = p.vehicle != null;
    }

    public static void frame(int ticks, float partial) {
        try {
            looked(ticks, partial);
        } catch (Throwable t) {
            Faults.failed(t, null, null);
        }
    }

    private static void looked(int ticks, float partial) {
        part(Category.RENDER, Window::frame);
        part(Category.SYSTEM, () -> Machine.frame(ticks));
        if (!on() || world == null || world.isRemote) return;
        long start = System.nanoTime();
        Minecraft mc = MinecraftAccess.blackbox$instance();
        if (ticks > 1 && !mc.paused && FRAME.nanos != 0) catchUp(ticks, start - FRAME.nanos);
        FRAME.nanos = start;
        FRAME.ticks = ticks;
        FRAME.partial = partial;
        FRAME.active = Window.active();
        FRAME.screen = mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getName();
        part(Category.RENDER, () -> {
            try {
                Renders.frame(mc);
            } catch (Throwable t) {
                throw new IllegalStateException(t);
            }
        });
        recorder.frame(FRAME);
        hookNanos += System.nanoTime() - start;
    }

    /** The game counts several ticks in a row after a stall. At a low frame rate it never stops, so once a second is enough. */
    private static void catchUp(int ticks, long nanos) {
        if (!live() || recorder.tick() - caughtUp < 20 && ticks <= caughtTicks) return;
        caughtUp = recorder.tick();
        caughtTicks = ticks;
        recorder.event(new Event(Level.WARN, "system", "catch_up", "game").with("ticks", ticks).with("ms", nanos / 1_000_000));
    }

    // ---- what happens in a tick

    /** Entity.move of the local player. */
    public static void moveAsked(Entity e, double dx, double dy, double dz) {
        if (recordingTick && Movement.isMe(e)) {
            askX += dx;
            askY += dy;
            askZ += dz;
        }
    }

    private static final Pattern MERGED = Pattern.compile("^[A-Za-z]+\\$[a-z0-9]{6}\\$([a-z0-9_-]+)\\$");

    /** Who called, nearest first, and which mods have code on the way (Mixin puts their id into the method name). */
    static void stack(Event e) {
        trace(e, withoutUs(new Throwable().getStackTrace()));
    }

    private static StackTraceElement[] withoutUs(StackTraceElement[] calls) {
        return Arrays.stream(calls).filter(f -> !f.getClassName().startsWith("blackbox.")
                && !f.getMethodName().contains("$blackbox$")).toArray(StackTraceElement[]::new);
    }

    static void trace(Event e, StackTraceElement[] frames) {
        StringBuilder calls = new StringBuilder();
        Set<String> mods = new TreeSet<>();
        int kept = 0;
        for (StackTraceElement f : frames) {
            if (f.getMethodName().contains("mixinextras$")) continue;
            Matcher m = MERGED.matcher(f.getMethodName());
            if (m.find()) {
                mods.add(m.group(1));
            }
            if (kept++ == 24) break;
            if (kept > 1) calls.append(" < ");
            calls.append(f.getClassName().replace("net.minecraft.", "")).append('.').append(f.getMethodName());
        }
        e.with("mods", mods.isEmpty() ? "none" : String.join("+", mods)).with("stack", calls);
    }

    private static void worldChanged(World now) {
        World old = world;
        world = now; // whatever fails below is not tried again
        Faults.forget();
        if (old != null) {
            Guard.tellAll();
            if (now == null || ((WorldAccess) now).blackbox$storage() != ((WorldAccess) old).blackbox$storage()) recorder.stopDemo(); // the Nether belongs to the same world
            if (on() && !old.isRemote) Statistics.list("end");
            if (on() && !old.isRemote) recorder.event(new Event(Level.INFO, "world", "close", "world"));
            recorder.worldClosed();
            Inventories.forget();
            Interactions.forget();
            BlockChanges.forget();
            Mechanics.forget();
            Explosions.forget();
            Renders.forget();
            GlState.forget();
            Sounds.forget();
            Herd.forget();
            Statistics.forget();
            Surroundings.forget();
            Effects.forget();
            Fields.forget();
            Chunks.stop();
            if (now == null) Movement.forget();
        }
        Chunks.only(now);
        if (now != null && on()) {
            if (now.isRemote) LOG.info("Multiplayer worlds are not recorded yet");
            else {
                recorder.worldBegins(now.dimension.id, now.getSeed()); // also when nobody wants the blocks
                recorder.tellLevels();
                for (String problem : Config.PROBLEMS) recorder.event(new Event(Level.WARN, "ui", "config_broken", "file").with("problem", problem));
                Config.PROBLEMS.clear();
                recorder.event(new Event(Level.INFO, "world", "open", "world").with("seed", now.getSeed())
                    .with("time", now.getTime()).with("dimension", now.dimension.id).with("difficulty", game().options.difficulty)
                    .with("spawn", now.getSpawnPos().x + "," + now.getSpawnPos().y + "," + now.getSpawnPos().z)
                    .with("rain", now.getProperties().getRaining()).with("thunder", now.getProperties().getThundering()));
                Statistics.list("start");
                Machine.loading();
            }
        }
    }

    // ---- saving and showing

    /** The settings act from here on. Every change is an event, whatever the levels say. */
    private static void changed(Settings old, Settings now) {
        boolean before = on();
        if (before) tellChanges(old, now);
        recorder.settings(now);
        if (!before && on()) tellChanges(old, now);
        Config.by = "program";
    }

    private static void tellChanges(Settings old, Settings now) {
        if (world == null || world.isRemote) return;
        now.values.forEach((name, value) -> {
            if (value.equals(old.values.get(name))) return;
            Event e = new Event(Level.INFO, "ui", "config", "player").with("setting", name).with("from", old.values.get(name))
                    .with("to", value).with("by", Config.by);
            e.vital = true;
            recorder.event(e);
        });
    }

    /** A moment that nobody asked for by hand, if the user wants such ones. */
    static void autosave(String reason) {
        Settings s = recorder.settings();
        boolean wanted = switch (reason) {
            case "damage" -> s.saveOnDamage;
            case "death" -> s.saveOnDeath;
            case "jump" -> s.saveOnJump;
            case "thread" -> s.saveOnThreads;
            case "crash" -> s.saveOnCrash;
            default -> true;
        };
        if (wanted) save(reason);
    }

    /** Why nothing can be recorded now, as a key of the dictionary, or null. */
    public static String obstacle() {
        if (recorder == null || recorder.failed()) return "blackbox.state.failed";
        if (!recorder.settings().recording) return "blackbox.state.off";
        return world == null ? "blackbox.state.noWorld" : world.isRemote ? "blackbox.state.remote" : null;
    }

    public static void toggleDemo() {
        if (recorder.demoTicks() >= 0) recorder.stopDemo();
        else if (recorder.startDemo()) show("blackbox.hud.demo");
    }

    private static String asked;

    /** The tick at which somebody last asked for a moment. */
    private static long savedAt;
    private static String newest;

    /** From the menu: half a minute or more has been played since the last moment, and all of that is still in the black box. */
    public static boolean unsaved() {
        return recorder != null && !recorder.failed() && recorder.settings().recording && world == null && recorder.tick() - savedAt > 600;
    }

    /** The same, without a world. {@link #newest} tells when it is there. */
    public static boolean saveNow(String reason) {
        if (!unsaved()) return false;
        newest = null;
        savedAt = recorder.tick();
        recorder.saveNow(reason);
        return true;
    }

    /** The moment that has just been saved, once. */
    public static java.nio.file.Path newest() {
        String name = newest;
        newest = null;
        return name == null ? null : FabricLoader.getInstance().getGameDir().resolve("blackbox/moments").resolve(name);
    }

    public static void save(String reason) {
        if (!on() || world == null) return;
        boolean first = !recorder.savePending();
        if (first) show("blackbox.hud.saving");
        if (first || !reason.equals(asked)) observe(() -> Causes.record(new Event(Level.INFO, "system", "save", "player").with("reason", reason))); // a mark on the bar of time
        asked = reason;
        savedAt = recorder.tick();
        recorder.requestSave(reason);
        if (recorder.settings().screenshots) Shots.want(reason, first, recorder.tick());
        recorder.hold(Shots.waiting());
    }

    /** End of a frame: the finished picture is still in the back buffer. */
    public static void afterFrame(Minecraft mc) {
        if (live()) GlState.endFrame();
        if (Smalls.wanted()) Smalls.afterFrame(mc, Screens.secretVisible());
        if (!on() || !Shots.waiting() || Faults.off(Category.SYSTEM)) return;
        try {
            if (Screens.secretVisible()) Shots.refuse();
            Shots.afterFrame(mc);
            recorder.hold(Shots.waiting());
        } catch (Throwable t) {
            Faults.failed(t, Category.SYSTEM, null);
        }
    }

    /** Three seconds on the screen. */
    static void show(String key, Object... args) {
        message = Words.get(key, args);
        needed = key.equals("blackbox.hud.failed") || key.startsWith("blackbox.hud.part") || key.startsWith("blackbox.state.");
        messageUntil = System.currentTimeMillis() + 3000;
    }

    public static void drawMessage(Minecraft mc) {
        if (Shots.clean()) return;
        boolean wanted = Config.MAIN.messages;
        if (wanted && on()) DemoMark.draw(mc, recorder.demoTicks());
        if (message == null || !wanted && !needed) return;
        if (System.currentTimeMillis() > messageUntil) {
            message = null;
            return;
        }
        int width = new ScreenScaler(mc.options, mc.displayWidth, mc.displayHeight).getScaledWidth();
        mc.textRenderer.drawWithShadow(message, (width - mc.textRenderer.getWidth(message)) / 2, 20, 0xFFFFFF);
    }

    /** The game is dying: there will be no more ticks, and the folder of this session may be the last thing written. */
    public static void crashed(CrashReport report) {
        if (!on()) return;
        try {
            Guard.tellAll();
            Throwable root = report.exception;
            while (root.getCause() != null) root = root.getCause();
            boolean secret = Screens.secretVisible(); // the message may repeat what was typed
            Event e = new Event(Level.ERROR, "system", "crash", "game").with("what", report.description)
                    .with("error", secret ? report.exception.getClass().getName() : withoutPaths(report.exception.toString()));
            if (root != report.exception) e.with("root", secret ? root.getClass().getName() : withoutPaths(root.toString()));
            StackTraceElement[] calls = root.getStackTrace();
            boolean ours = calls.length > 0 && calls[0].getClassName().startsWith("blackbox.");
            trace(e, ours ? calls : withoutUs(calls)); // our hooks are on the way everywhere, that is not our doing
            Causes.record(e);
            recorder.stopDemo();
            if (recorder.settings().saveOnCrash) recorder.saveNow("crash");
            else recorder.worldClosed();
        } catch (Throwable t) {
            LOG.error("The crash is not recorded", t);
        }
    }

    /** A path would give away the name of the Windows user. */
    static String withoutPaths(String s) {
        String home = System.getProperty("user.home");
        return s.replace(home, "~").replace(home.replace('\\', '/'), "~");
    }

    // ---- life of the recorder

    private static void start() {
        Path dir = FabricLoader.getInstance().getGameDir().resolve("blackbox");
        chosen = Config.current(null, false);
        recorder = new Recorder(dir, passport(), chosen, Blackbox::stopped);
        Journal.start();
        Watcher.start();
        LOG.info("Recording to {}", FabricLoader.getInstance().getGameDir().relativize(dir));
    }

    public static void shutdown() {
        if (recorder == null) return;
        try {
            if (world != null) worldChanged(null);
        } catch (Throwable t) {
            LOG.error("The end of the recording is not whole", t);
        }
        LOG.info("Average cost on the game thread: {} us per tick", String.format(Locale.ROOT, "%.1f", recorder.averageMicros()));
        LOG.info("Of it by category: {}", Cost.inAll());
        LOG.info("The writer thread: {} us of processor per tick", String.format(Locale.ROOT, "%.0f", recorder.writerMicros()));
        LOG.info(Shots.price());
        LOG.info(Chunks.price());
        LOG.info(Lights.price());
        LOG.info(Renders.price());
        LOG.info(Smalls.price());
        recorder.close(2_000); // the window is still open here, and a slow disk is no reason to freeze it
    }

    /** The recorder itself is broken, or its writer: there is nothing to record with until the game is started again. */
    private static void stopped(Throwable t) {
        LOG.error("Recording stopped, the game goes on", t);
        show("blackbox.hud.failed");
        live = recordingTick = watching = false;
        want(false, Levels.NORMAL);
    }

    /** What is running. No user name, no paths. */
    private static Map<String, Object> passport() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("game", "b1.7.3");
        p.put("java", System.getProperty("java.version"));
        p.put("startedMillis", System.currentTimeMillis());
        Map<String, Object> mods = new TreeMap<>();
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            if (mod.getContainingMod().isPresent() || mod.getMetadata().getType().equals("builtin")) continue;
            String about = mod.getMetadata().getVersion().getFriendlyString();
            try {
                Path jar = mod.getOrigin().getPaths().get(0);
                if (Files.isRegularFile(jar)) {
                    byte[] md5 = MessageDigest.getInstance("MD5").digest(Files.readAllBytes(jar));
                    about += " md5:" + HexFormat.of().formatHex(md5);
                }
            } catch (Exception e) {
                about += " md5:unknown";
            }
            mods.put(mod.getMetadata().getId(), about);
        }
        p.put("mods", mods);
        Passport.fill(p);
        return p;
    }
}
