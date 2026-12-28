package blackbox.mod.mixin;

import net.minecraft.inventory.Inventory;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Slot.class)
public interface SlotAccess {
    @Accessor("inventory") Inventory blackbox$inventory();

    @Accessor("index") int blackbox$index();
}
