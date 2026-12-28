package testkit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.entity.TntEntity;
import org.lwjgl.input.Keyboard;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

import static testkit.Scenario.*;
import static testkit.ViewerScenarios.ask;
import static testkit.ViewerScenarios.mc;
import static testkit.ViewerScenarios.picture;
import static testkit.ViewerScenarios.screen;

/**
 * echoes, with --sounds yes: sounds near and far, loud ones, a record, one that has no file; then the recording is watched
 * at 1x, and what the sound system says it plays is held against the events. Then nothing may sound on a pause, at a step,
 * after a jump and at 4x, and a camera far away hears what is there and not what was near the player.
 */
final class EchoScenarios {
    private static final int FROM = 95, TO = 330, FAR = 200;
    private static final String[] NAMES = {"note.harp", "random.bow", "random.door_open", "mob.pig", "random.click", "mob.zombie", "random.splash", "random.explode"};
    private static final TreeSet<Long> HEARD = new TreeSet<>();

    private EchoScenarios() {
    }

    static void tick(int t, Minecraft game) {
        var w = game.world;
        if (t == 1) for (String s : new String[]{"saveOnJump", "saveOnDamage", "saveOnDeath"}) set(s, false);
        if (t == 30) place(game.player, Y + 1);
        if (t >= 100 && t < 300 && t % 9 == 0) w.playSound(X + 0.5 + t % 5, Y + 1.5, Z + 0.5 + t % 7, NAMES[t / 9 % NAMES.length], t % 4 == 0 ? 2F : 0.8F, 0.7F + t % 6 * 0.1F);
        if (t >= 100 && t < 300 && t % 20 == 0) w.playSound(X + FAR + 0.5, Y + 1.5, Z + 0.5, "mob.cow", 1, 1);
        if (t == 150) w.playSound(X + 0.5, Y + 2.5, Z + 4.5, "no.such.sound", 1, 1);
        if (t == 210) w.playStreaming("13", X, Y + 1, Z + 4);
        if (t == 290) w.playStreaming(null, X, Y + 1, Z + 4);
        if (t == 250) {
            TntEntity tnt = new TntEntity(w, X + 12.5, Y + 12, Z + 0.5);
            tnt.fuse = 20;
            w.spawnEntity(tnt);
        }
        if (t == 400) save("key");
        if (t != 460) return;
        ViewerScenarios.leave(game);
        ViewerScenarios.watching = true;
        ViewerScenarios.wait(() -> mc.currentScreen instanceof TitleScreen, 100);
        Feed.rest(60);
        Feed.push(17303);
        Feed.rest(5);
        Feed.push(1);
        ViewerScenarios.wait(() -> screen().endsWith("ViewerScreen"), 1200);
        ViewerScenarios.loaded();
        Feed.then(() -> ask("go", long.class, (long) FROM));
        Feed.rest(5);
        Feed.then(() -> ask("told", null, null));
        Feed.push(2);
        ViewerScenarios.wait(() -> (long) ask("shown", null, null) >= 165, 400);
        picture("silent");
        ViewerScenarios.wait(() -> (long) ask("shown", null, null) >= TO, 800);
        Feed.push(2);
        Feed.rest(15);
        Feed.then(() -> compare(String.valueOf(ask("told", null, null)), (long) ask("shown", null, null)));
        quiet("after the pause");
        for (int i = 0; i < 40; i++) Feed.tap(Keyboard.KEY_LEFT);
        Feed.then(() -> say((String.valueOf(ask("told", null, null)).isEmpty() ? "ok" : "FAILED") + " forty steps, nothing played"));
        Feed.then(() -> ask("go", long.class, 100L));
        Feed.push(2);
        ViewerScenarios.wait(() -> (long) ask("shown", null, null) >= 215, 400);
        Feed.rest(15); // the record needs a moment to begin
        Feed.then(() -> say("sounding while it goes on: " + ask("sounding", null, null)));
        Feed.push(2);
        quiet("the record stops with the pause");
        Feed.then(() -> ask("go", long.class, 100L));
        Feed.push(5);
        Feed.push(5);
        Feed.rest(5);
        Feed.then(() -> ask("told", null, null));
        Feed.push(2);
        ViewerScenarios.wait(() -> (long) ask("shown", null, null) >= 280, 400);
        Feed.push(2);
        Feed.rest(12);
        Feed.then(() -> say((String.valueOf(ask("told", null, null)).isEmpty() ? "ok" : "FAILED") + " nothing at 4x"));
        Feed.push(4);
        Feed.push(4);
        Feed.then(() -> ViewerScenarios.put(X + FAR, Y + 5, Z, 0, 0));
        Feed.then(() -> ask("go", long.class, 100L));
        Feed.rest(5);
        Feed.then(() -> ask("told", null, null));
        Feed.push(2);
        ViewerScenarios.wait(() -> (long) ask("shown", null, null) >= 290, 400);
        Feed.push(2);
        Feed.rest(12);
        Feed.then(() -> {
            String told = String.valueOf(ask("told", null, null));
            long cows = Arrays.stream(told.trim().split(" ")).filter(s -> !s.isEmpty() && !HEARD.contains(Long.parseLong(s.replace("!", "")))).count();
            say((cows >= 8 && told.trim().split(" ").length == cows ? "ok" : "FAILED") + " far away only what is there: " + cows + " of " + told.trim().split(" ").length + ", unheard by the player");
        });
        Feed.tap(Keyboard.KEY_ESCAPE);
        Feed.rest(5);
        Feed.then(mc::scheduleStop);
    }

    private static void quiet(String when) {
        Feed.rest(3);
        Feed.then(() -> say(((int) ask("sounding", null, null) == 0 ? "ok" : "FAILED") + " quiet " + when));
    }

    /** What the moment says was heard, against the numbers of the events that the viewer has played; ! is one that never began. */
    private static void compare(String told, long to) {
        File[] all = new File(Minecraft.getRunDirectory(), "blackbox/moments").listFiles((d, f) -> f.endsWith("key.bbx"));
        Pattern line = Pattern.compile("e(\\d+) t=(\\d+) .* sound +play .*heard=true.*");
        try (ZipFile zip = new ZipFile(all[0]); BufferedReader in = new BufferedReader(new InputStreamReader(zip.getInputStream(zip.getEntry("events.log"))))) {
            for (String l; (l = in.readLine()) != null; ) {
                Matcher m = line.matcher(l);
                if (m.matches() && Long.parseLong(m.group(2)) > FROM && Long.parseLong(m.group(2)) <= to) HEARD.add(Long.parseLong(m.group(1)));
            }
        } catch (IOException e) {
            say("FAILED reading: " + e);
        }
        TreeSet<Long> played = new TreeSet<>();
        int never = 0;
        for (String s : told.trim().split(" ")) {
            if (s.endsWith("!")) never++;
            else if (!s.isEmpty()) played.add(Long.parseLong(s));
        }
        TreeSet<Long> less = new TreeSet<>(HEARD), more = new TreeSet<>(played);
        less.removeAll(played);
        more.removeAll(HEARD);
        say((less.isEmpty() && more.isEmpty() && !HEARD.isEmpty() ? "ok" : "FAILED") + " at 1x up to " + to + ": heard " + HEARD.size() + ", played " + played.size() + ", never began " + never + ", missing " + less + ", too many " + more);
    }
}
