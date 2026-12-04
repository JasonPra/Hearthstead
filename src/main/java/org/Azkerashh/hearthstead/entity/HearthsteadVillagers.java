package org.Azkerashh.hearthstead.entity;

import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.Azkerashh.hearthstead.Hearthstead;

public final class HearthsteadVillagers {
    private static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, Hearthstead.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<HearthsteadVillager>> MALE =
            registerType("male_villager", false, false);
    public static final DeferredHolder<EntityType<?>, EntityType<HearthsteadVillager>> FEMALE =
            registerType("female_villager", true, false);
    public static final DeferredHolder<EntityType<?>, EntityType<HearthsteadVillager>> BOY =
            registerType("villager_boy", false, true);
    public static final DeferredHolder<EntityType<?>, EntityType<HearthsteadVillager>> GIRL =
            registerType("villager_girl", true, true);

    private HearthsteadVillagers() {
    }

    private static DeferredHolder<EntityType<?>, EntityType<HearthsteadVillager>> registerType(
            String name, boolean female, boolean child) {
        return TYPES.register(name, () -> EntityType.Builder
                .<HearthsteadVillager>of((type, level) -> new HearthsteadVillager(type, level, female, child),
                        MobCategory.CREATURE)
                .sized(child ? 0.45F : 0.6F, child ? 1.1F : 1.8F)
                .clientTrackingRange(8)
                .build(Hearthstead.MODID + ":" + name));
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener(HearthsteadVillagers::registerAttributes);
        VillagerEpicFightPatch.register(bus);
    }

    static List<DeferredHolder<EntityType<?>, EntityType<HearthsteadVillager>>> types() {
        return List.of(MALE, FEMALE, BOY, GIRL);
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        var attributes = HearthsteadVillager.createMobAttributes().build();
        for (var type : types()) {
            event.put(type.get(), attributes);
        }
    }
}
