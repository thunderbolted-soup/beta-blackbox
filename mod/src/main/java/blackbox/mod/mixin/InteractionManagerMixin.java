package blackbox.mod.mixin;

import blackbox.mod.BlockChanges;
import blackbox.mod.Interactions;
import blackbox.mod.Inventories;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.InteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(InteractionManager.class)
abstract class InteractionManagerMixin {
    @Unique private boolean blackbox$blockAnswered;

    @WrapMethod(method = "interactBlock")
    private boolean blackbox$block(PlayerEntity player, World world, ItemStack item, int x, int y, int z, int side, Operation<Boolean> original) {
        Interactions.Doing doing = Interactions.useBlock(player, x, y, z, side);
        String outer = BlockChanges.iAct();
        this.blackbox$blockAnswered = false;
        boolean done = false;
        try {
            return done = original.call(player, world, item, x, y, z, side);
        } finally {
            BlockChanges.acted(outer);
            Interactions.usedBlock(doing, this.blackbox$blockAnswered, done);
        }
    }

    @ModifyExpressionValue(method = "interactBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/Block;onUse(Lnet/minecraft/world/World;IIILnet/minecraft/entity/player/PlayerEntity;)Z"))
    private boolean blackbox$answered(boolean used) {
        this.blackbox$blockAnswered = used;
        return used;
    }

    @WrapMethod(method = "interactItem")
    private boolean blackbox$item(PlayerEntity player, World world, ItemStack item, Operation<Boolean> original) {
        Interactions.Doing doing = Interactions.useItem(player);
        String outer = BlockChanges.iAct();
        boolean changed = false;
        try {
            return changed = original.call(player, world, item);
        } finally {
            BlockChanges.acted(outer);
            Interactions.usedItem(doing, changed);
        }
    }

    @WrapMethod(method = "interactEntity")
    private void blackbox$entity(PlayerEntity player, Entity entity, Operation<Void> original) {
        Interactions.Doing doing = Interactions.useEntity(player, entity);
        try {
            original.call(player, entity);
        } finally {
            Interactions.usedEntity(doing, player, entity);
        }
    }

    @WrapMethod(method = "attackEntity")
    private void blackbox$attack(PlayerEntity player, Entity target, Operation<Void> original) {
        Interactions.Doing doing = Interactions.attack(player, target);
        try {
            original.call(player, target);
        } finally {
            Interactions.attacked(doing, target);
        }
    }

    @WrapMethod(method = "clickSlot")
    private ItemStack blackbox$slot(int syncId, int slotId, int button, boolean shift, PlayerEntity player, Operation<ItemStack> original) {
        Object click = Inventories.click(player.currentScreenHandler, slotId, button, shift);
        try {
            return original.call(syncId, slotId, button, shift, player);
        } finally {
            Inventories.clicked(click);
        }
    }

    @WrapMethod(method = "onScreenRemoved")
    private void blackbox$screen(int syncId, PlayerEntity player, Operation<Void> original) {
        Object closing = Inventories.closing(player);
        try {
            original.call(syncId, player);
        } finally {
            Inventories.closed(closing, player);
        }
    }
}
