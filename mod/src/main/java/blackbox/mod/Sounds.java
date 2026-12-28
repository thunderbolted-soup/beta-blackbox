package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import blackbox.mod.mixin.SoundManagerAccess;
import blackbox.mod.mixin.SoundSystemAccess;
import blackbox.mod.mixin.WorldAccess;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.event.listener.GameEventListener;
import paulscode.sound.Library;
import paulscode.sound.SoundSystem;

import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * What was heard, and why the rest was not. The world tells its listeners about every sound, near or far. The renderer
 * is a listener too, and it passes the near ones on to the sound system. Ours stands behind it and sees what came of it.
 *
 * <p>Only looks on: nothing here is asked of the sound system but whether a song still plays, as the game itself does.
 */
public final class Sounds {
    /** Hears further than this only what is louder than 1. */
    private static final float REACH = 16;
    private static final Set<String> CONSTANT = Set.of("ambient.weather.rain", "liquid.water", "liquid.lava", "fire.fire", "portal.portal", "minecart.base");

    /** What became of the sound that is being passed on right now. */
    private static final class Attempt {
        String file, source;
        float gain;
        boolean played;
    }

    private static Attempt attempt, answered;
    /** The world of this recording, and the one our listener stands in. */
    private static World world, attached;
    private static Entity maker;
    private static int worldDepth;
    private static final Set<String> MISSING = new HashSet<>();

    // the sound system names its sources sound_0 .. sound_255 and starts over
    private static final long[] SOURCES = new long[256];
    private static final String[] SOURCE_NAMES = new String[256];

    private Sounds() {
    }

    // ---- the listener

    private static final GameEventListener LISTENER = new GameEventListener() {
        @Override
        public void playSound(String sound, double x, double y, double z, float volume, float pitch) {
            Attempt a = answered;
            answered = null;
            heard(sound, x, y, z, volume, pitch, a);
        }

        @Override
        public void playStreaming(String stream, int x, int y, int z) {
            Attempt a = answered;
            answered = null;
            if (stream != null) record(stream, x, y, z, a);
        }

        @Override
        public void worldEvent(PlayerEntity player, int event, int x, int y, int z, int data) {
        }

        @Override
        public void blockUpdate(int x, int y, int z) {
        }

        @Override
        public void setBlocksDirty(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        }

        @Override
        public void addParticle(String particle, double x, double y, double z, double velocityX, double velocityY, double velocityZ) {
        }

        @Override
        public void notifyEntityAdded(Entity entity) {
        }

        @Override
        public void notifyEntityRemoved(Entity entity) {
        }

        @Override
        public void notifyAmbientDarknessChanged() {
        }

        @Override
        public void updateBlockEntity(int x, int y, int z, BlockEntity blockEntity) {
        }
    };

    /** Last in the list, or the answer of the sound system would come after the question. */
    private static void attach(World now) {
        if (attached != null && attached != now) attached.removeEventListener(LISTENER);
        attached = now;
        if (now == null) return;
        List<?> all = ((WorldAccess) now).blackbox$eventListeners();
        if (!all.isEmpty() && all.get(all.size() - 1) == LISTENER) return;
        all.remove(LISTENER);
        now.addEventListener(LISTENER);
    }

    private static boolean absent;

    /** For tests: the world with us and without us. */
    public static void listen(boolean on) {
        absent = !on;
        attach(on ? world : null);
    }

    static void beginTick(World now) {
        worldDepth = 0;
        maker = null;
        attempt = answered = null;
        if (now != world) {
            world = now;
            MISSING.clear();
            status = null;
        }
        attach(absent ? null : now);
        long tick = Blackbox.recorder().tick();
        if (tick % 200 == 1 || status == null) status();
        if (tick % 20 == 0) songs();
        drain();
    }

    static void forget() {
        attach(null);
        world = null;
    }

    // ---- from the world down to the sound system

    public static void worldSound(Entity by, boolean begins) {
        worldDepth += begins ? 1 : -1;
        maker = begins ? by : null;
        answered = null;
    }

    /** Around SoundManager.playSound and playStreaming. */
    public static Object asked() {
        if (!Blackbox.live()) return null;
        answered = null;
        return attempt = new Attempt();
    }

    public static void answered(Object asked, String id, double x, double y, double z, float volume, float pitch, boolean placed) {
        Attempt a = (Attempt) asked;
        attempt = null;
        if (a == null) return;
        if (worldDepth > 0) answered = a; // our listener is next
        else if (placed) heard(id, x, y, z, volume, pitch, a);
        else plain(id, volume, pitch, a);
    }

    public static void answeredStream(Object asked) {
        attempt = null;
        answered = (Attempt) asked;
    }

    public static void source(String name, String file) {
        if (attempt == null || !Blackbox.live()) return;
        attempt.source = name;
        attempt.file = file;
    }

    public static void gain(String name, float gain) {
        if (attempt != null && Blackbox.live() && name != null && name.equals(attempt.source)) attempt.gain = gain;
    }

    public static void play(String name) {
        if (attempt != null && Blackbox.live() && name != null && name.equals(attempt.source)) attempt.played = true;
    }

    // ---- events

    /** Steps, water, rain and the tapping of a pickaxe go on all the time. Placing and breaking use the same names, but louder. */
    private static Level level(String id, float volume) {
        return id.startsWith("step.") && volume < 0.5F || CONSTANT.contains(id) ? Level.DEBUG : Level.INFO;
    }

    private static void heard(String id, double x, double y, double z, float volume, float pitch, Attempt a) {
        if (id == null || !Blackbox.live()) return;
        Entity ear = Blackbox.game().camera;
        double dist = ear == null ? -1 : Math.sqrt(ear.getSquaredDistance(x, y, z)), reach = volume > 1 ? REACH * volume : REACH;
        boolean far = dist < 0 || dist >= reach;
        Level usual = level(id, volume);
        if (far) usual = usual == Level.INFO ? Level.DEBUG : Level.TRACE;
        String why = a != null && a.played ? null : far ? "far" : a == null ? "not_passed_on" : silence(volume);
        boolean first = "no_file".equals(why) && MISSING.add(id);
        Level level = first ? Level.WARN : usual;
        if (!Blackbox.wants(Category.SOUND, level, x, y, z)) return;
        Entity by = maker;
        Blackbox.observe(() -> {
            String who = by != null ? Who.entity(by) : Who.block(world, MathHelper.floor(x), MathHelper.floor(y), MathHelper.floor(z));
            Event e = new Event(level, "sound", "play", who).with("name", id).with("at", Who.at(x, y, z)).with("vol", volume).with("pitch", pitch)
                    .with("dist", dist).with("reach", reach);
            if (id.startsWith("ambient.")) e.who = "world";
            outcome(e, why, a, dist, reach);
            remember(Causes.record(e), id, a);
        });
    }

    private static void outcome(Event e, String why, Attempt a, double dist, double reach) {
        if (why == null && a.gain <= 0) why = "muted";
        if (why == null && dead) why = "no_sound_system";
        e.with("heard", why == null);
        if (why != null) e.with("why", why);
        else e.with("loud", reach <= 0 ? a.gain : a.gain * Math.max(0, 1 - dist / reach)); // fades in a straight line
        if (a != null && a.file != null) e.with("file", a.file);
    }

    private static void remember(long event, String id, Attempt a) {
        int n = number(a == null ? null : a.source);
        if (n < 0) return;
        SOURCES[n] = event;
        SOURCE_NAMES[n] = id;
    }

    private static int number(String source) {
        if (source == null || !source.startsWith("sound_")) return -1;
        try {
            return Integer.parseInt(source.substring(6)) & 255;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Buttons and the portal: they come from nowhere. */
    private static void plain(String id, float volume, float pitch, Attempt a) {
        String why = a.played ? null : silence(1);
        boolean first = "no_file".equals(why) && MISSING.add(id);
        Blackbox.observe(() -> {
            Event e = new Event(first ? Level.WARN : Level.INFO, "sound", "play", "screen").with("name", id).with("vol", volume).with("pitch", pitch);
            outcome(e, why, a, 0, 0);
            remember(Causes.record(e), id, a);
        });
    }

    /** The checks of SoundManager.playSound in its own order. */
    private static String silence(float volume) {
        if (!SoundManagerAccess.blackbox$started()) return "sound_system_off";
        if (Blackbox.game().options.soundVolume == 0) return "volume_is_0";
        return volume <= 0 ? "made_silent" : "no_file";
    }

    private static void record(String disc, int x, int y, int z, Attempt a) {
        Blackbox.observe(() -> {
            boolean played = a != null && a.played;
            String why = played ? null : a == null ? "not_passed_on" : silence(1);
            Entity ear = Blackbox.game().camera;
            double dist = ear == null ? -1 : Math.sqrt(ear.getSquaredDistance(x, y, z)), reach = REACH * 4;
            Event e = new Event("no_file".equals(why) && MISSING.add(disc) ? Level.WARN : Level.INFO, "sound", "record", Who.block(world, x, y, z)).with("name", disc)
                    .with("dist", dist).with("reach", reach);
            outcome(e, why, a, dist, reach);
            long id = Causes.record(e);
            if (played) started("streaming", disc, id);
        });
    }

    // ---- music: one song and one record at a time

    private static final String[] CHANNELS = {"BgMusic", "streaming"};
    private static final String[] SONG = new String[2];
    private static final long[] SONG_EVENT = new long[2], SONG_TICK = new long[2];

    private static int channel(String source) {
        return CHANNELS[0].equals(source) ? 0 : CHANNELS[1].equals(source) ? 1 : -1;
    }

    private static void started(String source, String song, long event) {
        int n = channel(source);
        if (n < 0) return;
        SONG[n] = song;
        SONG_EVENT[n] = event;
        SONG_TICK[n] = Blackbox.recorder().tick();
    }

    /** Any mod that plays its own song passes here too. */
    public static void music(String source, String file) {
        Blackbox.observe(() -> started(source, file, Causes.record(new Event(Level.INFO, "sound", "music", "game").with("name", file)
                .with("volume", Blackbox.game().options.musicVolume).with("heard", Blackbox.game().options.musicVolume > 0 && !dead))));
    }

    public static void stop(String source) {
        int n = channel(source);
        if (n >= 0 && SONG[n] != null && Blackbox.live()) Blackbox.observe(() -> over(n, "stopped"));
    }

    private static void over(int n, String how) {
        Causes.record(new Event(Level.INFO, "sound", n == 0 ? "music_end" : "record_end", "game").with("name", SONG[n]).with("how", how)
                .with("ticks", Blackbox.recorder().tick() - SONG_TICK[n]).because(Link.Kind.LATER, SONG_EVENT[n]));
        SONG[n] = null;
    }

    private static void songs() {
        SoundSystem system = SoundManagerAccess.blackbox$soundSystem();
        for (int n = 0; n < 2; n++) {
            // a song needs a moment to be opened and is not playing until then
            if (SONG[n] != null && system != null && Blackbox.recorder().tick() - SONG_TICK[n] > 100 && !system.playing(CHANNELS[n])) over(n, "played_out");
        }
    }

    // ---- the sound system itself

    private static String status;
    /** It is there but makes no sound: the library that does nothing is what is left when all others have failed. */
    private static boolean dead;

    private static void status() {
        Minecraft mc = Blackbox.game();
        boolean on = SoundManagerAccess.blackbox$started();
        SoundSystem system = SoundManagerAccess.blackbox$soundSystem();
        Library library = system == null ? null : ((SoundSystemAccess) system).blackbox$library(); // currentLibrary() is never filled in
        boolean wanted = mc.options.soundVolume != 0 || mc.options.musicVolume != 0;
        dead = on && (library == null || library.getClass() == Library.class); // initialized() waits for the thread that is reading a file
        String now = dead ? "failed" : on ? "works" : wanted ? "not_started" : "off";
        if (now.equals(status)) return;
        Causes.record(new Event(dead ? Level.WARN : Level.INFO, "sound", "system", "sound").with("state", now)
                .with("library", library == null ? "none" : library.getClass().getSimpleName()).with("sound", mc.options.soundVolume).with("music", mc.options.musicVolume));
        status = now;
    }

    /** From the threads of the sound system. Nothing else of this class may be called from there. */
    private record Message(boolean error, String what, String more) {
    }

    private static final Queue<Message> MESSAGES = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger WAITING = new AtomicInteger();
    private static final Set<String> TOLD = new HashSet<>();

    private static void post(Message m) {
        if (WAITING.get() >= 200) return;
        WAITING.incrementAndGet();
        MESSAGES.add(m);
    }

    /** Any thread. */
    public static void complained(String where, String what) {
        post(new Message(true, String.valueOf(what), String.valueOf(where)));
    }

    /** Any thread. No channel was free; old is null when the new sound itself got none. */
    public static void displaced(String old, String by) {
        post(new Message(false, old, by));
    }

    private static void drain() {
        for (Message m; (m = MESSAGES.poll()) != null; ) {
            WAITING.decrementAndGet();
            if (m.error) {
                boolean first = TOLD.size() < 200 && TOLD.add(m.what);
                Causes.record(new Event(first ? Level.WARN : Level.DEBUG, "sound", "system_error", "sound").with("what", Blackbox.withoutPaths(m.what)).with("where", m.more));
                continue;
            }
            int old = number(m.what), by = number(m.more);
            Event e = new Event(Level.DEBUG, "sound", "displaced", "sound").with("name", old < 0 ? m.what == null ? "the new one" : m.what : SOURCE_NAMES[old])
                    .with("by", by < 0 ? m.more : SOURCE_NAMES[by]);
            if (by >= 0) e.because(Link.Kind.LATER, SOURCES[by]);
            if (old >= 0) e.with("lost", "e" + SOURCES[old]);
            Causes.record(e);
        }
    }
}
