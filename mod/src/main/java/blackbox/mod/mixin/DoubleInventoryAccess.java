package blackbox.mod.mixin;

import net.minecraft.inventory.DoubleInventory;
import net.minecraft.inventory.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(DoubleInventory.class)
public interface DoubleInventoryAccess {
    @Accessor("first") Inventory blackbox$left();

    @Accessor("second") Inventory blackbox$right();
}
