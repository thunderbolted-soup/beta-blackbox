package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.entity.NoteBlockBlockEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(NoteBlockBlockEntity.class)
abstract class NoteBlockBlockEntityMixin {
    @Shadow public byte note;

    @WrapMethod(method = "playNote")
    private void blackbox$note(World world, int x, int y, int z, Operation<Void> original) {
        Interactions.Doing doing = Interactions.note(world, x, y, z, this.note);
        try {
            original.call(world, x, y, z);
        } finally {
            Interactions.done(doing);
        }
    }
}
