package org.Azkerashh.hearthstead.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalDoubleRef;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import org.Azkerashh.hearthstead.client.villager.VillagerRenderer;
import org.Azkerashh.hearthstead.entity.HearthsteadVillager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
abstract class RagdollShadowMixin {
    @WrapMethod(method = "renderShadow")
    private static void hearthstead$preserveShadowPose(PoseStack pose, MultiBufferSource buffers, Entity entity,
            float opacity, float partialTick, LevelReader level, float radius, Operation<Void> original) {
        if (!(entity instanceof HearthsteadVillager villager) || !villager.isDeadOrDying()) {
            original.call(pose, buffers, entity, opacity, partialTick, level, radius);
            return;
        }
        pose.pushPose();
        try {
            original.call(pose, buffers, entity, opacity, partialTick, level, radius);
        } finally {
            pose.popPose();
        }
    }

    @Inject(method = "renderShadow", at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(FF)F", ordinal = 0))
    private static void hearthstead$useRagdollShadowCenter(PoseStack pose, MultiBufferSource buffers, Entity entity,
            float opacity, float partialTick, LevelReader level, float radius, CallbackInfo ci,
            @Local(ordinal = 0) LocalDoubleRef x, @Local(ordinal = 1) LocalDoubleRef y,
            @Local(ordinal = 2) LocalDoubleRef z) {
        if (!(entity instanceof HearthsteadVillager villager) || !villager.isDeadOrDying()) {
            return;
        }
        var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        if (dispatcher.getRenderer(villager) instanceof VillagerRenderer renderer) {
            var center = renderer.ragdollShadowCenter(villager);
            if (center != null) {
                // Move the drawing origin and the vanilla block search together.
                pose.translate(center.x - x.get(), center.y - y.get(), center.z - z.get());
                x.set(center.x);
                y.set(center.y);
                z.set(center.z);
            }
        }
    }
}
