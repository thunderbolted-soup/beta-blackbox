package blackbox.agent;

import java.io.IOException;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.CRC32;

/**
 * The state of the game as one number a tick, read from the game by itself: without the recorder and its hooks. Two runs of
 * which only one was recorded have to give the same file, so recording has changed nothing.
 */
final class Pulse {
    Reach of;
    private final PrintWriter out;
    private final CRC32 sum = new CRC32();
    private final byte[] eight = new byte[8];
    private Field state;

    Pulse(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        out = new PrintWriter(Files.newBufferedWriter(file));
        out.println("tick\tplayer\tentities\tcount\tchance\ttime\tblocks");
    }

    private void add(long v) {
        for (int i = 0; i < 8; i++) eight[i] = (byte) (v >>> i * 8);
        sum.update(eight, 0, 8);
    }

    private String entity(Object e) throws Exception {
        add(of.id.getInt(e));
        for (Field f : new Field[]{of.x, of.y, of.z, of.vx, of.vy, of.vz}) add(Double.doubleToRawLongBits(f.getDouble(e)));
        for (Field f : new Field[]{of.yaw, of.pitch, of.fall}) add(Float.floatToRawIntBits(f.getFloat(e)));
        add(of.fire.getInt(e));
        add(of.air.getInt(e));
        add(of.onGround.getBoolean(e) ? 1 : 0);
        if (of.livingType.isInstance(e)) add(of.health.getInt(e));
        return Long.toHexString(sum.getValue());
    }

    void beat(long tick, Object world, Object player) throws Exception {
        sum.reset();
        String me = entity(player);
        sum.reset();
        List<?> all = (List<?>) of.entities.get(world);
        for (Object e : all) entity(e);
        String others = Long.toHexString(sum.getValue());
        if (state == null) {
            state = Random.class.getDeclaredField("seed");
            try {
                state.setAccessible(true);
            } catch (RuntimeException closed) { // newer Java needs --add-opens
                state = null;
            }
        }
        String chance = state == null ? "?" : Long.toHexString(((AtomicLong) state.get(of.random.get(world))).get());
        out.println(tick + "\t" + me + "\t" + others + "\t" + all.size() + "\t" + chance + "\t" + of.getTime.invoke(world) + "\t" + (tick % 200 == 0 ? blocks(world, player, 3) : "-"));
    }

    /** Of the chunks there are around the player, in the order of their places. */
    private String blocks(Object world, Object player, int far) throws Exception {
        int cx = (int) Math.floor(of.x.getDouble(player)) >> 4, cz = (int) Math.floor(of.z.getDouble(player)) >> 4;
        java.util.TreeMap<Long, Object> there = new java.util.TreeMap<>();
        for (Object c : (List<?>) of.chunks.get(of.chunkSource.get(world))) {
            int x = of.chunkX.getInt(c), z = of.chunkZ.getInt(c);
            if (Math.abs(x - cx) <= far && Math.abs(z - cz) <= far) there.put((long) x << 32 | z & 0xffffffffL, c);
        }
        sum.reset();
        for (java.util.Map.Entry<Long, Object> e : there.entrySet()) {
            add(e.getKey());
            for (int i = 0; i < 128 * 256; i++) {
                sum.update((Integer) of.blockId.invoke(e.getValue(), i & 15, i >> 8, i >> 4 & 15));
                sum.update((Integer) of.blockMeta.invoke(e.getValue(), i & 15, i >> 8, i >> 4 & 15));
            }
        }
        return Long.toHexString(sum.getValue()) + "/" + there.size();
    }

    void close(Object world) throws Exception {
        out.print(Dice.told());
        out.close();
    }
}
