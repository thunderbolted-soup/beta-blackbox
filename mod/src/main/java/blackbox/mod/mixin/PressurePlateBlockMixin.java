package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import net.minecraft.block.PressurePlateBlock;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PressurePlateBlock.class)
abstract class PressurePlateBlockMixin {
    @Inject(method = "updatePlateState", at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/world/World;setBlockMeta(IIII)V"))
    private void blackbox$pressed(World world, int x, int y, int z, CallbackInfo ci) {
        Interactions.plate(world, x, y, z, true);
    }

    @Inject(method = "updatePlateState", at = @At(value = "INVOKE", ordinal = 1, target = "Lnet/minecraft/world/World;setBlockMeta(IIII)V"))
    private void blackbox$released(World world, int x, int y, int z, CallbackInfo ci) {
        Interactions.plate(world, x, y, z, false);
    }

    @Inject(method = "updatePlateState", at = @At("RETURN"))
    private void blackbox$done(World world, int x, int y, int z, CallbackInfo ci) {
        Interactions.plateLeft();
    }
}
