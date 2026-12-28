package blackbox.mod.mixin;

import blackbox.mod.Mobs;
import blackbox.mod.Paths;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MobEntity;
import net.minecraft.entity.ai.pathing.Path;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MobEntity.class)
abstract class MobEntityMixin {
    @WrapOperation(method = "tickLiving", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 0,
            target = "Lnet/minecraft/entity/MobEntity;target:Lnet/minecraft/entity/Entity;"))
    private void blackbox$targetFound(MobEntity self, Entity target, Operation<Void> original) {
        original.call(self, target);
        Mobs.target(self, target, null);
    }

    @WrapOperation(method = "tickLiving", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 1,
            target = "Lnet/minecraft/entity/MobEntity;target:Lnet/minecraft/entity/Entity;"))
    private void blackbox$targetDied(MobEntity self, Entity target, Operation<Void> original) {
        original.call(self, target);
        Mobs.target(self, target, "dead");
    }

    @WrapMethod(method = "setTarget")
    private void blackbox$targetSet(Entity target, Operation<Void> original) {
        original.call(target);
        Mobs.ordered((MobEntity) (Object) this, target);
    }

    @WrapOperation(method = "tickLiving", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/ai/pathing/Path;next()V"))
    private void blackbox$node(Path path, Operation<Void> original) {
        original.call(path);
        Paths.passed((MobEntity) (Object) this, path);
    }

    /** The game throws the dice every tick, and in one of a hundred the mob forgets where it was going. */
    @WrapOperation(method = "tickLiving", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 2,
            target = "Lnet/minecraft/entity/MobEntity;path:Lnet/minecraft/entity/ai/pathing/Path;"))
    private void blackbox$forgot(MobEntity self, Path none, Operation<Void> original) {
        Paths.dropped(self, "gave_up");
        original.call(self, none);
    }

    @WrapMethod(method = "setPath")
    private void blackbox$pathSet(Path path, Operation<Void> original) {
        if (path == null) Paths.dropped((MobEntity) (Object) this, "stopped");
        original.call(path);
    }
}
