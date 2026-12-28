package blackbox.mod.mixin;

import blackbox.mod.BlockChanges;
import blackbox.mod.Causes;
import blackbox.mod.Interactions;
import blackbox.mod.Sounds;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import net.modificationstation.stationapi.api.block.BlockState;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Random;

@Mixin(value = World.class, priority = 1500)
abstract class WorldDeedsMixin {
    @Inject(method = {"setBlockWithoutNotifyingNeighbors(IIII)Z", "setBlockMetaWithoutNotifyingNeighbors(IIII)Z"}, at = @At("HEAD"))
    private void blackbox$before(int x, int y, int z, int id, CallbackInfoReturnable<Boolean> cir) {
        BlockChanges.begin((World) (Object) this, x, y, z);
    }

    @Inject(method = {"setBlockWithoutNotifyingNeighbors(IIII)Z", "setBlockMetaWithoutNotifyingNeighbors(IIII)Z"}, at = @At("RETURN"))
    private void blackbox$after(int x, int y, int z, int id, CallbackInfoReturnable<Boolean> cir) {
        BlockChanges.end((World) (Object) this, x, y, z);
    }

    @Inject(method = "setBlockWithoutNotifyingNeighbors(IIIII)Z", at = @At("HEAD"))
    private void blackbox$before(int x, int y, int z, int id, int meta, CallbackInfoReturnable<Boolean> cir) {
        BlockChanges.begin((World) (Object) this, x, y, z);
    }

    @Inject(method = "setBlockWithoutNotifyingNeighbors(IIIII)Z", at = @At("RETURN"))
    private void blackbox$after(int x, int y, int z, int id, int meta, CallbackInfoReturnable<Boolean> cir) {
        BlockChanges.end((World) (Object) this, x, y, z);
    }

    @Dynamic("added by StationAPI")
    @Inject(method = "setBlockStateWithoutNotifyingNeighbors(IIILnet/modificationstation/stationapi/api/block/BlockState;)Lnet/modificationstation/stationapi/api/block/BlockState;", at = @At("HEAD"), remap = false)
    private void blackbox$before(int x, int y, int z, BlockState state, CallbackInfoReturnable<BlockState> cir) {
        BlockChanges.begin((World) (Object) this, x, y, z);
    }

    @Dynamic("added by StationAPI")
    @Inject(method = "setBlockStateWithoutNotifyingNeighbors(IIILnet/modificationstation/stationapi/api/block/BlockState;)Lnet/modificationstation/stationapi/api/block/BlockState;", at = @At("RETURN"), remap = false)
    private void blackbox$after(int x, int y, int z, BlockState state, CallbackInfoReturnable<BlockState> cir) {
        BlockChanges.end((World) (Object) this, x, y, z);
    }

    @Dynamic("added by StationAPI")
    @Inject(method = "setBlockStateWithoutNotifyingNeighbors(IIILnet/modificationstation/stationapi/api/block/BlockState;I)Lnet/modificationstation/stationapi/api/block/BlockState;", at = @At("HEAD"), remap = false)
    private void blackbox$before(int x, int y, int z, BlockState state, int meta, CallbackInfoReturnable<BlockState> cir) {
        BlockChanges.begin((World) (Object) this, x, y, z);
    }

    @Dynamic("added by StationAPI")
    @Inject(method = "setBlockStateWithoutNotifyingNeighbors(IIILnet/modificationstation/stationapi/api/block/BlockState;I)Lnet/modificationstation/stationapi/api/block/BlockState;", at = @At("RETURN"), remap = false)
    private void blackbox$after(int x, int y, int z, BlockState state, int meta, CallbackInfoReturnable<BlockState> cir) {
        BlockChanges.end((World) (Object) this, x, y, z);
    }

    @Inject(method = "playSound(Lnet/minecraft/entity/Entity;Ljava/lang/String;FF)V", at = @At("HEAD"))
    private void blackbox$sound(Entity by, String sound, float volume, float pitch, CallbackInfo ci) {
        Sounds.worldSound(by, true);
    }

    @Inject(method = "playSound(Lnet/minecraft/entity/Entity;Ljava/lang/String;FF)V", at = @At("RETURN"))
    private void blackbox$sounded(Entity by, String sound, float volume, float pitch, CallbackInfo ci) {
        Sounds.worldSound(by, false);
    }

    @Inject(method = "playSound(DDDLjava/lang/String;FF)V", at = @At("HEAD"))
    private void blackbox$soundAt(double x, double y, double z, String sound, float volume, float pitch, CallbackInfo ci) {
        Sounds.worldSound(null, true);
    }

    @Inject(method = "playSound(DDDLjava/lang/String;FF)V", at = @At("RETURN"))
    private void blackbox$soundedAt(double x, double y, double z, String sound, float volume, float pitch, CallbackInfo ci) {
        Sounds.worldSound(null, false);
    }

    @Unique private int blackbox$randomTick = -1;

    /** Beside the random ticks there is only snow and ice in it. */
    @Inject(method = "manageChunkUpdatesAndEvents", at = @At("HEAD"))
    private void blackbox$weather(CallbackInfo ci) {
        BlockChanges.does("weather");
    }

    @Inject(method = "manageChunkUpdatesAndEvents", at = @At("RETURN"))
    private void blackbox$weathered(CallbackInfo ci) {
        BlockChanges.did(null);
    }

    /** Changes nothing: of all the ways to stand before a call this one allocates nothing, and it happens thousands of times a tick. */
    @ModifyArg(method = "manageChunkUpdatesAndEvents", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/Block;onTick(Lnet/minecraft/world/World;IIILjava/util/Random;)V"))
    private int blackbox$randomTick(World world, int x, int y, int z, Random random) {
        this.blackbox$randomTick = Interactions.randomTick(world, x, y, z);
        BlockChanges.does("random_tick");
        return x;
    }

    @Inject(method = "manageChunkUpdatesAndEvents", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/block/Block;onTick(Lnet/minecraft/world/World;IIILjava/util/Random;)V"))
    private void blackbox$randomTicked(CallbackInfo ci) {
        Causes.leave(this.blackbox$randomTick);
        BlockChanges.does("weather");
    }
}
