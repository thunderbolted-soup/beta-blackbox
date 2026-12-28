package blackbox.mod.mixin;

import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Path.class)
public interface PathAccess {
    @Accessor("nodes") PathNode[] blackbox$nodes();

    @Accessor("currentNodeIndex") int blackbox$index();
}
