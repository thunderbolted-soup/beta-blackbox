package blackbox.agent;

import blackbox.core.ChunkCopy;
import blackbox.core.Recorder;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

/** The blocks of the plain world for the recording, docs/adr/0016: a chunk is copied once, then every change is told. */
final class Ground {
    private static final int NEAR = 17, FAR = 20, COPIES = 8, SECTIONS = 8;
    private static final String[] NAMES = names();

    private final Access of;
    private final Recorder recorder;
    private final Object world;
    /** The number of the recording for each number of the game, 0 while it has none. */
    private final int[] states = new int[256];
    private Set<Object> followed = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<Object> order = new ArrayList<>();
    private final Set<Object> decorated = Collections.newSetFromMap(new IdentityHashMap<>());
    private int centerX, centerZ, how, next;
    private boolean begun;

    /** Above zero while ores and trees are made: thousands of blocks nobody asks the cause of. */
    int decorating;
    /** The event that changes blocks now, or 0. */
    long cause;
    /** Chunks around the player to write down for "bbx same" at the end of this tick. */
    int wanted;

    Ground(Access of, Recorder recorder, Object world) {
        this.of = of;
        this.recorder = recorder;
        this.world = world;
    }

    private static String[] names() {
        String[] names = new String[256];
        for (int i = 1; i < 256; i++) names[i] = "unknown:" + i + " " + i;
        names[0] = "";
        try (BufferedReader in = new BufferedReader(new InputStreamReader(Ground.class.getResourceAsStream("blocks.tsv"), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] c = line.split("\t");
                int id = Integer.parseInt(c[0]);
                if (id != 0) names[id] = c[1] + " " + id; // as the mod writes them: the name, then the old number
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return names;
    }

    private int state(int id) {
        if (id == 0) return 0;
        if (states[id] == 0) states[id] = recorder.state(NAMES[id]);
        return states[id];
    }

    void beginTick(double x, double z) throws Exception {
        centerX = (int) Math.floor(x) >> 4;
        centerZ = (int) Math.floor(z) >> 4;
        if (!begun) begin();
    }

    private void begin() throws Exception {
        begun = true;
        how = recorder.name("other");
        recorder.worldBegins(of.dimensionNumber.getInt(of.dimension.get(world)), (Long) of.getSeed.invoke(world));
    }

    /** The writer has not got the last copies: begin again with everything. */
    void again() throws Exception {
        followed.clear();
        order.clear();
        begin();
    }

    void changed(Object chunk, int x, int y, int z) throws Exception {
        if (!followed.contains(chunk)) return;
        if (decorating > 0) {
            decorated.add(chunk);
            return;
        }
        int id = (Integer) of.blockId.invoke(chunk, x, y, z), meta = (Integer) of.blockMeta.invoke(chunk, x, y, z);
        if (!recorder.block(of.chunkX.getInt(chunk) << 4 | x, y, of.chunkZ.getInt(chunk) << 4 | z, state(id), meta, how, cause)) forget(chunk);
    }

    private void forget(Object chunk) throws Exception {
        followed.remove(chunk);
        order.remove(chunk);
        recorder.forgetChunk(of.chunkX.getInt(chunk), of.chunkZ.getInt(chunk));
    }

    private int distance(Object chunk) throws Exception {
        return Math.max(Math.abs(of.chunkX.getInt(chunk) - centerX), Math.abs(of.chunkZ.getInt(chunk) - centerZ));
    }

    void endTick() throws Exception {
        for (Object c : order.toArray()) if (distance(c) > FAR) forget(c);
        int left = recorder.roomForCopies() ? COPIES : 0;
        for (Object c : decorated.toArray()) {
            if (!followed.contains(c)) continue;
            if (left-- > 0) copy(c, ChunkCopy.Why.DECORATED);
            else forget(c);
        }
        decorated.clear();
        Object source = of.chunkSource.get(world);
        List<Object> waiting = new ArrayList<>();
        if (left > 0 && of.chunkCache.isInstance(source)) {
            for (Object c : (List<?>) of.chunks.get(source)) if (!followed.contains(c) && distance(c) <= NEAR) waiting.add(c);
        }
        for (; left > 0 && !waiting.isEmpty(); left--) {
            Object best = waiting.get(0);
            for (Object c : waiting) if (distance(c) < distance(best)) best = c;
            waiting.remove(best);
            copy(best, ChunkCopy.Why.NEW);
            followed.add(best);
            order.add(best);
        }
        if (left == COPIES && !order.isEmpty()) copy(order.get(next = (next + 1) % order.size()), ChunkCopy.Why.CHECK);
    }

    /** The game keeps a chunk as x, z, y with y fastest; the recording wants sections of y, z, x with x fastest. */
    private void copy(Object chunk, ChunkCopy.Why why) throws Exception {
        byte[] blocks = (byte[]) of.chunkBlocks.get(chunk), meta = (byte[]) of.nibbles.get(of.chunkMeta.get(chunk));
        ChunkCopy copy = recorder.copy();
        copy.begin(of.chunkX.getInt(chunk), of.chunkZ.getInt(chunk), why);
        for (int s = 0; s < SECTIONS; s++) {
            long[] cells = new long[1024];
            byte[] halves = new byte[2048];
            boolean any = false;
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y < 16; y++) {
                int from = x << 11 | z << 7 | s << 4 | y, id = blocks[from] & 255, m = meta[from >> 1] >> ((from & 1) << 2) & 15;
                if (id == 0 && m == 0) continue;
                any = true;
                int to = y << 8 | z << 4 | x;
                cells[to >> 2] |= (long) state(id) << (to & 3) * 16;
                halves[x << 7 | y << 3 | z >> 1] |= m << ((z & 1) << 2);
            }
            if (any) copy.section(s, 16, cells, halves);
        }
        recorder.chunk(copy);
    }

    /** What the game answers when it is asked block by block, in the way the testkit writes it. */
    void truth(long tick) throws Exception {
        if (wanted == 0) return;
        int chunks = wanted, count = 0;
        wanted = 0;
        Path dir = Paths.get("truth");
        Files.createDirectories(dir);
        ByteArrayOutputStream all = new ByteArrayOutputStream(1 << 20);
        DataOutputStream body = new DataOutputStream(all);
        for (Object c : (List<?>) of.chunks.get(of.chunkSource.get(world))) {
            if (distance(c) > chunks) continue;
            count++;
            body.writeInt(of.chunkX.getInt(c));
            body.writeInt(of.chunkZ.getInt(c));
            for (int i = 0; i < 128 * 256; i++) {
                int id = (Integer) of.blockId.invoke(c, i & 15, i >> 8, i >> 4 & 15);
                body.writeByte(0);
                body.writeByte(id);
                body.writeByte((Integer) of.blockMeta.invoke(c, i & 15, i >> 8, i >> 4 & 15));
            }
        }
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(dir.resolve("t" + tick + ".truth"))))) {
            out.writeLong(tick);
            out.writeInt(256);
            for (String name : NAMES) out.writeUTF(name);
            out.writeInt(count);
            out.writeInt(128);
            all.writeTo(out);
        }
    }
}
