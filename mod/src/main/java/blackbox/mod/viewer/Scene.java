package blackbox.mod.viewer;

import blackbox.core.BlockContent;
import blackbox.core.Replay;
import blackbox.mod.viewer.mixin.HeightAccess;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.block.Block;
import net.minecraft.world.LightType;
import net.modificationstation.stationapi.api.block.BlockState;
import net.modificationstation.stationapi.impl.world.chunk.ChunkSection;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;

/** Keeps a {@link ReplayWorld} the same as the recording: chunks a few in every frame, nearest first, changes at once. */
final class Scene implements Replay.Sink {
    /** In chunks. */
    private static final int NEAR = 2;

    final ReplayWorld world;
    private final Replay replay;
    private final States states;
    private final Light light;
    private final Contents contents;
    /** Of the chunk being changed: columns with something new in them, and over the highest of it; z * 16 + x. */
    private final int[] touched = new int[256], tops = new int[256];
    private final LongOpenHashSet waiting = new LongOpenHashSet();
    /** Those that may be another one than before, and nobody has looked yet. */
    private final LongOpenHashSet unsure = new LongOpenHashSet();
    /** Not done yet, by chunk: places and cells in turn, oldest first. */
    private final Long2ObjectOpenHashMap<LongArrayList> changes = new Long2ObjectOpenHashMap<>();
    /** Halves of sections with other light, by chunk: twice the section, and one for the sky. Whoever is here is in the changes too. */
    private final Long2ObjectOpenHashMap<IntOpenHashSet> lights = new Long2ObjectOpenHashMap<>();

    Scene(ReplayWorld world, Replay replay, States states) {
        this.world = world;
        this.replay = replay;
        this.states = states;
        light = new Light(world);
        contents = new Contents(world, states.missing);
        replay.forget();
    }

    static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    // ---- what the recording says

    @Override
    public void chunk(int x, int z) {
        waiting.add(key(x, z));
        unsure.remove(key(x, z));
        changes.remove(key(x, z));
        lights.remove(key(x, z));
    }

    @Override
    public void gone(int x, int z) {
        waiting.remove(key(x, z));
        unsure.remove(key(x, z));
        changes.remove(key(x, z));
        lights.remove(key(x, z));
        world.chunks().remove(x, z);
        for (int y = 0; y < world.getTopY() >> 4; y++) light.dirty.add(Light.at(x, y, z));
    }

    @Override
    public boolean later(int x, int z) {
        unsure.add(key(x, z));
        return true;
    }

    @Override
    public void block(int x, int y, int z, int cell) {
        long key = key(x >> 4, z >> 4);
        if (waiting.contains(key)) return; // it will come as it is by then
        LongArrayList list = changes.computeIfAbsent(key, k -> new LongArrayList());
        list.add(Light.at(x, y, z));
        list.add(cell);
    }

    @Override
    public void light(int x, int y, int z, boolean sky) {
        long key = key(x, z);
        if (waiting.contains(key)) return;
        changes.computeIfAbsent(key, k -> new LongArrayList());
        lights.computeIfAbsent(key, k -> new IntOpenHashSet()).add(y * 2 + (sky ? 1 : 0));
    }

    /** The light of a chunk is the recorded one. */
    boolean lit(int x, int z) {
        FlattenedChunk c = world.chunks().at(x, z);
        return c == null || c instanceof Light.Lit;
    }

    @Override
    public void content(int x, int y, int z, BlockContent now) {
        long key = key(x >> 4, z >> 4);
        contents.told(x, y, z, now, changes.containsKey(key) || unsure.contains(key));
    }

    /** Finds out what the world has to become; {@link #work} makes it so. */
    void follow(long tick) {
        long clock = System.nanoTime();
        replay.tell(this);
        clock = Pace.took(Pace.DIFFER, clock);
        contents.clocks(replay, tick);
        Pace.took(Pace.CONTENTS, clock);
    }

    // ---- the world

    /**
     * For so long in a frame: changes and new chunks, those near the camera before the others. What is close is changed
     * whatever it takes; far away the world may be some frames late while it goes fast.
     */
    void work(double cameraX, double cameraZ, long nanos) {
        if (waiting.isEmpty() && changes.isEmpty() && unsure.isEmpty()) return;
        long began = System.nanoTime(), until = began + nanos;
        int cx = (int) Math.floor(cameraX) >> 4, cz = (int) Math.floor(cameraZ) >> 4;
        long clock = began;
        while (true) {
            if (!unsure.isEmpty()) { // what is different there is known only then
                long chunk = nearest(unsure, cx, cz);
                int far = far(chunk, cx, cz);
                if ((clock <= until || far <= NEAR * NEAR) && far <= nearest(cx, cz)) {
                    unsure.remove(chunk);
                    replay.compare((int) (chunk >> 32), (int) chunk, this);
                    if (!changes.containsKey(chunk) && world.chunks().at((int) (chunk >> 32), (int) chunk) != null) contents.changed(world.chunks().at((int) (chunk >> 32), (int) chunk));
                    clock = Pace.took(Pace.DIFFER, clock);
                    continue;
                }
            }
            long change = nearest(changes.keySet(), cx, cz), chunk = nearest(waiting, cx, cz);
            int farChange = changes.isEmpty() ? Integer.MAX_VALUE : far(change, cx, cz), farChunk = waiting.isEmpty() ? Integer.MAX_VALUE : far(chunk, cx, cz);
            if (Math.min(farChange, farChunk) == Integer.MAX_VALUE || clock > until && farChange > NEAR * NEAR) break;
            if (farChange <= farChunk || clock > until) {
                LongArrayList list = changes.remove(change);
                change(change, list);
                Pace.changed(list.size() / 2, System.nanoTime() - clock);
                clock = Pace.took(Pace.BLOCKS, clock);
            } else {
                waiting.remove(chunk);
                build((int) (chunk >> 32), (int) chunk);
                Pace.built(System.nanoTime() - clock);
                clock = Pace.took(Pace.CHUNKS, clock);
            }
        }
        draw();
    }

    /** How far the nearest one is that is known to be other than it should be. */
    private int nearest(int cx, int cz) {
        int far = Integer.MAX_VALUE;
        if (!changes.isEmpty()) far = far(nearest(changes.keySet(), cx, cz), cx, cz);
        if (!waiting.isEmpty()) far = Math.min(far, far(nearest(waiting, cx, cz), cx, cz));
        return far;
    }

    private static int far(long key, int cx, int cz) {
        int dx = (int) (key >> 32) - cx, dz = (int) key - cz;
        return dx * dx + dz * dz;
    }

    private static long nearest(LongSet keys, int cx, int cz) {
        long best = 0;
        int nearest = Integer.MAX_VALUE;
        for (LongIterator i = keys.iterator(); i.hasNext(); ) {
            long key = i.nextLong();
            int far = far(key, cx, cz);
            if (far >= nearest) continue;
            nearest = far;
            best = key;
        }
        return best;
    }

    /** Chunks that are not as they should be yet. */
    int waiting() {
        return waiting.size() + changes.size() + unsure.size();
    }

    int waiting(int x, int z, int wide) {
        int count = 0;
        for (int i = x - wide; i <= x + wide; i++) for (int j = z - wide; j <= z + wide; j++) if (waiting.contains(key(i, j)) || changes.containsKey(key(i, j)) || unsure.contains(key(i, j))) count++;
        return count;
    }

    private void build(int x, int z) {
        int[][] cells = replay.open(x, z);
        if (cells == null) return;
        boolean lit = replay.lit(x, z);
        FlattenedChunk chunk = lit ? new Light.Lit(world, x, z) : new FlattenedChunk(world, x, z);
        int count = Math.min(chunk.sections.length, cells.length);
        while (count > 0 && cells[count - 1] == null) count--;
        for (int i = 0; i < count; i++) {
            ChunkSection s = chunk.getOrCreateSection(i << 4, false);
            if (cells[i] == null) continue;
            int last = 0;
            BlockState state = null;
            for (int n = 0; n < 4096; n++) {
                int cell = cells[i][n];
                if (cell == 0) continue;
                if (cell >> 4 != last || state == null) state = states.get(last = cell >> 4);
                s.setBlockState(n & 15, n >> 8, n >> 4 & 15, state);
                if ((cell & 15) != 0) s.setMeta(n & 15, n >> 8, n >> 4 & 15, cell & 15);
            }
        }
        chunk.populateHeightMapOnly();
        world.chunks().put(chunk);
        contents.built(chunk);
        if (lit) {
            for (int y = 0; y < Math.min(chunk.sections.length, Math.max(count, replay.lightTop(x, z))); y++) for (LightType type : LightType.values()) {
                byte[] now = replay.light(x, y, z, type == LightType.SKY);
                if (now != null) {
                    light.put(chunk, y, type, now);
                    count = Math.max(count, y + 1);
                } else if (chunk.sections[y] != null) light.put(chunk, y, type, light.plain(type));
            }
        } else light.added(chunk);
        world.setBlocksDirty(x << 4, 0, z << 4, x << 4 | 15, count << 4, z << 4 | 15); // and the neighbours, they saw a hole here
    }

    private void change(long key, LongArrayList list) {
        FlattenedChunk chunk = world.chunks().at((int) (key >> 32), (int) key);
        IntOpenHashSet other = lights.remove(key);
        if (chunk == null) return;
        java.util.Arrays.fill(tops, 0);
        int columns = 0;
        long[] places = new long[list.size() / 2];
        int count = 0;
        for (int i = 0; i < list.size(); i += 2) {
            long at = list.getLong(i);
            int cell = (int) list.getLong(i + 1), x = Light.x(at) & 15, y = Light.y(at), z = Light.z(at) & 15;
            BlockState now = states.get(cell >> 4);
            if (chunk.getBlockState(x, y, z) == now && chunk.getBlockMeta(x, y, z) == (cell & 15)) continue;
            ChunkSection s = chunk.getOrCreateSection(y, true);
            s.setBlockState(x, y & 15, z, now);
            s.setMeta(x, y & 15, z, cell & 15);
            places[count++] = at;
            if (tops[z << 4 | x] == 0) touched[columns++] = z << 4 | x;
            tops[z << 4 | x] = Math.max(tops[z << 4 | x], y + 1);
        }
        if (count > 0) {
            int[] was = new int[columns];
            for (int i = 0; i < columns; i++) was[i] = height(chunk, touched[i] & 15, touched[i] >> 4, tops[touched[i]]);
            light.changed(chunk, touched, was, columns, places, count);
        }
        if (other != null && chunk instanceof Light.Lit) for (IntIterator i = other.iterator(); i.hasNext(); ) {
            int half = i.nextInt(), y = half >> 1;
            LightType type = (half & 1) != 0 ? LightType.SKY : LightType.BLOCK;
            byte[] now = replay.light(chunk.x, y, chunk.z, type == LightType.SKY);
            light.put(chunk, y, type, now == null ? light.plain(type) : now);
        }
        contents.changed(chunk);
    }

    /** Finds the height of a column anew. @param top over the highest block that has changed. @return the height before */
    private static int height(FlattenedChunk chunk, int x, int z, int top) {
        int was = chunk.getHeight(x, z), now = Math.max(was, top);
        while (now > 0 && Block.BLOCKS_LIGHT_OPACITY[chunk.getBlockId(x, now - 1, z)] == 0) now--;
        if (now != was) {
            ((HeightAccess) chunk).blackbox$height(x, z, (short) now);
            chunk.minHeightmapValue = Math.min(chunk.minHeightmapValue, now);
        }
        return was;
    }

    private void draw() {
        for (LongIterator i = light.dirty.iterator(); i.hasNext(); ) {
            long at = i.nextLong();
            int x = Light.x(at) << 4, y = Light.y(at) << 4, z = Light.z(at) << 4;
            world.setBlocksDirty(x + 1, y + 1, z + 1, x + 14, y + 14, z + 14); // the renderer takes one more on every side
        }
        light.dirty.clear();
    }
}
