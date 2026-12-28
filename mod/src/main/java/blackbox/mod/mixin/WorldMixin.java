package blackbox.mod.mixin;

import blackbox.mod.Causes;
import blackbox.mod.Spawns;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.world.BlockEvent;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Random;

@Mixin(World.class)
abstract class WorldMixin {
    @Inject(method = {"spawnEntity", "spawnGlobalEntity"}, at = @At("RETURN"))
    private void blackbox$spawned(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) Spawns.spawned(entity);
    }

    @WrapMethod(method = "updateEntity(Lnet/minecraft/entity/Entity;Z)V")
    private void blackbox$entity(Entity entity, boolean requireLoaded, Operation<Void> original) {
        int mark = Causes.entity(entity);
        try {
            original.call(entity, requireLoaded);
        } finally {
            Causes.leave(mark);
        }
    }

    /** Lightning lives in a list of its own. */
    @WrapOperation(method = "tickEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;tick()V"))
    private void blackbox$lightning(Entity entity, Operation<Void> original) {
        int mark = Causes.entity(entity);
        try {
            original.call(entity);
        } finally {
            Causes.leave(mark);
        }
    }

    @WrapOperation(method = "processScheduledTicks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/Block;onTick(Lnet/minecraft/world/World;IIILjava/util/Random;)V"))
    private void blackbox$scheduled(Block block, World world, int x, int y, int z, Random random, Operation<Void> original,
                                    @Local BlockEvent scheduled) {
        int mark = Causes.deferred(scheduled);
        String outer = blackbox.mod.BlockChanges.does("scheduled_tick");
        Spawns.ticking(block);
        blackbox.mod.Mechanics.due(world, scheduled);
        try {
            original.call(block, world, x, y, z, random);
        } finally {
            Spawns.ticking(null);
            blackbox.mod.BlockChanges.did(outer);
            Causes.leave(mark);
        }
    }
}
