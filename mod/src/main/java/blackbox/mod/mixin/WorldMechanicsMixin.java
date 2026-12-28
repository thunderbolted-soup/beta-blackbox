package blackbox.mod.mixin;

import blackbox.mod.Causes;
import blackbox.mod.Mechanics;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.TreeSet;
import net.minecraft.client.gui.screen.LoadingDisplay;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The queue of block ticks, the weather, the night and saving. */
@Mixin(World.class)
abstract class WorldMechanicsMixin {
    @Shadow private TreeSet scheduledUpdates;

    @Inject(method = "scheduleBlockUpdate", at = @At("HEAD"))
    private void blackbox$scheduled(int x, int y, int z, int id, int after, CallbackInfo ci) {
        Mechanics.scheduled((World) (Object) this, x, y, z, id, after);
    }

    @Inject(method = "processScheduledTicks", at = @At("RETURN"))
    private void blackbox$queue(boolean flush, CallbackInfoReturnable<Boolean> cir) {
        if (!flush) Mechanics.queue((World) (Object) this, this.scheduledUpdates);
    }

    @Inject(method = "updateWeatherCycles", at = @At("HEAD"))
    private void blackbox$weatherBefore(CallbackInfo ci) {
        Mechanics.weather((World) (Object) this, "other");
    }

    @Inject(method = "updateWeatherCycles", at = @At("RETURN"))
    private void blackbox$weather(CallbackInfo ci) {
        Mechanics.weather((World) (Object) this, "its_time");
    }

    @WrapMethod(method = "afterSkipNight")
    private void blackbox$morning(Operation<Void> original) {
        int mark = Mechanics.morning((World) (Object) this);
        try {
            original.call();
            Mechanics.weather((World) (Object) this, "slept");
        } finally {
            Causes.leave(mark);
        }
    }

    /** In every tick of the menu that pauses the game, up to 24 chunks at once. */
    @WrapMethod(method = "attemptSaving")
    private boolean blackbox$saveInMenu(int step, Operation<Boolean> original) {
        long began = Mechanics.saves();
        boolean done = original.call(step);
        Mechanics.savedInMenu(began);
        return done;
    }

    @WrapMethod(method = "saveWithLoadingDisplay")
    private void blackbox$save(boolean all, LoadingDisplay display, Operation<Void> original) {
        long began = Mechanics.saves();
        original.call(all, display);
        Mechanics.saved(all, began);
    }
}
