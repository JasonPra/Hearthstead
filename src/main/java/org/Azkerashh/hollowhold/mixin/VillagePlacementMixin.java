package org.Azkerashh.hollowhold.mixin;

import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import org.Azkerashh.hollowhold.worldgen.VillageTerrain;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(JigsawStructure.class)
abstract class VillagePlacementMixin {
    @Shadow
    @Final
    private Holder<StructureTemplatePool> startPool;

    // At this point the town center is positioned, but its roads and houses have yet to be assembled.
    @Inject(method = "findGenerationPoint", at = @At("RETURN"), cancellable = true)
    private void hollowhold$checkVillageSite(
            Structure.GenerationContext context,
            CallbackInfoReturnable<Optional<Structure.GenerationStub>> callback) {
        var start = callback.getReturnValue();
        if (start.isEmpty() || startPool.unwrapKey().filter(key -> isVillageCenter(key.location())).isEmpty()) {
            return;
        }

        Structure.GenerationStub village = start.get();
        if (!VillageTerrain.supportsVillage(context, village.position())) {
            callback.setReturnValue(Optional.empty());
            return;
        }

        // Keep assembly lazy so candidates with invalid biomes are still cheap to discard.
        callback.setReturnValue(Optional.of(new Structure.GenerationStub(village.position(), builder -> {
            var pieces = village.getPiecesBuilder().build().pieces();
            if (VillageTerrain.supportsLayout(context, pieces)) {
                pieces.forEach(builder::addPiece);
            }
        })));
    }

    private static boolean isVillageCenter(ResourceLocation poolId) {
        return poolId.getNamespace().equals("minecraft")
                && poolId.getPath().startsWith("village/")
                && poolId.getPath().endsWith("/town_centers");
    }
}
