package blackbox.mod.mixin;

import blackbox.mod.Damage;
import blackbox.mod.Movement;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.SleepAttemptResult;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(PlayerEntity.class)
abstract class PlayerEntityMixin {
    @WrapMethod(method = "damage")
    private boolean blackbox$damage(Entity by, int amount, Operation<Boolean> original) {
        Damage.Hit hit = Damage.begin((PlayerEntity) (Object) this, by, amount);
        boolean accepted = false;
        try {
            return accepted = original.call(by, amount);
        } finally {
            Damage.end(hit, accepted);
        }
    }

    @WrapMethod(method = "trySleep")
    private SleepAttemptResult blackbox$sleep(int x, int y, int z, Operation<SleepAttemptResult> original) {
        if (!Movement.isMe((Entity) (Object) this)) return original.call(x, y, z);
        String outer = Movement.relocate("sleep");
        try {
            return original.call(x, y, z);
        } finally {
            Movement.relocated(outer);
        }
    }

    @WrapMethod(method = "wakeUp")
    private void blackbox$wake(boolean resetTimer, boolean updateSleepers, boolean setSpawn, Operation<Void> original) {
        if (!Movement.isMe((Entity) (Object) this)) {
            original.call(resetTimer, updateSleepers, setSpawn);
            return;
        }
        String outer = Movement.relocate("wake");
        try {
            original.call(resetTimer, updateSleepers, setSpawn);
        } finally {
            Movement.relocated(outer);
        }
    }
}
