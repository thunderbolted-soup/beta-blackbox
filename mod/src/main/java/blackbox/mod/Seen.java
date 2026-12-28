package blackbox.mod;

import net.minecraft.block.Block;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.modificationstation.stationapi.impl.world.chunk.ChunkSection;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;
import net.minecraft.world.LightType;

/**
 * What a section was built from: the light of its blocks and of those one block around, and a sum of the blocks. Made by the
 * thread that builds. Its light is what the renderer sees: the brighter of the two, the sky as dark as it was then.
 */
final class Seen {
    static final int SIDE = 18;

    final int x, y, z;
    /** Runs of the same light, by y, z, x: how many less one, and the light. */
    final byte[] light;
    final int[] layers = new int[SIDE];
    int sum;
    // about the work itself
    long tick, nanos, began;
    boolean done;

    /** @param side of the arrays, which go by y, z, x and begin at the margin before the section */
    Seen(int x, int y, int z, int[] ids, byte[] metas, byte[] lights, int side, int margin) {
        this.x = x;
        this.y = y;
        this.z = z;
        byte[] runs = new byte[SIDE * SIDE * SIDE];
        int used = 0, run = 0, last = -1, sum = 0;
        for (int dy = 0; dy < SIDE; dy++) {
            int layer = 0;
            for (int dz = 0; dz < SIDE; dz++) {
                int at = ((dy + margin - 1) * side + dz + margin - 1) * side + margin - 1;
                for (int dx = 0; dx < SIDE; dx++, at++) {
                    layer = layer * 31 + look(ids[at], metas[at]);
                    int l = lights[at] & 15;
                    if (l == last && run < 16) run++;
                    else {
                        if (last >= 0) runs[used++] = (byte) (run - 1 << 4 | last);
                        last = l;
                        run = 1;
                    }
                }
            }
            layers[dy] = layer;
            sum = sum * 31 + layer;
        }
        runs[used++] = (byte) (run - 1 << 4 | last);
        light = java.util.Arrays.copyOf(runs, used);
        this.sum = sum * 31 + java.util.Arrays.hashCode(light);
    }

    /** A block as far as it can be seen: a cactus counts its age, leaves remember that a tree was cut, and the game tells the renderer nothing. */
    private static int look(int id, int meta) {
        if (id < Block.BLOCKS_IGNORE_META_UPDATE.length && !Block.BLOCKS_IGNORE_META_UPDATE[id] || id == Block.FIRE.id) meta = 0;
        else if (id == Block.LEAVES.id) meta &= 3;
        return id << 4 | meta & 15;
    }

    /** What the light was there, or -1 when it is not one of its places. */
    int lightAt(int wx, int wy, int wz) {
        int dx = wx - (x << 4) + 1, dy = wy - (y << 4) + 1, dz = wz - (z << 4) + 1;
        if (dx < 0 || dy < 0 || dz < 0 || dx >= SIDE || dy >= SIDE || dz >= SIDE) return -1;
        int left = (dy * SIDE + dz) * SIDE + dx;
        for (byte run : light) {
            left -= ((run & 255) >> 4) + 1;
            if (left < 0) return run & 15;
        }
        return -1;
    }

    /** What is different in the world now. */
    static final class Difference {
        int x, y, z, was, now, places;
        /** A layer of blocks, when it is not the light. */
        boolean blocks;
    }

    /** Null when nothing is, or when a chunk around it is not there. Game thread. */
    Difference compare(World world, boolean blocks) {
        int ox = (x << 4) - 1, oy = (y << 4) - 1, oz = (z << 4) - 1;
        FlattenedChunk[] around = new FlattenedChunk[9];
        for (int i = 0; i < 9; i++) {
            int cx = x - 1 + i % 3, cz = z - 1 + i / 3;
            if (!world.getChunkSource().isChunkLoaded(cx, cz) || !(world.getChunk(cx, cz) instanceof FlattenedChunk c)) return null;
            around[i] = c;
        }
        int dark = world.ambientDarkness, bottom = world.getBottomY(), top = world.getTopY(), bare = Math.max(0, (world.dimension.hasCeiling ? 0 : 15) - dark), above = Math.max(0, 15 - dark);
        Difference d = null;
        int at = -1, left = 0, was = 0;
        for (int dy = 0; dy < SIDE; dy++) {
            int wy = oy + dy, layer = 0;
            boolean inside = wy >= bottom && wy < top;
            int index = inside ? world.sectionCoordToIndex(wy >> 4) : -1;
            for (int dz = 0; dz < SIDE; dz++) {
                int wz = oz + dz, row = ((wz >> 4) - z + 1) * 3;
                for (int dx = 0; dx < SIDE; dx++) {
                    if (left == 0) {
                        int run = light[++at] & 255;
                        left = (run >> 4) + 1;
                        was = run & 15;
                    }
                    left--;
                    int wx = ox + dx, now, block = 0;
                    ChunkSection s = !inside ? null : around[row + (wx >> 4) - x + 1].sections[index];
                    if (s == null) now = inside ? bare : wy >= top ? above : 0;
                    else {
                        int cell = (wx & 15) << 8 | (wy & 15) << 4 | wz & 15;
                        now = Math.max(s.getLight(LightType.SKY, cell) - dark, s.getLight(LightType.BLOCK, cell));
                        if (blocks) block = look(s.getBlockState(wx & 15, wy & 15, wz & 15).getBlock().id, s.getMeta(cell));
                    }
                    if (blocks) layer = layer * 31 + block;
                    if (now == was || !shows(world, wx, wy, wz)) continue;
                    if (d == null) {
                        d = new Difference();
                        d.x = wx;
                        d.y = wy;
                        d.z = wz;
                        d.was = was;
                        d.now = now;
                    }
                    d.places++;
                }
            }
            if (blocks && layer != layers[dy] && dy > 0 && dy < SIDE - 1) {
                d = new Difference();
                d.blocks = true;
                d.x = x << 4;
                d.y = wy;
                d.z = z << 4;
                return d;
            }
        }
        return d;
    }

    /** Whether the light here falls on a side of a block of this section: in the middle of the air nobody sees it. */
    private boolean shows(World w, int wx, int wy, int wz) {
        if (Block.BLOCKS_OPAQUE[w.getBlockId(wx, wy, wz)]) return false;
        return solid(w, wx - 1, wy, wz) || solid(w, wx + 1, wy, wz) || solid(w, wx, wy - 1, wz) || solid(w, wx, wy + 1, wz) || solid(w, wx, wy, wz - 1) || solid(w, wx, wy, wz + 1);
    }

    private boolean solid(World w, int wx, int wy, int wz) {
        return wx >> 4 == x && wy >> 4 == y && wz >> 4 == z && w.getBlockId(wx, wy, wz) != 0;
    }
}
