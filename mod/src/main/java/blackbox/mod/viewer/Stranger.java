package blackbox.mod.viewer;

import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.World;

/** Stands in for an entity that this game does not know or cannot draw: the game draws a white box for one like this. */
final class Stranger extends Entity {
    Stranger(World world) {
        super(world);
        setBoundingBoxSpacing(0.6F, 0.9F);
    }

    @Override
    protected void initDataTracker() {
    }

    @Override
    protected void readNbt(NbtCompound nbt) {
    }

    @Override
    protected void writeNbt(NbtCompound nbt) {
    }
}
