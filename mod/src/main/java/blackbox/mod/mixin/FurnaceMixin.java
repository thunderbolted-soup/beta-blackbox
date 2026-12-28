package blackbox.mod.mixin;

import blackbox.mod.Born;
import blackbox.mod.Mechanics;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** When a furnace is lit, takes fuel, cooks and goes out. It remembers who has put something in. */
@Mixin(FurnaceBlockEntity.class)
abstract class FurnaceMixin implements Born {
    @Shadow public int burnTime;
    @Unique private long blackbox$born;

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/FurnaceBlock;updateLitState(ZLnet/minecraft/world/World;III)V"))
    private void blackbox$lit(boolean lit, World world, int x, int y, int z, Operation<Void> original) {
        Object lights = Mechanics.lights((FurnaceBlockEntity) (Object) this, lit, this.blackbox$ready);
        try {
            original.call(lit, world, x, y, z);
        } finally {
            Mechanics.lit(lights);
        }
    }

    @Unique private boolean blackbox$burned;

    @Inject(method = "tick", at = @At("HEAD"))
    private void blackbox$before(CallbackInfo ci) {
        this.blackbox$burned = this.burnTime > 0;
        this.blackbox$ready = false;
    }

    @Unique private int blackbox$fuel;
    /** It has looked for fuel in this tick: everything else is there. */
    @Unique private boolean blackbox$ready;

    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/entity/FurnaceBlockEntity;getFuelTime(Lnet/minecraft/item/ItemStack;)I"))
    private int blackbox$fuel(int ticks) {
        this.blackbox$fuel = ticks;
        this.blackbox$ready = true;
        return ticks;
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void blackbox$after(CallbackInfo ci) {
        if (this.blackbox$fuel > 0 && this.blackbox$burned) Mechanics.fuelled((FurnaceBlockEntity) (Object) this, this.blackbox$fuel);
        this.blackbox$fuel = 0;
    }

    @Inject(method = "craftRecipe", at = @At("RETURN"))
    private void blackbox$cooked(CallbackInfo ci) {
        Mechanics.cooked((FurnaceBlockEntity) (Object) this);
    }

    @Override
    public long blackbox$born() {
        return this.blackbox$born;
    }

    @Override
    public void blackbox$born(long event) {
        this.blackbox$born = event;
    }
}
