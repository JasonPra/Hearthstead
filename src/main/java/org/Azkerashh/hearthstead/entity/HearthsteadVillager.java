package org.Azkerashh.hearthstead.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Base villager for the NPC overhaul. All appearances share the same behavior. */
public final class HearthsteadVillager extends PathfinderMob {
    private static final EntityDataAccessor<Boolean> FALLS_FORWARD =
            SynchedEntityData.defineId(HearthsteadVillager.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> DEATH_START =
            SynchedEntityData.defineId(HearthsteadVillager.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> APPEARANCE =
            SynchedEntityData.defineId(HearthsteadVillager.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> REGION =
            SynchedEntityData.defineId(HearthsteadVillager.class, EntityDataSerializers.INT);

    private final boolean female;
    private final boolean child;
    private VillagerGenetics genetics;

    public HearthsteadVillager(EntityType<? extends HearthsteadVillager> type, Level level, boolean female, boolean child) {
        super(type, level);
        // The entity type preserves the selected appearance across saves and client sync.
        this.female = female;
        this.child = child;
        setNoAi(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(FALLS_FORWARD, false);
        builder.define(DEATH_START, -1L);
        builder.define(APPEARANCE, -1);
        builder.define(REGION, VillagerRegion.STANDARD.ordinal());
    }

    public VillagerAppearance appearance() {
        int packed = entityData.get(APPEARANCE);
        return packed < 0 ? new VillagerAppearance(female, 2, 2, 1) : VillagerAppearance.unpack(packed);
    }

    public VillagerRegion region() {
        return VillagerRegion.values()[entityData.get(REGION)];
    }

    /** Creates the child's inherited traits before its first insertion into the level. */
    public void inheritFrom(HearthsteadVillager firstParent, HearthsteadVillager secondParent) {
        if (!child || genetics != null || !(level() instanceof ServerLevel)
                || firstParent == secondParent || firstParent.isBaby() || secondParent.isBaby()
                || firstParent.level() != level() || secondParent.level() != level()
                || firstParent.genetics == null || secondParent.genetics == null) {
            throw new IllegalArgumentException("Assign inheritance to a new child from two initialized adults in the same world");
        }
        genetics = VillagerGenetics.inherit(getUUID(), firstParent.getUUID(), firstParent.genetics,
                secondParent.getUUID(), secondParent.genetics);
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (level() instanceof ServerLevel server) {
            if (entityData.get(APPEARANCE) < 0) {
                var biome = server.getBiome(blockPosition());
                var home = VillagerRegion.fromBiome(biome);
                entityData.set(REGION, home.ordinal());
                if (genetics == null) {
                    genetics = VillagerFamilyTree.get(server).find(getUUID())
                            .orElseGet(() -> VillagerGenetics.founder(biome.value().getBaseTemperature(), getUUID()));
                }
                entityData.set(APPEARANCE, genetics.appearance(getUUID(), female).packed());
            }
            VillagerFamilyTree.get(server).record(getUUID(), genetics);
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (genetics != null && entityData.get(APPEARANCE) >= 0) {
            tag.put("Genetics", genetics.save());
            tag.putInt("Appearance", entityData.get(APPEARANCE));
            tag.putString("HomeRegion", region().name());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Genetics", Tag.TAG_COMPOUND)) {
            genetics = VillagerGenetics.load(tag.getCompound("Genetics"));
            entityData.set(REGION, VillagerRegion.fromName(tag.getString("HomeRegion")).ordinal());
            if (tag.contains("Appearance", Tag.TAG_INT)) {
                var saved = VillagerAppearance.unpack(tag.getInt("Appearance"));
                entityData.set(APPEARANCE, new VillagerAppearance(female, saved.skin(), saved.eyes(), saved.hair()).packed());
            }
        }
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
    public void die(DamageSource source) {
        if (!level().isClientSide() && !isBaby() && !dead) {
            Vec3 impact = source.getDirectEntity() instanceof Projectile projectile
                    ? projectile.getDeltaMovement() : Vec3.ZERO;
            if (impact.horizontalDistanceSqr() < 1.0e-6 && source.getSourcePosition() != null) {
                impact = position().subtract(source.getSourcePosition());
            }
            Vec3 forward = Vec3.directionFromRotation(0F, yBodyRot);
            entityData.set(FALLS_FORWARD, forward.dot(impact.multiply(1, 0, 1).normalize()) > .25);
        }
        super.die(source);
    }

    public boolean fallsForwardOnDeath() {
        return entityData.get(FALLS_FORWARD);
    }

    @Override
    protected void tickDeath() {
        long start = entityData.get(DEATH_START);
        long now = level().getGameTime();
        if (start < 0 && !level().isClientSide()) {
            start = now - deathTime;
            entityData.set(DEATH_START, start);
        }
        // Epic Fight can hold deathTime at 19 while its animator is active.
        // Use the world clock for the pose and for the adult and child despawn times.
        deathTime = start < 0 ? deathTime + 1 : (int) Math.max(1, now - start + 1);
        int lifetime = isBaby() ? 20 : 30 * 20;
        if (deathTime >= lifetime && !level().isClientSide() && !isRemoved()) {
            level().broadcastEntityEvent(this, (byte) 60);
            remove(RemovalReason.KILLED);
        }
    }

    @Override
    public boolean isControlledByLocalInstance() {
        if (getControllingPassenger() instanceof Player) {
            return super.isControlledByLocalInstance();
        }
        // Server-authoritative gravity and travel still apply to villagers without AI.
        return !level().isClientSide();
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
