package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import blackbox.mod.Inventories;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class MinecraftDeedsMixin {
    @WrapMethod(method = "respawnPlayer")
    private void blackbox$return(boolean worldSpawn, int dimension, Operation<Void> original) {
        Interactions.returning(true);
        try {
            original.call(worldSpawn, dimension);
        } finally {
            Interactions.returning(false);
        }
    }

    @WrapOperation(method = "respawnPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/player/PlayerEntity;findRespawnPosition(Lnet/minecraft/world/World;Lnet/minecraft/util/math/Vec3i;)Lnet/minecraft/util/math/Vec3i;"))
    private Vec3i blackbox$bed(World world, Vec3i bed, Operation<Vec3i> original) {
        Vec3i place = original.call(world, bed);
        Interactions.returned(world, bed, place);
        return place;
    }

    @WrapMethod(method = "handlePickBlock")
    private void blackbox$pick(Operation<Void> original) {
        PlayerEntity player = ((Minecraft) (Object) this).player;
        Inventories.before(player);
        original.call();
        Inventories.after(player, "pick_block");
    }
}
