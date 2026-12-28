package testkit;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.world.LightType;
import net.minecraft.world.World;

import java.util.Arrays;
import java.util.Locale;
import java.util.TreeMap;

import static testkit.Scenario.*;
import static testkit.ViewerScenarios.ask;
import static testkit.ViewerScenarios.loaded;
import static testkit.ViewerScenarios.picture;

/**
 * daylight: noon, a night that was slept through, rain, storm, lightning, light spoiled on purpose. The hour and the
 * weather are written down at every tick and the light at some, then the viewer goes to the same ticks and is compared.
 */
final class DaylightScenarios {
    static final int END = 720;
    private static final int WIDE = 40, LOW = 90, HIGH = 116;
    private static final TreeMap<Long, String> SKY = new TreeMap<>();
    private static final TreeMap<Long, byte[]> LIGHT = new TreeMap<>();
    private static final TreeMap<Long, String> PICTURES = new TreeMap<>();
    private static double[] wet;
    private static int wrong;

    private DaylightScenarios() {
    }

    static void tick(int t, Minecraft mc) {
        ClientPlayerEntity p = mc.player;
        World w = mc.world;
        long before = (long) recorder("tick") - 1; // what is there now is how that tick has ended
        if (t > 100 && t < 700) SKY.put(before, sky(w));
        if (t == 140 || t == 390 || t == 640 || t == 690) LIGHT.put(before, light(w));
        if (t == 30) {
            for (String s : new String[]{"saveOnJump", "saveOnDamage"}) set(s, false);
            ViewerScenarios.props(mc);
            place(p, Y + 1);
            p.yaw = p.prevYaw = 340;
            p.pitch = p.prevPitch = 12;
            mc.options.hideHud = true;
            mc.options.bobView = false;
        }
        switch (t) {
            case 150 -> w.setTime(w.getTime() / 24000 * 24000 + 38000); // as a night's sleep does it, but the other way round
            case 250 -> w.getProperties().setRaining(true);
            case 270 -> w.getProperties().setThundering(true);
            case 380 -> { // under the sky of a place where it rains
                for (int far = 16; far < 400 && wet == null; far += 16) for (int[] d : new int[][]{{far, 0}, {-far, 0}, {0, far}, {0, -far}}) {
                    if (wet == null && w.getChunkSource().isChunkLoaded(d[0] >> 4, d[1] >> 4) && w.method_1781().getBiome(d[0], d[1]).canRain()) wet = new double[]{d[0] + 0.5, w.getTopSolidBlockY(d[0], d[1]) + 12, d[1] + 0.5};
                }
                say("rains at " + Arrays.toString(wet));
            }
            case 420 -> w.spawnGlobalEntity(new LightningEntity(w, X + 30, Y, Z));
            case 450 -> w.setTime(w.getTime() / 24000 * 24000 + 30000);
            case 460 -> w.getProperties().setRaining(false);
            case 600 -> {
                for (int i = 0; i < 125; i++) {
                    w.getChunk(0, 1).setLight(LightType.BLOCK, 1 + i % 5, Y + 1 + i / 25, 1 + i / 5 % 5, 0);
                    w.getChunk(0, 0).setLight(LightType.SKY, 6 + i % 5, Y + 1 + i / 25, 11 + i / 5 % 5, 1);
                }
                w.setBlocksDirty(X - 10, Y, Z - 10, X + 10, Y + 5, Z + 10); // to see it
            }
            default -> {
            }
        }
        if (wet != null && t > 380 && t < 402) {
            p.velocityX = p.velocityY = p.velocityZ = 0;
            p.setPosition(wet[0], wet[1], wet[2]);
        }
        if (t == 402) place(p, Y + 1);
        if (t == 140 || t == 200 || t == 400 || t == 640) {
            String name = t == 140 ? "noon" : t == 200 ? "night" : t == 400 ? "storm" : "spoiled";
            PICTURES.put(before, name);
            ViewerScenarios.shot("live-" + name);
        }
        if (t == 705) save("key");
    }

    /** Built when the world has been left: only then all is known. */
    static void script() {
        for (int turn = 1; turn <= 2; turn++) for (var e : PICTURES.entrySet()) {
            String name = "view-" + e.getValue() + (turn == 1 ? "" : "-again");
            Feed.then(() -> ask("hide", boolean.class, true));
            Feed.then(() -> ask("go", long.class, e.getKey()));
            loaded();
            picture(name);
        }
        for (var e : LIGHT.entrySet()) {
            Feed.then(() -> ask("go", long.class, e.getKey()));
            loaded();
            Feed.then(() -> {
                byte[] was = e.getValue(), is = light(ViewerScenarios.mc.world);
                int other = 0;
                for (int i = 0; i < was.length; i++) if (was[i] != is[i]) other++;
                say((other == 0 ? "ok " : "FAILED ") + "light at tick " + e.getKey() + ": " + was.length + " places, " + other + " others");
            });
        }
        for (var e : SKY.entrySet()) {
            Feed.then(() -> ask("go", long.class, e.getKey()));
            ViewerScenarios.wait(() -> (long) ask("shown", null, null) == e.getKey(), 100); // on a busy machine two ticks can come without a frame between them
            Feed.then(() -> {
                String is = sky(ViewerScenarios.mc.world);
                if (!is.equals(e.getValue()) && wrong++ < 5) say("tick " + e.getKey() + " was " + e.getValue() + ", is " + is);
            });
        }
        Feed.then(() -> say((wrong == 0 ? "ok" : "FAILED") + " hour and weather at " + SKY.size() + " ticks, " + wrong + " others"));
        Feed.then(() -> ask("hide", boolean.class, false));
        Feed.rest(3);
        picture("words");
    }

    private static String sky(World w) {
        return String.format(Locale.ROOT, "%d %.3f %.3f %d %d", w.getTime(), w.getRainGradient(1), w.getThunderGradient(1), w.ambientDarkness, w.lightningTicksLeft);
    }

    private static byte[] light(World w) {
        byte[] all = new byte[WIDE * WIDE * (HIGH - LOW) * 2];
        int n = 0;
        for (int x = 0; x < WIDE; x++) for (int z = 0; z < WIDE; z++) for (int y = LOW; y < HIGH; y++) for (LightType type : LightType.values()) {
            int wx = X - WIDE / 2 + x, wz = Z - WIDE / 2 + z;
            all[n++] = (byte) w.getChunk(wx >> 4, wz >> 4).getLight(type, wx & 15, y, wz & 15);
        }
        return all;
    }
}
