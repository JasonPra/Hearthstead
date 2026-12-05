package org.Azkerashh.hearthstead.entity;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.Azkerashh.hearthstead.physics.VillagerCorpse;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

/** Base villager for the NPC overhaul. All appearances share the same behavior. */
public final class HearthsteadVillager extends PathfinderMob {
    private static final int CORPSE_TICKS = 30 * 20;
    private static final EntityDataAccessor<Integer> APPEARANCE =
            SynchedEntityData.defineId(HearthsteadVillager.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> REGION =
            SynchedEntityData.defineId(HearthsteadVillager.class, EntityDataSerializers.INT);

    private static final EntityDataAccessor<Vector3f> DEATH_MOMENTUM =
            SynchedEntityData.defineId(HearthsteadVillager.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> DEATH_IMPULSE =
            SynchedEntityData.defineId(HearthsteadVillager.class, EntityDataSerializers.VECTOR3);

    private static final EntityDataAccessor<CompoundTag> CORPSE_POSE =
            SynchedEntityData.defineId(HearthsteadVillager.class, EntityDataSerializers.COMPOUND_TAG);
    private VillagerCorpse corpse;
    private Vec3[] previousCorpsePose;
    private Vec3[] currentCorpsePose;
    private float corpseYaw;
    private Vec3 beforeDamageMovement;
    private float incomingDamage;
    private long corpseExpiresAt = -1;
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
        builder.define(APPEARANCE, -1);
        builder.define(REGION, VillagerRegion.STANDARD.ordinal());
        builder.define(DEATH_MOMENTUM, new Vector3f());
        builder.define(DEATH_IMPULSE, new Vector3f());
        builder.define(CORPSE_POSE, new CompoundTag());
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        Vec3 previousMovement = beforeDamageMovement;
        float previousDamage = incomingDamage;
        beforeDamageMovement = getDeltaMovement();
        incomingDamage = amount;
        try {
            return super.hurt(source, amount);
        } finally {
            beforeDamageMovement = previousMovement;
            incomingDamage = previousDamage;
        }
    }

    @Override
    public void die(DamageSource source) {
        if (!dead && level() instanceof ServerLevel server) {
            corpseExpiresAt = server.getGameTime() + CORPSE_TICKS;
            var momentum = asVector(beforeDamageMovement == null ? getDeltaMovement() : beforeDamageMovement);
            var impulse = asVector(lethalImpulse(source));
            entityData.set(DEATH_MOMENTUM, momentum);
            entityData.set(DEATH_IMPULSE, impulse);
            corpseYaw = yBodyRot;
            corpse = new VillagerCorpse(position(), corpseYaw, getScale(), child, female,
                    asVec3(momentum), asVec3(impulse));
            publishCorpsePose(false);
            // Deliver the impact before vanilla broadcasts the death to tracking clients.
            server.getChunkSource().broadcast(this, new ClientboundSetEntityDataPacket(getId(), List.of(
                    SynchedEntityData.DataValue.create(DEATH_MOMENTUM, momentum),
                    SynchedEntityData.DataValue.create(DEATH_IMPULSE, impulse),
                    SynchedEntityData.DataValue.create(CORPSE_POSE, entityData.get(CORPSE_POSE)))));
        }
        super.die(source);
    }

    @Override
    protected void tickDeath() {
        ++deathTime;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide && isDeadOrDying() && currentCorpsePose != null) {
            setPos(currentCorpsePose[5]);
            previousCorpsePose = currentCorpsePose;
            return;
        }
        if (!(level() instanceof ServerLevel server) || !isDeadOrDying() || isRemoved() || corpseExpiresAt < 0) {
            return;
        }
        setDeltaMovement(Vec3.ZERO);
        if (corpse == null) {
            var saved = entityData.get(CORPSE_POSE);
            if (saved.isEmpty()) {
                corpseYaw = yBodyRot;
                corpse = new VillagerCorpse(position(), corpseYaw, getScale(), child, female, Vec3.ZERO, Vec3.ZERO);
                publishCorpsePose(true);
            } else if (!saved.getBoolean("Settled")) {
                corpseYaw = saved.getFloat("Yaw");
                corpse = new VillagerCorpse(position(), corpseYaw, getScale(), child, female, Vec3.ZERO, Vec3.ZERO);
                corpse.restore(unpackPose(saved));
            }
        }
        if (corpse != null && !corpse.isSettled()) {
            corpse.tick(this);
            publishCorpsePose(true);
        }
        if (server.getGameTime() >= corpseExpiresAt) {
            server.getChunkSource().broadcast(this, new ClientboundSetEntityDataPacket(getId(),
                    List.of(SynchedEntityData.DataValue.create(CORPSE_POSE, entityData.get(CORPSE_POSE)))));
            server.broadcastEntityEvent(this, (byte) 60);
            remove(RemovalReason.KILLED);
        }
    }

    private void publishCorpsePose(boolean moveEntity) {
        Vec3[] points = corpse.pose();
        if (moveEntity) {
            setPos(points[5]);
        }
        var data = new CompoundTag();
        data.putFloat("Yaw", corpseYaw);
        data.putBoolean("Settled", corpse.isSettled());
        long[] coordinates = new long[points.length * 3];
        for (int i = 0; i < points.length; i++) {
            coordinates[3 * i] = Double.doubleToLongBits(points[i].x);
            coordinates[3 * i + 1] = Double.doubleToLongBits(points[i].y);
            coordinates[3 * i + 2] = Double.doubleToLongBits(points[i].z);
        }
        data.putLongArray("Points", coordinates);
        entityData.set(CORPSE_POSE, data);
    }

    private static Vec3[] unpackPose(CompoundTag data) {
        long[] coordinates = data.getLongArray("Points");
        if (coordinates.length != VillagerCorpse.POINTS * 3) {
            return null;
        }
        var points = new Vec3[VillagerCorpse.POINTS];
        for (int i = 0; i < points.length; i++) {
            points[i] = new Vec3(Double.longBitsToDouble(coordinates[3 * i]),
                    Double.longBitsToDouble(coordinates[3 * i + 1]), Double.longBitsToDouble(coordinates[3 * i + 2]));
        }
        return points;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (CORPSE_POSE.equals(key) && level().isClientSide) {
            previousCorpsePose = currentCorpsePose;
            currentCorpsePose = unpackPose(entityData.get(CORPSE_POSE));
            if (currentCorpsePose != null && isDeadOrDying()) {
                setPos(currentCorpsePose[5]);
            }
        }
    }

    public Vec3[] corpsePose(float partialTick) {
        if (currentCorpsePose == null) {
            return null;
        }
        if (previousCorpsePose == null || previousCorpsePose == currentCorpsePose) {
            return currentCorpsePose.clone();
        }
        var points = new Vec3[currentCorpsePose.length];
        for (int i = 0; i < points.length; i++) {
            points[i] = previousCorpsePose[i].lerp(currentCorpsePose[i], partialTick);
        }
        return points;
    }

    public float corpseYaw() {
        return entityData.get(CORPSE_POSE).getFloat("Yaw");
    }

    public boolean corpseSettled() {
        return entityData.get(CORPSE_POSE).getBoolean("Settled");
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        if (isDeadOrDying() && currentCorpsePose != null) {
            setPos(currentCorpsePose[5]);
        } else {
            super.lerpTo(x, y, z, yaw, pitch, steps);
        }
    }

    @Override
    public void handleEntityEvent(byte event) {
        // The last position update can still be interpolating when the removal effect arrives.
        if (event == 60 && currentCorpsePose != null) {
            setPos(currentCorpsePose[5]);
        }
        super.handleEntityEvent(event);
    }

    @Override
    public void travel(Vec3 input) {
        if (!isDeadOrDying() || !level().isClientSide && corpseExpiresAt < 0) {
            super.travel(input);
        }
    }

    @Override
    public boolean isPickable() {
        return isAlive() && super.isPickable();
    }

    @Override
    public boolean isPushable() {
        return isAlive() && super.isPushable();
    }

    private Vec3 lethalImpulse(DamageSource source) {
        Vec3 hitDirection = Vec3.ZERO;
        if (source.getDirectEntity() instanceof Projectile projectile) {
            hitDirection = projectile.getDeltaMovement();
        }
        if (hitDirection.lengthSqr() < .0001) {
            Vec3 sourcePosition = source.getSourcePosition();
            if (sourcePosition != null) {
                hitDirection = source.is(DamageTypeTags.IS_EXPLOSION)
                        ? position().add(0, getBbHeight() * .5, 0).subtract(sourcePosition)
                        : position().subtract(sourcePosition).multiply(1, 0, 1);
            }
        }
        if (hitDirection.lengthSqr() < .0001 && source.getEntity() != null) {
            hitDirection = position().subtract(source.getEntity().position()).multiply(1, 0, 1);
        }
        double strength = source instanceof EpicFightDamageSource epic
                ? Math.clamp(.16 + epic.calculateImpact() * .12, .16, .58)
                : Math.clamp(.16 + incomingDamage * .018, .16, .58);
        return hitDirection.normalize().scale(strength);
    }

    public Vec3 deathMomentum() {
        return asVec3(entityData.get(DEATH_MOMENTUM));
    }

    public Vec3 deathImpulse() {
        return asVec3(entityData.get(DEATH_IMPULSE));
    }

    private static Vector3f asVector(Vec3 value) {
        return new Vector3f((float) value.x, (float) value.y, (float) value.z);
    }

    private static Vec3 asVec3(Vector3f value) {
        return new Vec3(value.x, value.y, value.z);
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
        if (corpseExpiresAt >= 0 && isDeadOrDying()) {
            tag.putLong("CorpseExpiresAt", corpseExpiresAt);
            tag.put("CorpsePose", entityData.get(CORPSE_POSE).copy());
        }
        if (genetics != null && entityData.get(APPEARANCE) >= 0) {
            tag.put("Genetics", genetics.save());
            tag.putInt("Appearance", entityData.get(APPEARANCE));
            tag.putString("HomeRegion", region().name());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (isDeadOrDying()) {
            corpseExpiresAt = tag.contains("CorpseExpiresAt", Tag.TAG_LONG)
                    ? tag.getLong("CorpseExpiresAt") : level().getGameTime() + CORPSE_TICKS;
            var savedPose = tag.getCompound("CorpsePose");
            if (unpackPose(savedPose) != null) {
                entityData.set(CORPSE_POSE, savedPose);
            }
        }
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
    public boolean isControlledByLocalInstance() {
        if (getControllingPassenger() instanceof Player) {
            return super.isControlledByLocalInstance();
        }
        // Vanilla otherwise ties movement authority to AI. Keep travel physics
        // server-side while leaving goals and navigation disabled.
        return !level().isClientSide;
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
