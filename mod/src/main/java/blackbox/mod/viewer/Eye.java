package blackbox.mod.viewer;

import net.minecraft.entity.LivingEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.World;

/** The free camera: the game looks from a creature, so it is one, but nobody else sees it. */
final class Eye extends LivingEntity {
    Eye(World world) {
        super(world);
        standingEyeHeight = 1.62F;
        health = 20;
    }

    void look(double x, double y, double z, float yaw, float pitch) {
        this.x = prevX = lastTickX = x;
        this.y = prevY = lastTickY = y;
        this.z = prevZ = lastTickZ = z;
        this.yaw = prevYaw = yaw;
        this.pitch = prevPitch = pitch;
        boundingBox.set(x - 0.1, y - 0.1, z - 0.1, x + 0.1, y + 0.1, z + 0.1);
    }

    @Override
    public void tick() {
    }

    @Override
    public boolean isInsideWall() {
        return false;
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
    }

    @Override
    public void writeNbt(NbtCompound nbt) {
    }

    @Override
    public void readNbt(NbtCompound nbt) {
    }
}
