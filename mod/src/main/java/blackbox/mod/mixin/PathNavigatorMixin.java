package blackbox.mod.mixin;

import blackbox.mod.Paths;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.ai.pathing.PathNodeNavigator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PathNodeNavigator.class)
abstract class PathNavigatorMixin {
    @ModifyExpressionValue(method = "findPath(Lnet/minecraft/entity/Entity;Lnet/minecraft/entity/ai/pathing/PathNode;Lnet/minecraft/entity/ai/pathing/PathNode;Lnet/minecraft/entity/ai/pathing/PathNode;F)Lnet/minecraft/entity/ai/pathing/Path;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/ai/pathing/PathMinHeap;pop()Lnet/minecraft/entity/ai/pathing/PathNode;"))
    private PathNode blackbox$visited(PathNode node) {
        Paths.visit(node);
        return node;
    }
}
