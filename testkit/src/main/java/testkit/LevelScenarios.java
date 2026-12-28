package testkit;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Levels;
import blackbox.core.Recorder;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;
import testkit.mixin.MinecraftInvoker;

import java.util.Arrays;

import static testkit.CauseScenarios.*;
import static testkit.Scenario.*;

/** Levels: narrow (TRACE of one mob, then of those near), quiet (everything as low as it goes), slowdisk, shots, saving. */
final class LevelScenarios {
    private static final long[] FRAMES = new long[200_000];
    private static int frames;
    private static long last;

    private LevelScenarios() {
    }

    static boolean tick(String name, int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        switch (name) {
            case "narrow" -> {
                if (t == 30) {
                    Entity[] pigs = new Entity[6];
                    for (int i = 0; i < pigs.length; i++) pigs[i] = spawn(mc, new PigEntity(mc.world), X - 7.5 + i * 3, Z + 3.5);
                    say("the one is pig#" + pigs[2].id);
                    levels(Levels.NORMAL.with(Category.MOVE, Level.INFO, Level.TRACE).narrowed(pigs[2].id, 0));
                }
                if (t == 130) levels(Levels.NORMAL.with(Category.MOVE, Level.INFO, Level.TRACE).narrowed(-1, 5));
                if (t == 230) levels(Levels.NORMAL);
                if (t == 330) save("key");
                if (t == 332) mc.scheduleStop();
            }
            case "quiet" -> { // a fall and a lit TNT, all categories off
                if (t == 8) {
                    Levels quiet = Levels.NORMAL;
                    for (Category c : Category.values()) quiet = quiet.with(c, Level.ERROR, Level.ERROR);
                    levels(quiet);
                }
                if (t == 40) place(p, Y + 13);
                if (t == 100) {
                    p.heal(20);
                    mc.world.setBlock(X, Y + 1, Z + 2, Block.TNT.id);
                    hold(p, new ItemStack(Item.FLINT_AND_STEEL));
                    look(p, 0, 37);
                }
                if (t == 105) click(mc, 0);
                if (t == 110) p.setPosition(X + 0.5, Y + 1 + 1.63, Z - 3.5);
                if (t == 240) mc.scheduleStop();
            }
            case "slowdisk" -> slowDisk(mc, t);
            case "saving" -> { // a slow disk and a moment: tools/stops.py quits or kills the game in the middle of it
                if (t == Integer.getInteger("testkit.slowfrom", 60)) slow(Long.getLong("testkit.slow", 100));
                if (t == 60) {
                    save("key"); // in ten seconds, or at once when the world is closed
                    say("saving");
                }
                if (t == Integer.getInteger("testkit.quit", 80)) mc.scheduleStop();
            }
            case "shots" -> { // a hit every three seconds in a big window: how long is the longest frame
                if (t == 10) window(mc, 1920, 1080);
                if (t >= 200 && t % 60 == 0) p.damage(null, 1);
                if (t % 60 == 55) p.heal(20);
                if (t == 200) frames = 0;
                if (t == 700) {
                    report("with screenshots");
                    mc.scheduleStop();
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** As much DEBUG as the disk can be asked for, first to a good disk, then to one that takes seconds for every write. */
    private static void slowDisk(Minecraft mc, int t) {
        ClientPlayerEntity p = mc.player;
        Recorder r = (Recorder) recorder();
        if (t == 20) levels(Levels.detailed(-1, 0));
        if (t >= 200 && t < 1400) for (int i = 0; i < 500; i++) {
            r.event(new Event(Level.DEBUG, "ai", "path.found", "zombie#9999").with("target", "player#0").with("len", i)
                    .with("nodes", "(12,64,8)(12,64,9)(13,64,10)(13,63,11)(14,63,12)(14,63,13)"));
        }
        if (t == 400) frames = 0;
        if (t == 700) {
            report("flood, good disk");
            slow(3000);
            say("slow from tick " + r.tick());
        }
        if (t == 1000) frames = 0; // the first limit is long passed
        if (t == 1300) {
            report("flood, slow disk, " + r.behind() / 1024 + " KB behind");
            slow(0);
            say("good again from tick " + r.tick());
        }
        if (t == 800 || t == 1000 || t == 1200) {
            p.heal(20);
            place(p, Y + 13);
        }
        if (t == 1500) say(r.behind() / 1024 + " KB behind at the end");
        if (t == 1520) mc.scheduleStop();
    }

    static void levels(Levels levels) {
        try {
            Class.forName("blackbox.mod.Config").getField("levels").set(null, levels);
        } catch (ReflectiveOperationException e) {
            say("FAILED levels: " + e);
        }
    }

    private static void slow(long millis) {
        try {
            var f = Class.forName("blackbox.core.Writer").getDeclaredField("slowMillis");
            f.setAccessible(true);
            f.set(null, millis);
        } catch (ReflectiveOperationException e) {
            say("FAILED slow: " + e);
        }
    }

    private static Object recorder() {
        try {
            return Class.forName("blackbox.mod.Blackbox").getMethod("recorder").invoke(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void window(Minecraft mc, int width, int height) {
        try {
            Display.setDisplayMode(new DisplayMode(width, height));
            mc.displayWidth = width;
            mc.displayHeight = height;
            ((MinecraftInvoker) mc).testkit$resize(width, height);
        } catch (Exception e) {
            say("FAILED window: " + e);
        }
    }

    static void frame() {
        long now = System.nanoTime();
        if (last != 0 && frames < FRAMES.length) FRAMES[frames++] = now - last;
        last = now;
    }

    private static void report(String what) {
        long[] sorted = Arrays.copyOf(FRAMES, frames);
        Arrays.sort(sorted);
        double sum = 0;
        for (long f : sorted) sum += f;
        StringBuilder worst = new StringBuilder();
        for (int i = 1; i <= Math.min(12, frames); i++) worst.append(String.format(java.util.Locale.ROOT, " %.1f", sorted[frames - i] / 1e6));
        say(String.format(java.util.Locale.ROOT, "frames %s: n=%d mean=%.3fms p99=%.2fms worst%s", what, frames, sum / frames / 1e6, sorted[frames * 99 / 100] / 1e6, worst));
    }
}
