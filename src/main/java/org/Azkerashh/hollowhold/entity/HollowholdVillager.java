package org.Azkerashh.hollowhold.entity;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

/** Base villager for the NPC overhaul. All appearances share the same behavior. */
public final class HollowholdVillager extends PathfinderMob {
    private final boolean female;
    private final boolean child;

    public HollowholdVillager(EntityType<? extends HollowholdVillager> type, Level level, boolean female, boolean child) {
        super(type, level);
        // The entity type preserves the selected appearance across saves and client sync.
        this.female = female;
        this.child = child;
        setNoAi(true);
    }

    public boolean isFemale() {
        return female;
    }

    @Override
    public boolean isBaby() {
        return child;
    }

    @Override
    public float getAgeScale() {
        // The child entity types already declare their smaller collision dimensions.
        return 1.0F;
    }

    @Override
    public boolean isNoAi() {
        return true;
    }

    @Override
    public boolean removeWhenFarAway(double distanceSquared) {
        return false;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.VILLAGER_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource damageSource) {
        return SoundEvents.VILLAGER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.VILLAGER_DEATH;
    }

    @Override
    public float getVoicePitch() {
        // Keep the vanilla pitch variation and shift each voice into a distinct range.
        float voice = super.getVoicePitch();
        return voice * (child ? (female ? 1.10F : 0.97F) : (female ? 1.23F : 0.87F));
    }
}
