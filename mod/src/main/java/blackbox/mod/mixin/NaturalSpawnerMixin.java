package blackbox.mod.mixin;

import blackbox.mod.Spawns;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.NaturalSpawner;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/** Only looks at the answers the spawner gets. After the other mods, so that a limit they changed is the one we see. */
@Mixin(value = NaturalSpawner.class, priority = 1500)
abstract class NaturalSpawnerMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;countEntities(Ljava/lang/Class;)I"))
    private static int blackbox$counted(World world, Class<?> kind, Operation<Integer> original) {
        int count = original.call(world, kind);
        Spawns.counted(count);
        return count;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/SpawnGroup;getCapacity()I"))
    private static int blackbox$capacity(SpawnGroup group, Operation<Integer> original) {
        int capacity = original.call(group);
        Spawns.capacity(group, capacity);
        return capacity;
    }

    /** Up to two thousand times a tick: nothing may be allocated here, and @WrapOperation boxes the numbers. */
    @ModifyReturnValue(method = "isValidSpawnPos", at = @At("RETURN"))
    private static boolean blackbox$place(boolean good, SpawnGroup group, World world, int x, int y, int z) {
        if (!good) Spawns.badPlace(group, world, x, y, z);
        return good;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;getClosestPlayer(DDDD)Lnet/minecraft/entity/player/PlayerEntity;"))
    private static PlayerEntity blackbox$near(World world, double x, double y, double z, double range, Operation<PlayerEntity> original) {
        PlayerEntity player = original.call(world, x, y, z, range);
        Spawns.tooNear(world, x, y, z, player);
        return player;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/LivingEntity;canSpawn()Z"))
    private static boolean blackbox$refused(LivingEntity mob, Operation<Boolean> original) {
        boolean can = original.call(mob);
        if (!can) Spawns.refused(mob);
        return can;
    }

    /** Somebody comes to the bed while the player sleeps. */
    @WrapMethod(method = "spawnMonstersAndWakePlayers")
    private static boolean blackbox$nightmare(World world, List<?> players, Operation<Boolean> original) {
        Spawns.nightmare(true);
        try {
            return original.call(world, players);
        } finally {
            Spawns.nightmare(false);
        }
    }
}
