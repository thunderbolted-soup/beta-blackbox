package blackbox.mod.viewer;

import blackbox.core.SkyTick;
import net.minecraft.entity.Entity;
import net.minecraft.client.gui.screen.LoadingDisplay;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSource;
import net.minecraft.world.dimension.Dimension;
import net.minecraft.world.storage.EmptyWorldStorage;

/**
 * A world in which nothing happens by itself, docs/adr/0030. Its storage has no files, its chunks come from a recording,
 * it does not tick, and whoever tries to change it is not heard. To the game and its mods it looks like the world of a
 * server: such worlds are not saved, not generated and not recorded.
 */
final class ReplayWorld extends World {
    ReplayWorld(int dimension, long seed) {
        super(new EmptyWorldStorage(), "Blackbox", Dimension.fromId(dimension), seed);
        isRemote = true;
        setSpawnPos(new Vec3i(0, 64, 0));
    }

    @Override
    protected ChunkSource createChunkCache() {
        return new ReplayChunks(this);
    }

    ReplayChunks chunks() {
        return (ReplayChunks) chunkSource;
    }

    /** The hour and the weather as they were at the end of this tick, coming from the one before. */
    void sky(SkyTick before, SkyTick now) {
        rainGradientPrev = before.rain;
        rainGradient = now.rain;
        thunderGradientPrev = before.thunder;
        thunderGradient = now.thunder;
        getProperties().setRaining(now.rain > 0);
        getProperties().setThundering(now.thunder > 0);
        setTime(now.time);
        dark(now.darkness);
    }

    /** Puts the sun where it was; the weather is not known. */
    void clock(long time) {
        rainGradientPrev = rainGradient = thunderGradientPrev = thunderGradient = 0;
        setTime(time);
        dark(getAmbientDarkness(1));
    }

    private void dark(int darkness) {
        if (darkness == ambientDarkness) return;
        ambientDarkness = darkness;
        for (Object listener : eventListeners) ((net.minecraft.world.event.listener.GameEventListener) listener).notifyAmbientDarknessChanged();
    }

    // ---- time stands still

    @Override
    public void tick() {
    }

    @Override
    public void tickEntities() {
    }

    @Override
    public void tickChunks() {
    }

    @Override
    public void displayTick(int x, int y, int z) {
    }

    @Override
    protected void manageChunkUpdatesAndEvents() {
    }

    @Override
    protected void updateWeatherCycles() {
    }

    @Override
    public boolean processScheduledTicks(boolean flush) {
        return false;
    }

    @Override
    public void scheduleBlockUpdate(int x, int y, int z, int id, int tickRate) {
    }

    /** Nothing for the light thread of Shineko to do either: it only takes what is queued here. */
    @Override
    public void queueLightUpdate(LightType type, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, boolean join) {
    }

    @Override
    public void queueLightUpdate(LightType type, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    }

    @Override
    public boolean doLightingUpdates() {
        return false;
    }

    // ---- nobody changes anything

    @Override
    public boolean setBlockWithoutNotifyingNeighbors(int x, int y, int z, int id, int meta) {
        return false;
    }

    @Override
    public boolean setBlockWithoutNotifyingNeighbors(int x, int y, int z, int id) {
        return false;
    }

    @Override
    public boolean setBlockMetaWithoutNotifyingNeighbors(int x, int y, int z, int meta) {
        return false;
    }

    /** Only the viewer puts anybody here, through {@link #show}. */
    @Override
    public boolean spawnEntity(Entity entity) {
        return entity instanceof Puppet && show(entity);
    }

    @SuppressWarnings("unchecked")
    boolean show(Entity entity) {
        if (entities.contains(entity)) return false;
        entities.add(entity);
        if (entity instanceof Puppet) players.add(entity);
        notifyEntityAdded(entity);
        return true;
    }

    // ---- nothing is written

    @Override
    public void saveWithLoadingDisplay(boolean entities, LoadingDisplay display) {
    }

    @Override
    public boolean attemptSaving(int i) {
        return true;
    }

    @Override
    public void checkSessionLock() {
    }

    @Override
    public void loadChunksNearEntity(Entity entity) {
    }

    @Override
    public Chunk getChunk(int chunkX, int chunkZ) {
        return chunkSource.getChunk(chunkX, chunkZ);
    }
}
