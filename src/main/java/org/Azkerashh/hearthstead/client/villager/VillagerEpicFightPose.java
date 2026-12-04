package org.Azkerashh.hearthstead.client.villager;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.Azkerashh.hearthstead.entity.VillagerEpicFightPatch;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.model.armature.HumanoidArmature;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;

final class VillagerEpicFightPose {
    private final HumanoidArmature rig;
    private final OpenMatrix4f[] jointTransforms;
    private final float blend;

    private VillagerEpicFightPose(HumanoidArmature rig, Pose pose, float blend) {
        this.rig = rig;
        this.jointTransforms = rig.getPoseAsTransformMatrix(pose, false);
        this.blend = blend;
    }

    static VillagerEpicFightPose sample(LivingEntity villager, float age, float walkAmount) {
        // The vanilla renderer already supplies the death fall for Hearthstead villagers.
        if (villager.isDeadOrDying()) {
            return null;
        }
        var patch = EpicFightCapabilities.getEntityPatch(villager, VillagerEpicFightPatch.class);
        if (patch == null || patch.getArmature() == null || patch.getAnimator() == null) {
            return null;
        }
        var motion = patch.getCurrentLivingMotion();
        boolean action = patch.getEntityState().inaction() || patch.getEntityState().hurt()
                || motion == LivingMotions.FALL || motion == LivingMotions.MOUNT;
        float blend = action ? 1F : Mth.clamp(walkAmount * 6F, 0F, 1F);
        if (blend == 0) {
            return null;
        }
        float partialTick = Mth.clamp(age - villager.tickCount, 0F, 1F);
        return new VillagerEpicFightPose(patch.getArmature(), patch.getAnimator().getPose(partialTick), blend);
    }

    float blend() {
        return blend;
    }

    void apply(VillagerModel<?> model) {
        applyLimb(model.rightArm, rig.armR, rig.handR);
        applyLimb(model.leftArm, rig.armL, rig.handL);
        applyLimb(model.rightLeg, rig.thighR, rig.legR);
        applyLimb(model.leftLeg, rig.thighL, rig.legL);
    }

    private void applyLimb(ModelPart upperPart, Joint upper, Joint lower) {
        Quaternionf upperRotation = rotation(upper);
        Quaternionf lowerRotation = rotation(lower);
        // The skinning transforms are model-space rotations. The lower part
        // is already parented under the upper one, so give it only their difference.
        Quaternionf bend = new Quaternionf(upperRotation).invert().mul(lowerRotation);
        blendRotation(upperPart, upperRotation);
        blendRotation(upperPart.getChild("lower"), bend);
    }

    private Quaternionf rotation(Joint joint) {
        return OpenMatrix4f.exportToMojangMatrix(jointTransforms[joint.getId()])
                .mul(OpenMatrix4f.exportToMojangMatrix(joint.getToOrigin()))
                .getUnnormalizedRotation(new Quaternionf()).normalize();
    }

    private void blendRotation(ModelPart part, Quaternionf rigRotation) {
        // Epic Fight's rig is Y-up with its anatomical right on positive X.
        var target = new Quaternionf(-rigRotation.x, -rigRotation.y, rigRotation.z, rigRotation.w);
        var current = new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
        var angles = current.slerp(target, blend).getEulerAnglesZYX(new Vector3f());
        part.setRotation(angles.x, angles.y, angles.z);
    }
}
