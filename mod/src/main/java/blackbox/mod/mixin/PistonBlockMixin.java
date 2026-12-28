package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.PistonBlock;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(PistonBlock.class)
abstract class PistonBlockMixin {
    @WrapMethod(method = "onBlockAction")
    private void blackbox$act(World world, int x, int y, int z, int action, int facing, Operation<Void> original) {
        Interactions.Doing doing = Interactions.piston(world, x, y, z, action, facing);
        try {
            original.call(world, x, y, z, action, facing);
        } finally {
            Interactions.done(doing);
        }
    }
}
