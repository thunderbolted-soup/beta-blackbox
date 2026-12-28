package blackbox.mod.viewer;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.stat.Stat;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.World;

/** The player of the recording. It is put where it was and does nothing itself, whatever keys are pressed. */
final class Puppet extends ClientPlayerEntity {
    Puppet(Minecraft mc, World world) {
        super(mc, world, mc.session, world.dimension.id);
    }

    void stand(double x, double y, double z, double feet) {
        this.x = x;
        this.y = y;
        this.z = z;
        cameraOffset = (float) (feet + standingEyeHeight - y);
        boundingBox.set(x - width / 2, feet, z - width / 2, x + width / 2, feet + height, z + width / 2);
    }

    /** In a bed, or up again. */
    void lie(boolean asleep) {
        if (sleeping == asleep) return;
        sleeping = asleep;
        standingEyeHeight = asleep ? 0.2F : 1.62F;
        setBoundingBoxSpacing(asleep ? 0.2F : 0.6F, asleep ? 0.2F : 1.8F);
    }

    /** The bed is found when it is drawn: only then the world is surely there. */
    void findBed() {
        if (!sleeping) return;
        sleepingPos = new Vec3i(MathHelper.floor(x), MathHelper.floor(y), MathHelper.floor(z));
        int way = world.getBlockMeta(sleepingPos.x, sleepingPos.y, sleepingPos.z) & 3;
        sleepOffsetX = way == 1 ? 1.8F : way == 3 ? -1.8F : 0;
        sleepOffsetZ = way == 0 ? -1.8F : way == 2 ? 1.8F : 0;
    }

    /** The game looks for a free place upwards here. */
    @Override
    public void teleportTop() {
        standingEyeHeight = 1.62F;
        setBoundingBoxSpacing(0.6F, 1.8F);
        health = 20;
    }

    @Override
    public void tick() {
    }

    @Override
    public void tickMovement() {
    }

    @Override
    public void move(double dx, double dy, double dz) {
    }

    @Override
    public void changeLookDirection(float yaw, float pitch) {
    }

    @Override
    public void updateKey(int key, boolean down) {
    }

    @Override
    public void increaseStat(Stat stat, int amount) {
    }

    @Override
    public boolean isInsideWall() {
        return false; // the game would switch the view, and put a block over it
    }
}
