package blackbox.mod.mixin;

import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PlayerEntity.class)
public interface PortalAccess {
    /** Set by the portal at every touch, taken back in the next tick. */
    @Accessor("inTeleportationState") boolean blackbox$inPortal();
}
