package blackbox.mod.mixin;

import blackbox.mod.BlockChanges;
import blackbox.mod.Causes;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.RedstoneWireBlock;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

/** A wire makes the wires beside it look at their power before anybody is told: each of them because of the one before. */
@Mixin(RedstoneWireBlock.class)
abstract class RedstoneWireMixin {
    @WrapMethod(method = "doUpdatePower")
    private void blackbox$along(World world, int x, int y, int z, int fromX, int fromY, int fromZ, Operation<Void> original) {
        int mark = BlockChanges.wire(x, y, z, fromX, fromY, fromZ);
        try {
            original.call(world, x, y, z, fromX, fromY, fromZ);
        } finally {
            Causes.leave(mark);
        }
    }
}
