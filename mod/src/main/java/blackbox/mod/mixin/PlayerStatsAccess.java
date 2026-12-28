package blackbox.mod.mixin;

import net.minecraft.stat.PlayerStats;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(PlayerStats.class)
public interface PlayerStatsAccess {
    @Accessor("stats") Map<?, ?> blackbox$stats();
}
