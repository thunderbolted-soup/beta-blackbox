package blackbox.mod.mixin;

import blackbox.mod.Mechanics;
import java.util.Random;
import net.minecraft.world.World;
import net.minecraft.world.gen.feature.BirchTreeFeature;
import net.minecraft.world.gen.feature.CactusPatchFeature;
import net.minecraft.world.gen.feature.ClayOreFeature;
import net.minecraft.world.gen.feature.DeadBushPatchFeature;
import net.minecraft.world.gen.feature.DungeonFeature;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.GlowstoneClusterFeature;
import net.minecraft.world.gen.feature.GlowstoneClusterRareFeature;
import net.minecraft.world.gen.feature.GrassPatchFeature;
import net.minecraft.world.gen.feature.LakeFeature;
import net.minecraft.world.gen.feature.LargeOakTreeFeature;
import net.minecraft.world.gen.feature.NetherFirePatchFeature;
import net.minecraft.world.gen.feature.NetherLavaSpringFeature;
import net.minecraft.world.gen.feature.OakTreeFeature;
import net.minecraft.world.gen.feature.OreFeature;
import net.minecraft.world.gen.feature.PineTreeFeature;
import net.minecraft.world.gen.feature.PlantPatchFeature;
import net.minecraft.world.gen.feature.PumpkinPatchFeature;
import net.minecraft.world.gen.feature.SpringFeature;
import net.minecraft.world.gen.feature.SpruceTreeFeature;
import net.minecraft.world.gen.feature.SugarCanePatchFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ore, trees and lakes: what was tried and what came of it. */
@Mixin({OreFeature.class, ClayOreFeature.class, LakeFeature.class, SpringFeature.class, NetherLavaSpringFeature.class, DungeonFeature.class, PlantPatchFeature.class, GrassPatchFeature.class, DeadBushPatchFeature.class, SugarCanePatchFeature.class, PumpkinPatchFeature.class, CactusPatchFeature.class, NetherFirePatchFeature.class, GlowstoneClusterFeature.class, GlowstoneClusterRareFeature.class, OakTreeFeature.class, LargeOakTreeFeature.class, BirchTreeFeature.class, PineTreeFeature.class, SpruceTreeFeature.class})
abstract class FeatureMixin {
    @Inject(method = "generate", at = @At("RETURN"))
    private void blackbox$made(World world, Random random, int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
        Mechanics.feature((Feature) (Object) this, cir.getReturnValueZ(), x, y, z);
    }
}
