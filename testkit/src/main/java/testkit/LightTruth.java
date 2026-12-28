package testkit;

import net.minecraft.client.Minecraft;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.modificationstation.stationapi.impl.world.chunk.ChunkSection;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * -Dtestkit.light=N, in any scenario: every N ticks the light around the player, asked from the game place by place, and
 * where it has changed in the last twenty ticks, by looking at it at the end of every one of them. There the recording may
 * differ, and nowhere else. And the hour, the weather and the seed. bbx same reads both.
 */
public final class LightTruth {
    public static final int EVERY = Integer.getInteger("testkit.light", 0);
    private static final int LOOKS = 21, CHUNKS = Integer.getInteger("testkit.lightchunks", 4);

    private static final class Half {
        byte[] last;
        final byte[] changed = new byte[4096];
        int looks;
    }

    /** Written with another number than it had, by any thread, since the first look. */
    private static final Map<String, byte[]> TOUCHED = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, Half> SEEN = new HashMap<>();
    private static World world;
    private static int t, looks;

    private LightTruth() {
    }

    public static void touched(Chunk chunk, LightType type, int x, int y, int z) {
        TOUCHED.computeIfAbsent(chunk.x + "," + chunk.z + "," + chunk.world.sectionCoordToIndex(y >> 4) + "," + (type == LightType.BLOCK ? 0 : 1), k -> new byte[4096])[x << 8 | (y & 15) << 4 | z] = 1;
    }

    static void ticked(Minecraft mc) {
        if (EVERY == 0 || mc.world == null || mc.player == null) return;
        if (mc.world != world) {
            world = mc.world;
            SEEN.clear();
            looks = 0;
        }
        t++;
        if (t % EVERY < EVERY - LOOKS) return;
        look(mc);
        if (t % EVERY == EVERY - 1) {
            try {
                Files.createDirectories(Path.of("truth"));
                write(mc, (long) Scenario.recorder("tick"));
            } catch (IOException e) {
                Scenario.say("FAILED light truth: " + e);
            }
            SEEN.clear();
            looks = 0;
        }
    }

    private static void look(Minecraft mc) {
        if (looks++ == 0) TOUCHED.clear();
        int centerX = (int) Math.floor(mc.player.x) >> 4, centerZ = (int) Math.floor(mc.player.z) >> 4;
        for (int cx = centerX - CHUNKS; cx <= centerX + CHUNKS; cx++) for (int cz = centerZ - CHUNKS; cz <= centerZ + CHUNKS; cz++) {
            if (!mc.world.getChunkSource().isChunkLoaded(cx, cz)) continue;
            FlattenedChunk chunk = (FlattenedChunk) mc.world.getChunk(cx, cz);
            for (int i = 0; i < chunk.sections.length; i++) for (int kind = 0; kind < 2; kind++) {
                Half h = SEEN.computeIfAbsent(cx + "," + cz + "," + i + "," + kind, k -> new Half());
                h.looks++;
                ChunkSection section = chunk.sections[i];
                byte[] now = section == null ? null : section.getLightArray(kind == 0 ? LightType.BLOCK : LightType.SKY).data.clone();
                if (h.last != null && now != null) {
                    for (int n = 0; n < 2048; n++) {
                        int differ = h.last[n] ^ now[n];
                        if ((differ & 15) != 0) h.changed[n * 2] = 1;
                        if ((differ & 240) != 0) h.changed[n * 2 + 1] = 1;
                    }
                } else if (h.looks > 1 && h.last == null && now != null) java.util.Arrays.fill(h.changed, (byte) 1); // the section is new
                h.last = now;
            }
        }
    }

    private static void write(Minecraft mc, long tick) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream(1 << 20);
        DataOutputStream body = new DataOutputStream(all);
        int count = 0;
        byte[] cells = new byte[4096], none = new byte[4096];
        for (Map.Entry<String, Half> e : SEEN.entrySet()) {
            if (e.getValue().looks < looks) continue; // came or went meanwhile
            String[] at = e.getKey().split(",");
            int cx = Integer.parseInt(at[0]), cz = Integer.parseInt(at[1]), y = mc.world.sectionIndexToCoord(Integer.parseInt(at[2])), kind = Integer.parseInt(at[3]);
            Chunk chunk = mc.world.getChunk(cx, cz);
            byte[] touched = TOUCHED.getOrDefault(e.getKey(), none);
            for (int i = 0; i < 4096; i++) { // the light, 16 when it was another one lately, 32 when it was only within a tick
                cells[i] = (byte) (chunk.getLight(kind == 0 ? LightType.BLOCK : LightType.SKY, i >> 8, y << 4 | i >> 4 & 15, i & 15) | e.getValue().changed[i] << 4 | touched[i] << 5);
            }
            body.writeInt(cx);
            body.writeInt(cz);
            body.writeInt(y);
            body.writeInt(kind);
            body.write(cells);
            count++;
        }
        int halves = count;
        new Thread(() -> {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(Path.of("truth", String.format("t%07d.light", tick)))), 1 << 16))) {
                out.writeInt(halves);
                all.writeTo(out);
            } catch (IOException e) {
                Scenario.say("FAILED light truth: " + e);
            }
        }).start();
    }

    /** The hour and the weather by the methods that draw them. */
    static void sky(Minecraft mc, long tick) throws IOException {
        World w = mc.world;
        Files.writeString(Path.of("truth", String.format("t%07d.sky", tick)), "time=" + w.getTime() + " rain=" + w.getRainGradient(1) + " storm=" + w.getThunderGradient(1)
                + " darkness=" + w.ambientDarkness + " flash=" + w.lightningTicksLeft + " difficulty=" + w.difficulty + " seed=" + w.getSeed() + " dimension=" + w.dimension.id);
    }
}
