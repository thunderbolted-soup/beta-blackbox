package blackbox.mod.mixin;

import blackbox.mod.Renders;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Who tells the renderer that something looks different, before Halite takes it over. */
@Mixin(value = WorldRenderer.class, priority = 1500)
abstract class RenderMarksMixin {
    @Shadow private Minecraft client;
    @Shadow private World world;
    @Shadow private int entityRenderCooldown;

    @WrapMethod(method = "blockUpdate")
    private void blackbox$block(int x, int y, int z, Operation<Void> original) {
        Renders.marks("block", x, y, z, true);
        original.call(x, y, z);
        Renders.marked();
    }

    @WrapMethod(method = "setBlocksDirty")
    private void blackbox$blocks(int x, int y, int z, int maxX, int maxY, int maxZ, Operation<Void> original) {
        Renders.marks("block", x, y, z, x == maxX && y == maxY && z == maxZ);
        original.call(x, y, z, maxX, maxY, maxZ);
        Renders.marked();
    }

    /** Shineko calls it when it has lit a section. */
    @WrapMethod(method = "markDirty(IIIIII)V")
    private void blackbox$light(int x, int y, int z, int maxX, int maxY, int maxZ, Operation<Void> original) {
        Renders.marks("light", x, y, z, false);
        original.call(x, y, z, maxX, maxY, maxZ);
        Renders.marked();
    }

    @WrapMethod(method = "notifyAmbientDarknessChanged")
    private void blackbox$hour(Operation<Void> original) {
        Renders.marks("hour", 0, 0, 0, false);
        original.call();
        Renders.marked();
    }

    @WrapMethod(method = "renderEntities")
    private void blackbox$entities(Vec3d from, Culler culler, float delta, Operation<Void> original) {
        Renders.entitiesBegin(this.entityRenderCooldown > 0);
        original.call(from, culler, delta);
        Renders.entitiesEnd(this.world, from, culler, this.client);
    }
}
