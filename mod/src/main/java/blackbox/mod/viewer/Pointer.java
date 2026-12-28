package blackbox.mod.viewer;

import blackbox.mod.viewer.mixin.FrustumAccess;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/** From the screen into the world and back, by the matrices the last frame was drawn with: whatever the mods did to the view is in them. */
final class Pointer {
    private static final double FAR = 128;

    final ReplayWorld world;
    /** Where the matrices have their zero. */
    private final double x, y, z;
    private final double[] clip = new double[16];
    /** The ray from the eye through the pointer. Null when there is none. */
    private Vec3d from, to;
    /** The block it meets, or null, and how far away that is, squared. */
    final HitResult block;
    private final double wall;

    /** @param right from the middle of the picture to its edge -1 to 1; so is up */
    Pointer(ReplayWorld world, LivingEntity camera, float part, double right, double up) {
        this.world = world;
        x = camera.lastTickX + (camera.x - camera.lastTickX) * part;
        y = camera.lastTickY + (camera.y - camera.lastTickY) * part;
        z = camera.lastTickZ + (camera.z - camera.lastTickZ) * part;
        float[] m = FrustumAccess.blackbox$last().clipMatrix;
        for (int i = 0; i < 16; i++) clip[i] = m[i];
        double[] near = back(right, up, -1), far = back(right, up, 0.9);
        if (near == null || far == null) {
            block = null;
            wall = 0;
            return;
        }
        double dx = far[0] - near[0], dy = far[1] - near[1], dz = far[2] - near[2], length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        from = Vec3d.create(x + near[0], y + near[1], z + near[2]);
        to = Vec3d.create(from.x + dx / length * FAR, from.y + dy / length * FAR, from.z + dz / length * FAR);
        block = world.raycast(Vec3d.create(from.x, from.y, from.z), Vec3d.create(to.x, to.y, to.z)); // it changes what it is given
        wall = block == null ? FAR * FAR : squared(block.pos);
    }

    private double squared(Vec3d p) {
        double dx = p.x - from.x, dy = p.y - from.y, dz = p.z - from.z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** How far away the box is met, squared, or -1 when it is not, or stands behind a block. */
    double meets(Box box) {
        if (from == null) return -1;
        HitResult hit = box.expand(0.1, 0.1, 0.1).raycast(from, to);
        if (hit == null) return -1;
        double far = squared(hit.pos);
        return far <= wall ? far : -1;
    }

    /** A place in the world on the screen, -1 to 1 to the right and up; null when it is behind the eye. */
    double[] project(double px, double py, double pz) {
        double[] p = {px - x, py - y, pz - z, 1}, r = new double[4];
        for (int row = 0; row < 4; row++) for (int i = 0; i < 4; i++) r[row] += clip[i * 4 + row] * p[i];
        return r[3] <= 0 ? null : new double[]{r[0] / r[3], r[1] / r[3]};
    }

    /** What is projected there, seen from the zero: four equations solved by elimination. */
    private double[] back(double right, double up, double deep) {
        double[][] a = new double[4][5];
        double[] is = {right, up, deep, 1};
        for (int row = 0; row < 4; row++) {
            for (int i = 0; i < 4; i++) a[row][i] = clip[i * 4 + row];
            a[row][4] = is[row];
        }
        for (int i = 0; i < 4; i++) {
            int best = i;
            for (int row = i + 1; row < 4; row++) if (Math.abs(a[row][i]) > Math.abs(a[best][i])) best = row;
            double[] pivot = a[best];
            a[best] = a[i];
            a[i] = pivot;
            if (Math.abs(pivot[i]) < 1e-12) return null;
            for (int row = 0; row < 4; row++) {
                if (row == i) continue;
                double by = a[row][i] / pivot[i];
                for (int n = i; n < 5; n++) a[row][n] -= by * pivot[n];
            }
        }
        double w = a[3][4] / a[3][3];
        return new double[]{a[0][4] / a[0][0] / w, a[1][4] / a[1][1] / w, a[2][4] / a[2][2] / w};
    }
}
