package org.Azkerashh.hearthstead.entity;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.event.EpicFightEventHooks;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.registry.entries.EpicFightAttributes;
import yesman.epicfight.world.capabilities.entitypatch.Factions;
import yesman.epicfight.world.capabilities.entitypatch.HumanoidMobPatch;

public final class VillagerEpicFightPatch extends HumanoidMobPatch<HearthsteadVillager> {
    private VillagerEpicFightPatch(HearthsteadVillager villager) {
        super(villager, Factions.VILLAGER);
    }

    static void register(IEventBus bus) {
        bus.addListener(VillagerEpicFightPatch::addAttributes);
        EpicFightEventHooks.Registry.ENTITY_PATCH.registerEvent(event -> {
            for (var entry : HearthsteadVillagers.types()) {
                var type = entry.get();
                Armatures.registerEntityTypeArmature(type, Armatures.BIPED);
                event.registerEntityPatch(type, VillagerEpicFightPatch::new);
            }
        });
    }

    private static void addAttributes(EntityAttributeModificationEvent event) {
        for (var entry : HearthsteadVillagers.types()) {
            var type = entry.get();
            event.add(type, EpicFightAttributes.WEIGHT);
            event.add(type, EpicFightAttributes.STUN_ARMOR);
            event.add(type, EpicFightAttributes.IMPACT);
            event.add(type, EpicFightAttributes.ARMOR_NEGATION);
            event.add(type, EpicFightAttributes.MAX_STRIKES);
            event.add(type, EpicFightAttributes.OFFHAND_ATTACK_SPEED);
            event.add(type, EpicFightAttributes.OFFHAND_IMPACT);
            event.add(type, EpicFightAttributes.OFFHAND_ARMOR_NEGATION);
            event.add(type, EpicFightAttributes.OFFHAND_MAX_STRIKES);
        }
    }

    @Override
    protected void initAnimator(Animator animator) {
        super.initAnimator(animator);
        commonMobAnimatorInit(animator);
    }

    @Override
    public void updateMotion(boolean considerInaction) {
        commonMobUpdateMotion(considerInaction);
    }

    @Override
    protected void initAI() {
        // Hearthstead owns the villagers' goals.
    }

    @Override
    public boolean overrideRender() {
        // The Hearthstead renderer applies these poses before updating its cloth.
        return false;
    }
}
