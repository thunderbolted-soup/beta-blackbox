package blackbox.mod.viewer;

import blackbox.core.Event;
import blackbox.core.Recording;
import blackbox.mod.Blackbox;
import blackbox.mod.mixin.SoundManagerAccess;
import blackbox.mod.viewer.mixin.SoundEntryAccess;
import blackbox.mod.viewer.mixin.SoundsViewAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.SoundEntry;
import net.minecraft.entity.Entity;
import paulscode.sound.SoundSystem;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What was heard, heard again from where the camera is: only while the recording goes on, and about as fast as it went.
 * The sources are our own and not those of the game, so that all of them can be silenced at once when it stands still.
 */
final class Echo {
    private static final float SLOWEST = 0.5F, FASTEST = 2, REACH = 16;
    private static final int SOURCES = 64;
    /** A sound that could not be played is shown for a second. */
    private static final int SHOWN = 20;
    /** Not what the player had chosen, but a fault. */
    private static final Set<String> FAULTS = Set.of("no_file", "muted", "not_passed_on", "no_sound_system");
    private static final Pattern PLACE = Pattern.compile("\\(([-0-9.]+),([-0-9.]+),([-0-9.]+)\\)");

    /** Where it comes from; null when from nowhere, as a button. */
    record Heard(Event event, String name, double[] at) {
    }

    private final Minecraft mc;
    private final Map<Long, List<Heard>> sounds = new HashMap<>(), silent = new HashMap<>();
    private final ArrayDeque<String> on = new ArrayDeque<>();
    /** Sounds that had no file, when nothing at all was heard: then it is the game that has none, and not this one or that. */
    private final int soundless;
    private long last = Long.MIN_VALUE;
    private int next;
    private boolean record;

    Echo(Minecraft mc, Recording recording) {
        this.mc = mc;
        int heard = 0, noFile = 0;
        for (Event e : recording.events) {
            if (!e.category.equals("sound") || !e.name.equals("play") && !e.name.equals("record") && !e.name.equals("record_end")) continue;
            String why = String.valueOf(e.fields.get("why"));
            Heard h = new Heard(e, String.valueOf(e.fields.get("name")), place(e));
            if (Boolean.TRUE.equals(e.fields.get("heard"))) heard++;
            if (why.equals("no_file")) noFile++;
            if (e.name.equals("record_end") || Boolean.TRUE.equals(e.fields.get("heard")) || why.equals("far")) sounds.computeIfAbsent(e.tick, t -> new ArrayList<>(2)).add(h);
            else if (FAULTS.contains(why)) silent.computeIfAbsent(e.tick, t -> new ArrayList<>(1)).add(h);
        }
        soundless = heard == 0 && noFile >= 5 ? noFile : 0;
    }

    private static double[] place(Event e) {
        Matcher m = PLACE.matcher(String.valueOf(e.fields.getOrDefault("at", e.name.equals("record") ? e.who : "")));
        return m.find() ? new double[]{Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)), Double.parseDouble(m.group(3))} : null;
    }

    /** Every frame. */
    void follow(long tick, boolean playing, float speed) {
        boolean goesOn = playing && speed >= SLOWEST && speed <= FASTEST && tick >= last && tick - last <= 10;
        if (!goesOn) hush();
        else for (long t = last + 1; t <= tick; t++) for (Heard h : sounds.getOrDefault(t, List.of())) play(h);
        last = tick;
        if (asked != null) listen();
    }

    /** Nothing goes on sounding while time stands still. */
    void hush() {
        SoundSystem system = on.isEmpty() && !record ? null : system();
        if (system != null) {
            for (String s : on) {
                system.stop(s);
                system.removeSource(s);
            }
            if (record) system.stop("streaming");
        }
        on.clear();
        record = false;
    }

    private static SoundSystem system() {
        return SoundManagerAccess.blackbox$started() ? SoundManagerAccess.blackbox$soundSystem() : null;
    }

    private void play(Heard h) {
        SoundSystem system = system();
        float all = mc.options.soundVolume;
        if (system == null || all <= 0) return;
        if (h.event.name.equals("record_end")) {
            if (record) system.stop("streaming");
            record = false;
            return;
        }
        if (h.event.name.equals("record")) {
            if (h.at == null) return;
            mc.soundManager.playStreaming(h.name, (float) h.at[0], (float) h.at[1], (float) h.at[2], 1, 1);
            record = true;
            return;
        }
        float volume = number(h, "vol", 1), reach = volume > 1 ? REACH * volume : REACH;
        if (h.at != null) {
            Entity ear = mc.camera;
            if (ear.getSquaredDistance(h.at[0], h.at[1], h.at[2]) >= reach * reach) return;
        } else if (!Boolean.TRUE.equals(h.event.fields.get("heard"))) return;
        Sound sound = sound(h);
        if (sound == null || volume <= 0) return;
        String source = "replay_" + (next = (next + 1) % SOURCES);
        if (h.at != null) system.newSource(volume > 1, source, sound.soundFile, sound.id, false, (float) h.at[0], (float) h.at[1], (float) h.at[2], 2, reach);
        else system.newSource(false, source, sound.soundFile, sound.id, false, 0, 0, 0, 0, 0);
        system.setPitch(source, number(h, "pitch", 1));
        system.setVolume(source, Math.min(1, volume) * (h.at == null ? 0.25F : 1) * all);
        system.play(source);
        on.remove(source);
        on.add(source);
        if (asked != null) asked.add(new Asked(h, source, System.nanoTime()));
    }

    /** The very file that was played then: a name can stand for four of them. */
    private Sound sound(Heard h) {
        SoundEntry all = ((SoundsViewAccess) mc.soundManager).blackbox$sounds();
        Object file = h.event.fields.get("file");
        if (file != null) for (Object s : ((SoundEntryAccess) all).blackbox$all()) if (((Sound) s).id.equals(file)) return (Sound) s;
        return all.get(h.name);
    }

    private static float number(Heard h, String field, float otherwise) {
        return h.event.fields.get(field) instanceof Number n ? n.floatValue() : otherwise;
    }

    /** What should have been heard in the last second before this tick, and was not because something is broken. */
    List<Heard> silent(long tick) {
        if (silent.isEmpty()) return List.of();
        List<Heard> all = new ArrayList<>();
        for (long t = tick - SHOWN + 1; t <= tick; t++) all.addAll(silent.getOrDefault(t, List.of()));
        return all;
    }

    /** How many sounds had no file in a game that has no files of sounds, otherwise 0. */
    int soundless() {
        return soundless;
    }

    // ---- for tests

    private record Asked(Heard heard, String source, long when) {
    }

    private List<Asked> asked;
    private final StringBuilder told = new StringBuilder();

    /** The sound system answers a little later, so it is asked until it says yes. */
    private void listen() {
        SoundSystem system = system();
        asked.removeIf(a -> {
            boolean yes = system != null && system.playing(a.source);
            if (!yes && System.nanoTime() - a.when < 500_000_000L) return false;
            told.append(a.heard.event.id).append(yes ? " " : "! ");
            return true;
        });
    }

    String told() {
        if (asked == null) asked = new ArrayList<>();
        String now = told.toString();
        told.setLength(0);
        return now;
    }

    int sounding() {
        SoundSystem system = system();
        int count = 0;
        for (int i = 0; i < SOURCES; i++) if (system != null && system.playing("replay_" + i)) count++;
        return count;
    }
}
