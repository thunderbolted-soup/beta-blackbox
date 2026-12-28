package testkit;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static testkit.Scenario.*;
import static testkit.ViewerScenarios.ask;
import static testkit.ViewerScenarios.mc;
import static testkit.ViewerScenarios.picture;
import static testkit.ViewerScenarios.screen;

/**
 * timebar: a fall, a jump, fire, a save by the key, death; then the marks of them, keys and clicks that go there, a drag
 * along the bar, and jumps: the world of a tick is the same from wherever one comes. With -Dtestkit.ready=yes the recording
 * is taken from blackbox/moments as it is, for a long one.
 */
final class TimebarScenarios {
    private static final boolean READY = System.getProperty("testkit.ready") != null;
    private static final Map<Long, Integer> SEEN = new HashMap<>();
    private static int wrong, dragFrom = -1, dragTo, dragFrames, dragAt;
    private static long longest, last, total;
    private static int[] stands;

    private TimebarScenarios() {
    }

    /** True when it is over. */
    static boolean tick(int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        if (READY && t == 1) set("saveOnJump", false);
        if (READY) return t == 40;
        if (t == 60) place(p, Y + 13);
        if (t == 170) p.setPosition(X + 6.5, Y + 2.63, Z + 6.5);
        if (t == 230) p.fireTicks = 80;
        if (t == 350) save("key");
        if (t == 420) p.damage(null, 100);
        return t == 560;
    }

    static void script() {
        long[] began = {0};
        Feed.then(() -> began[0] = System.nanoTime());
        Feed.push(1);
        ViewerScenarios.wait(() -> screen().endsWith("ViewerScreen"), 1200);
        Feed.then(() -> say("opened in " + (System.nanoTime() - began[0]) / 1_000_000 + " ms at tick " + ask("shown", null, null) + " of " + ask("first", null, null) + ".." + ask("last", null, null)));
        ViewerScenarios.loaded();
        Feed.then(() -> say("marks: " + ask("marks", null, null)));
        Feed.then(() -> say("loaded after " + (System.nanoTime() - began[0]) / 1_000_000 + " ms, " + ReviewScenarios.memory()));
        picture("opened");
        for (int key : new int[]{Keyboard.KEY_PRIOR, Keyboard.KEY_NEXT}) for (int i = 0; i < 6; i++) {
            Feed.tap(key);
            Feed.rest(1);
            Feed.then(() -> say((key == Keyboard.KEY_PRIOR ? "before" : "after") + ": " + ask("shown", null, null)));
        }
        Feed.then(() -> { // a click three points beside the first mark
            String[] first = String.valueOf(ask("marks", null, null)).split(" ");
            if (first.length < 2) return;
            long tick = Long.parseLong(first[0]);
            int x = ((int) ask("place", long.class, tick) + 1) * mc.displayWidth / mc.currentScreen.width, y = mc.displayHeight - (mc.currentScreen.height - 46 + 10) * mc.displayHeight / mc.currentScreen.height;
            stands = new int[]{x, y};
            Feed.mouse(Feed.LEFT, true, x, y, 0);
            Feed.mouse(Feed.LEFT, false, x, y, 0);
        });
        Feed.rest(3);
        Feed.then(() -> say("clicked at " + String.valueOf(ask("marks", null, null)).split(" ")[0] + ", is at " + ask("shown", null, null)));
        picture("mark");
        Feed.then(() -> stands = null);
        for (int turn = 0; turn < 2; turn++) { // along the bar in two seconds, there and back
            boolean back = turn == 1;
            Feed.then(() -> {
                int y = mc.displayHeight - (mc.currentScreen.height - 46 + 14) * mc.displayHeight / mc.currentScreen.height, wide = mc.displayWidth;
                dragFrom = back ? wide - 20 : 20;
                dragTo = back ? 20 : wide - 20;
                stands = new int[]{dragFrom, y};
                Feed.mouse(Feed.LEFT, true, dragFrom, y, 0);
                ask("pace", null, null);
                dragAt = dragFrames = 0;
                longest = total = 0;
                last = System.nanoTime();
            });
            Feed.rest(40);
            Feed.then(() -> {
                Feed.mouse(Feed.LEFT, false, stands[0], stands[1], 0);
                say("dragged along the bar: " + dragFrames + " frames, on the average " + total / Math.max(1, dragFrames) / 1000 / 1000.0 + " ms, the longest " + longest / 1_000_000 + " ms, now at " + ask("shown", null, null) + "; " + ask("pace", null, null));
                dragFrom = -1;
                stands = null;
            });
            Feed.rest(5);
        }
        Feed.then(TimebarScenarios::jumps);
    }

    private static void jumps() {
        long first = (long) ask("first", null, null), last = (long) ask("last", null, null);
        Random dice = new Random(7);
        List<Long> ticks = new ArrayList<>();
        for (int i = 0; i < 50; i++) ticks.add(first + (long) (dice.nextDouble() * (last - first + 1)));
        List<Long> again = new ArrayList<>(ticks);
        java.util.Collections.shuffle(again, dice);
        List<Long> waits = new ArrayList<>();
        for (List<Long> way : List.of(ticks, again)) for (long tick : way) {
            long[] began = {0, 0};
            Feed.then(() -> {
                began[0] = System.nanoTime();
                ask("go", long.class, tick);
                near = () -> {
                    if (began[1] == 0 && (long) ask("shown", null, null) == tick && (int) ask("waitingNear", null, null) == 0) began[1] = System.nanoTime();
                };
            });
            Feed.rest(1);
            ViewerScenarios.wait(() -> (long) ask("shown", null, null) == tick && (int) ask("waiting", null, null) == 0 && began[1] != 0, 600);
            Feed.then(() -> {
                waits.add((began[1] - began[0]) / 1_000_000);
                int is = hash(mc.world);
                Integer was = SEEN.put(tick, is);
                if (was != null && was != is && wrong++ < 5) say("tick " + tick + " is another world than before");
            });
        }
        Feed.then(() -> {
            near = null;
            java.util.Collections.sort(waits);
            say((wrong == 0 ? "ok " : "FAILED ") + waits.size() + " jumps, " + wrong + " other worlds; what is near was there in " + waits.get(waits.size() / 2) + " ms, 95% " + waits.get(waits.size() * 95 / 100) + ", at worst " + waits.get(waits.size() - 1));
        });
        Feed.then(() -> say("after all: " + ReviewScenarios.memory()));
        Feed.tap(Keyboard.KEY_ESCAPE);
        Feed.rest(5);
        Feed.then(() -> say("closed: " + ReviewScenarios.memory()));
        Feed.then(mc::scheduleStop);
    }

    private static Runnable near;

    /** Blocks, light, what is in them and who is there. */
    private static int hash(World w) {
        int hash = 0, cx = (int) Math.floor(mc.player.x) >> 4, cz = (int) Math.floor(mc.player.z) >> 4;
        for (int x = cx - 6; x <= cx + 6; x++) for (int z = cz - 6; z <= cz + 6; z++) {
            Chunk c = w.getChunk(x, z);
            for (int i = 0; i < 128 * 256; i += 5) {
                int bx = i & 15, bz = i >> 4 & 15, y = i >> 8;
                hash = hash * 31 + c.getBlockId(bx, y, bz) * 16 + c.getBlockMeta(bx, y, bz);
                hash = hash * 31 + c.getLight(net.minecraft.world.LightType.BLOCK, bx, y, bz) * 16 + c.getLight(net.minecraft.world.LightType.SKY, bx, y, bz);
            }
            hash = hash * 31 + c.blockEntities.size();
        }
        int all = 0; // they stand in no order
        for (Object o : w.entities) all += ((Entity) o).id * 31 + Double.hashCode(((Entity) o).x) + Double.hashCode(((Entity) o).y) + Double.hashCode(((Entity) o).z);
        return hash * 31 + all + Long.hashCode(w.getTime());
    }

    static void frame() {
        long now = System.nanoTime();
        if (dragFrom >= 0) {
            long took = now - last;
            longest = Math.max(longest, took);
            total += took;
            dragFrames++;
            double part = Math.min(1, total / 2e9);
            stands[0] = (int) (dragFrom + (dragTo - dragFrom) * part);
        }
        last = now;
        if (stands != null) Feed.stands(stands[0], stands[1]);
        if (near != null) near.run();
    }
}
