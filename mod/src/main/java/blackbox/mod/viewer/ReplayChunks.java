package blackbox.mod.viewer;

import net.minecraft.client.gui.screen.LoadingDisplay;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.chunk.EmptyChunk;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;

import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * The chunks that have been taken out of the recording so far; everywhere else there is nothing. The game thread puts
 * them here, EntityCulling reads them on its own thread.
 */
final class ReplayChunks implements ChunkSource {
    /** Wider than the recording ever is, so that two chunks of it never want the same place. */
    private static final int WIDTH = 64;

    private final AtomicReferenceArray<FlattenedChunk> all = new AtomicReferenceArray<>(WIDTH * WIDTH);
    private final Chunk nothing;

    ReplayChunks(World world) {
        nothing = new EmptyChunk(world, new byte[32768], 0, 0);
    }

    private static int place(int x, int z) {
        return (x & WIDTH - 1) * WIDTH + (z & WIDTH - 1);
    }

    /** Null when it is not here. */
    FlattenedChunk at(int x, int z) {
        FlattenedChunk c = all.get(place(x, z));
        return c != null && c.x == x && c.z == z ? c : null;
    }

    void put(FlattenedChunk chunk) {
        chunk.loaded = true;
        all.set(place(chunk.x, chunk.z), chunk);
    }

    void remove(int x, int z) {
        if (at(x, z) != null) all.set(place(x, z), null);
    }

    @Override
    public boolean isChunkLoaded(int x, int z) {
        return at(x, z) != null;
    }

    @Override
    public Chunk getChunk(int x, int z) {
        Chunk c = at(x, z);
        return c == null ? nothing : c;
    }

    @Override
    public Chunk loadChunk(int x, int z) {
        return getChunk(x, z);
    }

    @Override
    public void decorate(ChunkSource source, int x, int z) {
    }

    @Override
    public boolean save(boolean entities, LoadingDisplay display) {
        return true;
    }

    @Override
    public boolean tick() {
        return false;
    }

    @Override
    public boolean canSave() {
        return false;
    }

    @Override
    public String getDebugInfo() {
        return "Blackbox";
    }
}
