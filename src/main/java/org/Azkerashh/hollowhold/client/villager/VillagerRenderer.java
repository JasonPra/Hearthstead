package org.Azkerashh.hollowhold.client.villager;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.Azkerashh.hollowhold.Hollowhold;
import org.Azkerashh.hollowhold.entity.HollowholdVillager;
import org.Azkerashh.hollowhold.entity.HollowholdVillagers;

@EventBusSubscriber(modid = Hollowhold.MODID, value = Dist.CLIENT)
public final class VillagerRenderer extends HumanoidMobRenderer<HollowholdVillager, VillagerModel<HollowholdVillager>> {
    private VillagerRenderer(EntityRendererProvider.Context context, boolean female, boolean child) {
        super(context, new VillagerModel<>(female, child), child ? 0.26F : 0.45F);
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(HollowholdVillagers.MALE.get(), context -> new VillagerRenderer(context, false, false));
        event.registerEntityRenderer(HollowholdVillagers.FEMALE.get(), context -> new VillagerRenderer(context, true, false));
        event.registerEntityRenderer(HollowholdVillagers.BOY.get(), context -> new VillagerRenderer(context, false, true));
        event.registerEntityRenderer(HollowholdVillagers.GIRL.get(), context -> new VillagerRenderer(context, true, true));
    }

    @Override
    public ResourceLocation getTextureLocation(HollowholdVillager villager) {
        // The UUID keeps cosmetic variation stable without syncing appearance fields.
        var appearance = VillagerAppearance.seeded(villager.getUUID().hashCode());
        String outfit = villager.isBaby() ? (villager.isFemale() ? "child_girl" : "child_boy") : "peasant";
        return VillagerTextures.texture(outfit,
                new VillagerAppearance(villager.isFemale(), appearance.skin(), appearance.eyes(), appearance.hair()));
    }
}
