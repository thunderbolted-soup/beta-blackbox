package blackbox.mod.mixin;

import blackbox.mod.WatchedRandom;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.Random;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.DispenserBlock;
import net.minecraft.block.FurnaceBlock;
import net.minecraft.block.entity.DispenserBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.world.dimension.PortalForcer;
import net.minecraft.world.explosion.Explosion;
import net.minecraft.world.gen.feature.LargeOakTreeFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Generators of their own: the numbers stay as random as they were, but it is seen who takes them. */
@Mixin({Entity.class, Explosion.class, PortalForcer.class, DispenserBlock.class, DispenserBlockEntity.class, FurnaceBlock.class, ChestBlock.class, LargeOakTreeFeature.class})
abstract class RandomsMixin {
    @ModifyExpressionValue(method = "<init>*", at = @At(value = "NEW", target = "()Ljava/util/Random;"))
    private Random blackbox$random(Random plain) {
        return WatchedRandom.before(plain, ((Object) this) instanceof Entity ? "entity" : ((Object) this) instanceof Explosion ? "explosion" : ((Object) this) instanceof PortalForcer ? "portal"
                : ((Object) this) instanceof LargeOakTreeFeature ? "tree" : "block");
    }
}
