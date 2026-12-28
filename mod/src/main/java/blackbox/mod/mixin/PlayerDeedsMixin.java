package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import blackbox.mod.Inventories;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.SleepAttemptResult;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Vec3i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(PlayerEntity.class)
abstract class PlayerDeedsMixin {
    @Shadow private Vec3i spawnPos;

    @WrapMethod(method = "dropItem(Lnet/minecraft/item/ItemStack;Z)V")
    private void blackbox$drop(ItemStack stack, boolean scatter, Operation<Void> original) {
        Object drop = Inventories.drop((PlayerEntity) (Object) this, stack, scatter);
        try {
            original.call(stack, scatter);
        } finally {
            Inventories.dropped(drop);
        }
    }

    @WrapMethod(method = "dropSelectedItem")
    private void blackbox$throw(Operation<Void> original) {
        Inventories.before((PlayerEntity) (Object) this);
        original.call();
        Inventories.after((PlayerEntity) (Object) this, "drop");
    }

    @WrapMethod(method = "trySleep")
    private SleepAttemptResult blackbox$sleep(int x, int y, int z, Operation<SleepAttemptResult> original) {
        PlayerEntity self = (PlayerEntity) (Object) this;
        double fromX = self.x, fromY = self.y, fromZ = self.z;
        SleepAttemptResult answer = original.call(x, y, z);
        Interactions.sleepAnswered(self, fromX - x, fromY - y, fromZ - z, answer);
        return answer;
    }

    @WrapMethod(method = "wakeUp")
    private void blackbox$wake(boolean resetTimer, boolean updateSleepers, boolean setSpawn, Operation<Void> original) {
        Interactions.Doing doing = Interactions.wake((PlayerEntity) (Object) this, setSpawn);
        try {
            original.call(resetTimer, updateSleepers, setSpawn);
        } finally {
            Interactions.woke(doing);
        }
    }

    @WrapMethod(method = "setSpawnPos")
    private void blackbox$spawnPoint(Vec3i pos, Operation<Void> original) {
        Vec3i before = this.spawnPos;
        original.call(pos);
        Interactions.spawnPoint((PlayerEntity) (Object) this, before, this.spawnPos);
    }
}
