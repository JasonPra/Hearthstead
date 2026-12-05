package org.Azkerashh.hearthstead.client.villager;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.Azkerashh.hearthstead.Hearthstead;
import org.Azkerashh.hearthstead.entity.HearthsteadVillager;
import org.Azkerashh.hearthstead.entity.HearthsteadVillagers;

@EventBusSubscriber(modid = Hearthstead.MODID, value = Dist.CLIENT)
public final class VillagerRenderer extends HumanoidMobRenderer<HearthsteadVillager, VillagerModel<HearthsteadVillager>> {
    private VillagerRenderer(EntityRendererProvider.Context context, boolean female, boolean child) {
        super(context, new VillagerModel<>(female, child), child ? 0.26F : 0.45F);
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(HearthsteadVillagers.MALE.get(), context -> new VillagerRenderer(context, false, false));
        event.registerEntityRenderer(HearthsteadVillagers.FEMALE.get(), context -> new VillagerRenderer(context, true, false));
        event.registerEntityRenderer(HearthsteadVillagers.BOY.get(), context -> new VillagerRenderer(context, false, true));
        event.registerEntityRenderer(HearthsteadVillagers.GIRL.get(), context -> new VillagerRenderer(context, true, true));
    }

    @Override
    protected void setupRotations(HearthsteadVillager villager, PoseStack pose,
            float age, float yaw, float partialTick, float scale) {
        if (villager.isDeadOrDying()) {
            // Keep the same local axes as a living villager while physics takes over the collapse.
            pose.mulPose(Axis.YP.rotationDegrees(180 - getModel().deathYaw(villager, yaw)));
        } else {
            super.setupRotations(villager, pose, age, yaw, partialTick, scale);
        }
    }

    public Vec3 ragdollShadowCenter(HearthsteadVillager villager) {
        return getModel().ragdollShadowCenter(villager);
    }

    @Override
    public ResourceLocation getTextureLocation(HearthsteadVillager villager) {
        String outfit = villager.isBaby() ? (villager.isFemale() ? "child_girl" : "child_boy") : "peasant";
        return VillagerTextures.texture(outfit, villager.appearance());
    }
}
