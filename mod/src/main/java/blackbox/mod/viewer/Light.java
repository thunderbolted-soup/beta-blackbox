package blackbox.mod.viewer;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.Block;
import net.minecraft.world.LightType;
import net.modificationstation.stationapi.api.block.BlockState;
import net.modificationstation.stationapi.impl.world.chunk.ChunkSection;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;

/**
 * Light worked out from the blocks, by the rules of the game, for chunks whose light is not in the recording: old ones
 * have none. It is what the light should be, not what it was. Chunks that are not here are walls, and those that brought
 * their light with them, {@link Lit}, shine into the others but stay as they were.
 */
final class Light {
    /** Its light is the recorded one, with the mistakes that were in it. */
    static final class Lit extends FlattenedChunk {
        Lit(net.minecraft.world.World world, int x, int z) {
            super(world, x, z);
        }
    }

    private static final byte[] DARK = new byte[2048], DAY = new byte[2048];

    static {
        java.util.Arrays.fill(DAY, (byte) 255);
    }

    private static final int[] DX = {-1, 1, 0, 0, 0, 0}, DY = {0, 0, -1, 1, 0, 0}, DZ = {0, 0, 0, 0, -1, 1};

    private final ReplayChunks chunks;
    private final boolean sky;
    private final int top;
    private final LongArrayFIFOQueue spread = new LongArrayFIFOQueue(), dark = new LongArrayFIFOQueue();
    /** Sections to be drawn again: x and z of the chunk and y of the section, as {@link #at} packs them. */
    final LongOpenHashSet dirty = new LongOpenHashSet();

    Light(ReplayWorld world) {
        chunks = world.chunks();
        sky = !world.dimension.hasCeiling;
        top = world.getTopY();
    }

    static long at(int x, int y, int z) {
        return (long) (x & 0x3FFFFFF) << 38 | (long) (z & 0x3FFFFFF) << 12 | y & 0xFFF;
    }

    static int x(long at) {
        return (int) (at >> 38);
    }

    static int y(long at) {
        return (int) at & 0xFFF;
    }

    static int z(long at) {
        return (int) (at << 26 >> 38);
    }

    private static int get(FlattenedChunk c, LightType type, int x, int y, int z) {
        return c.getLight(type, x & 15, y, z & 15);
    }

    private void set(FlattenedChunk c, LightType type, int x, int y, int z, int light) {
        ChunkSection s = c.getOrCreateSection(y, true);
        s.setLight(type, x & 15, y & 15, z & 15, light);
        touch(x, y, z);
    }

    /** What is seen there has changed. */
    void touch(int x, int y, int z) {
        dirty.add(at(x >> 4, y >> 4, z >> 4));
        // a face takes the light of the block in front of it, and corners look one further
        int fx = x & 15, fy = y & 15, fz = z & 15;
        if (fx == 0) dirty.add(at((x >> 4) - 1, y >> 4, z >> 4));
        if (fx == 15) dirty.add(at((x >> 4) + 1, y >> 4, z >> 4));
        if (fz == 0) dirty.add(at(x >> 4, y >> 4, (z >> 4) - 1));
        if (fz == 15) dirty.add(at(x >> 4, y >> 4, (z >> 4) + 1));
        if (fy == 0 && y > 0) dirty.add(at(x >> 4, (y >> 4) - 1, z >> 4));
        if (fy == 15 && y + 1 < top) dirty.add(at(x >> 4, (y >> 4) + 1, z >> 4));
    }

    /** Puts recorded light into half a section. @return whether it is another one than before */
    boolean put(FlattenedChunk c, int section, LightType type, byte[] now) {
        ChunkSection s = c.getOrCreateSection(section << 4, true);
        if (s == null) return false; // this game has no world so high
        byte[] was = s.getLightArray(type).data;
        int count = 0;
        for (int i = 0; i < was.length; i++) {
            if (was[i] == now[i]) continue;
            int x = i >> 7, y = i >> 3 & 15, z = (i & 7) << 1;
            if (count++ == 0 || x == 0 || x == 15 || y == 0 || y == 15) touch(c.x << 4 | x, section << 4 | y, c.z << 4 | z);
            if (z == 14) touch(c.x << 4 | x, section << 4 | y, c.z << 4 | 15);
            else if (z == 0) touch(c.x << 4 | x, section << 4 | y, c.z << 4);
            was[i] = now[i];
        }
        return count > 0;
    }

    /** What the game takes the light for where nothing is written down. */
    byte[] plain(LightType type) {
        return type == LightType.SKY && sky ? DAY : DARK;
    }

    private static int fades(BlockState s) {
        return Math.max(1, Block.BLOCKS_LIGHT_OPACITY[s.getBlock().id]);
    }

    /** A chunk has just been put into the world, all dark; its heights are known. */
    void added(FlattenedChunk c) {
        int sections = 0;
        for (int i = 0; i < c.sections.length; i++) if (c.sections[i] != null) sections = i + 1;
        int high = sections << 4;
        for (int i = 0; i < sections; i++) {
            ChunkSection s = c.sections[i];
            if (!s.isEmpty()) for (int n = 0; n < 4096; n++) {
                BlockState state = s.getBlockState(n & 15, n >> 8, n >> 4 & 15);
                int shines = state.getLuminance();
                if (shines == 0) continue;
                int x = c.x << 4 | n & 15, y = i << 4 | n >> 8, z = c.z << 4 | n >> 4 & 15;
                s.setLight(LightType.BLOCK, n & 15, n >> 8, n >> 4 & 15, shines);
                spread.enqueue(at(x, y, z));
            }
        }
        borders(c, LightType.BLOCK, high);
        spread(LightType.BLOCK);
        if (!sky) return;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int h = c.getHeight(x, z), wx = c.x << 4 | x, wz = c.z << 4 | z;
            for (int y = h; y < high; y++) c.sections[y >> 4].setLight(LightType.SKY, x, y & 15, z, 15);
            // only beside a higher column is there anything left to light up
            int until = h + 1;
            for (int d = 0; d < 6; d++) {
                if (DY[d] != 0) continue;
                FlattenedChunk n = chunks.at(wx + DX[d] >> 4, wz + DZ[d] >> 4);
                if (n != null) until = Math.max(until, n.getHeight(wx + DX[d] & 15, wz + DZ[d] & 15));
            }
            for (int y = h; y < Math.min(until, top); y++) spread.enqueue(at(wx, y, wz));
        }
        borders(c, LightType.SKY, high);
        spread(LightType.SKY);
    }

    /** The light of the neighbours comes in. */
    private void borders(FlattenedChunk c, LightType type, int high) {
        for (int side = 0; side < 6; side++) {
            if (DY[side] != 0) continue;
            FlattenedChunk n = chunks.at(c.x + DX[side], c.z + DZ[side]);
            if (n == null) continue;
            for (int i = 0; i < 16; i++) {
                int x = DX[side] == 0 ? i : DX[side] < 0 ? 15 : 0, z = DZ[side] == 0 ? i : DZ[side] < 0 ? 15 : 0;
                for (int y = 0; y < high; y++) if (get(n, type, x, y, z) > 1) spread.enqueue(at(n.x << 4 | x, y, n.z << 4 | z));
            }
        }
    }

    private void spread(LightType type) {
        while (!spread.isEmpty()) {
            long p = spread.dequeueLong();
            int x = x(p), y = y(p), z = z(p);
            FlattenedChunk c = chunks.at(x >> 4, z >> 4);
            if (c == null) continue;
            int light = get(c, type, x, y, z);
            if (light < 2) continue;
            for (int d = 0; d < 6; d++) {
                int nx = x + DX[d], ny = y + DY[d], nz = z + DZ[d];
                if (ny < 0 || ny >= top) continue;
                FlattenedChunk n = nx >> 4 == c.x && nz >> 4 == c.z ? c : chunks.at(nx >> 4, nz >> 4);
                if (n == null || n instanceof Lit) continue;
                int has = get(n, type, nx, ny, nz);
                if (has >= light - 1) continue;
                int gets = light - fades(n.getBlockState(nx & 15, ny, nz & 15));
                if (gets <= has) continue;
                set(n, type, nx, ny, nz, gets);
                spread.enqueue(at(nx, ny, nz));
            }
        }
    }

    // ---- blocks that change

    /** @param columns that have something new in them, z * 16 + x, so many of them, and how high they were; the new blocks and heights are there already */
    void changed(FlattenedChunk c, int[] columns, int[] heights, int wide, long[] places, int count) {
        if (c instanceof Lit) { // its light is told of by itself
            for (int i = 0; i < count; i++) touch(x(places[i]), y(places[i]), z(places[i]));
            return;
        }
        for (int i = 0; i < count; i++) {
            int x = x(places[i]), y = y(places[i]), z = z(places[i]);
            set(c, LightType.BLOCK, x, y, z, get(c, LightType.BLOCK, x, y, z)); // drawn again whatever the light does
            take(c, LightType.BLOCK, x, y, z);
        }
        unlight(LightType.BLOCK);
        for (int i = 0; i < count; i++) {
            int x = x(places[i]), y = y(places[i]), z = z(places[i]), shines = c.getBlockState(x & 15, y, z & 15).getLuminance();
            if (shines > get(c, LightType.BLOCK, x, y, z)) set(c, LightType.BLOCK, x, y, z, shines);
            around(x, y, z);
        }
        spread(LightType.BLOCK);
        if (!sky) return;
        for (int i = 0; i < wide; i++) {
            int x = c.x << 4 | columns[i] & 15, z = c.z << 4 | columns[i] >> 4, was = heights[i], now = c.getHeight(x & 15, z & 15);
            for (int y = was; y < now; y++) take(c, LightType.SKY, x, y, z);
        }
        for (int i = 0; i < count; i++) {
            int x = x(places[i]), y = y(places[i]), z = z(places[i]);
            if (y < c.getHeight(x & 15, z & 15)) take(c, LightType.SKY, x, y, z);
        }
        unlight(LightType.SKY);
        for (int i = 0; i < wide; i++) {
            int x = c.x << 4 | columns[i] & 15, z = c.z << 4 | columns[i] >> 4, was = heights[i], now = c.getHeight(x & 15, z & 15);
            for (int y = now; y < was; y++) {
                set(c, LightType.SKY, x, y, z, 15);
                spread.enqueue(at(x, y, z));
            }
        }
        for (int i = 0; i < count; i++) around(x(places[i]), y(places[i]), z(places[i]));
        spread(LightType.SKY);
    }

    private void around(int x, int y, int z) {
        spread.enqueue(at(x, y, z));
        for (int d = 0; d < 6; d++) if (y + DY[d] >= 0 && y + DY[d] < top) spread.enqueue(at(x + DX[d], y + DY[d], z + DZ[d]));
    }

    private void take(FlattenedChunk c, LightType type, int x, int y, int z) {
        int light = get(c, type, x, y, z);
        if (light == 0) return;
        set(c, type, x, y, z, 0);
        dark.enqueue(at(x, y, z));
        dark.enqueue(light);
    }

    /** Takes away what came from the places that went dark, and keeps the edge of what did not. */
    private void unlight(LightType type) {
        while (!dark.isEmpty()) {
            long p = dark.dequeueLong();
            int light = (int) dark.dequeueLong(), x = x(p), y = y(p), z = z(p);
            for (int d = 0; d < 6; d++) {
                int nx = x + DX[d], ny = y + DY[d], nz = z + DZ[d];
                if (ny < 0 || ny >= top) continue;
                FlattenedChunk n = chunks.at(nx >> 4, nz >> 4);
                if (n == null) continue;
                int has = get(n, type, nx, ny, nz);
                if (has == 0) continue;
                boolean own = type == LightType.SKY && ny >= n.getHeight(nx & 15, nz & 15);
                if (own || has >= light || n instanceof Lit) {
                    spread.enqueue(at(nx, ny, nz));
                    continue;
                }
                take(n, type, nx, ny, nz);
                int shines = type == LightType.BLOCK ? n.getBlockState(nx & 15, ny, nz & 15).getLuminance() : 0;
                if (shines > 0) {
                    set(n, type, nx, ny, nz, shines);
                    spread.enqueue(at(nx, ny, nz));
                }
            }
        }
    }
}
