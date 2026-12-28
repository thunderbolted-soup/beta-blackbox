package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.JukeboxBlock;
import net.minecraft.block.entity.JukeboxBlockEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(JukeboxBlock.class)
abstract class JukeboxBlockMixin {
    @WrapMethod(method = "insertRecord")
    private void blackbox$insert(World world, int x, int y, int z, int disc, Operation<Void> original) {
        Interactions.Doing doing = Interactions.jukebox(world, x, y, z, "insert", disc);
        try {
            original.call(world, x, y, z, disc);
        } finally {
            Interactions.done(doing);
        }
    }

    @WrapMethod(method = "tryEjectRecord")
    private void blackbox$eject(World world, int x, int y, int z, Operation<Void> original) {
        Object there = world.getBlockEntity(x, y, z);
        Interactions.Doing doing = Interactions.jukebox(world, x, y, z, "eject", there instanceof JukeboxBlockEntity ? ((JukeboxBlockEntity) there).recordId : 0);
        try {
            original.call(world, x, y, z);
        } finally {
            Interactions.done(doing);
        }
    }
}
