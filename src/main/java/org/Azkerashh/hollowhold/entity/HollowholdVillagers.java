package org.Azkerashh.hollowhold.entity;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.Azkerashh.hollowhold.Hollowhold;

public final class HollowholdVillagers {
    private static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, Hollowhold.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<HollowholdVillager>> MALE =
            registerType("male_villager");
    public static final DeferredHolder<EntityType<?>, EntityType<HollowholdVillager>> FEMALE =
            registerType("female_villager");

    private HollowholdVillagers() {
    }

    private static DeferredHolder<EntityType<?>, EntityType<HollowholdVillager>> registerType(String name) {
        return TYPES.register(name, () -> EntityType.Builder
                .of(HollowholdVillager::new, MobCategory.CREATURE)
                .sized(0.6F, 1.8F)
                .clientTrackingRange(8)
                .build(Hollowhold.MODID + ":" + name));
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener(HollowholdVillagers::registerAttributes);
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        var attributes = HollowholdVillager.createMobAttributes().build();
        event.put(MALE.get(), attributes);
        event.put(FEMALE.get(), attributes);
    }
}
