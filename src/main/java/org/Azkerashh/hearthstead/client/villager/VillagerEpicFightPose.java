package org.Azkerashh.hearthstead.client.villager;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.Azkerashh.hearthstead.entity.HearthsteadVillager;
import org.Azkerashh.hearthstead.entity.VillagerEpicFightPatch;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.model.armature.HumanoidArmature;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;

final class VillagerEpicFightPose {
    // LivingEntityRenderer applies this offset before drawing an unscaled adult model.
    private static final float FEET_PLANE = 1.501F;

    private final HumanoidArmature rig;
    private final OpenMatrix4f[] jointTransforms;
    private final float blend;
    private final boolean death;
    private final boolean forwardFall;

    private VillagerEpicFightPose(HumanoidArmature rig, Pose pose, float blend, boolean death, boolean forwardFall) {
        this.rig = rig;
        this.jointTransforms = rig.getPoseAsTransformMatrix(pose, false);
        this.blend = blend;
        this.death = death;
        this.forwardFall = forwardFall;
    }

    static VillagerEpicFightPose sample(LivingEntity villager, float age, float walkAmount) {
        var patch = EpicFightCapabilities.getEntityPatch(villager, VillagerEpicFightPatch.class);
        if (patch == null || patch.getArmature() == null || patch.getAnimator() == null) {
            return null;
        }
        float partialTick = Mth.clamp(age - villager.tickCount, 0F, 1F);
        if (villager.isDeadOrDying()) {
            if (villager.isBaby()) {
                return null;
            }
            // The player uses this same clip. Hold its last frame while the adult body remains.
            var clip = Animations.BIPED_DEATH.get().getAnimationClip();
            float elapsed = (villager.deathTime + partialTick) / 20F;
            return new VillagerEpicFightPose(patch.getArmature(),
                    clip.getPoseInTime(Math.min(elapsed, clip.getClipTime())), 1F, true,
                    villager instanceof HearthsteadVillager npc && npc.fallsForwardOnDeath());
        }
        var motion = patch.getCurrentLivingMotion();
        boolean action = patch.getEntityState().inaction() || patch.getEntityState().hurt()
                || motion == LivingMotions.FALL || motion == LivingMotions.MOUNT;
        float blend = action ? 1F : Mth.clamp(walkAmount * 6F, 0F, 1F);
        if (blend == 0) {
            return null;
        }
        return new VillagerEpicFightPose(patch.getArmature(), patch.getAnimator().getPose(partialTick), blend, false, false);
    }

    float blend() {
        return blend;
    }

    void apply(VillagerModel<?> model) {
        if (death) {
            // The animation moves the chest in model space. Keep the mesh's own lengths
            // and move its shoulder and waist attachments with the same chest transform.
            Matrix4f chest = skinningTransform(rig.chest);
            posePivot(model.body, chest);
            posePivot(model.head, chest);
            posePivot(model.rightArm, chest);
            posePivot(model.leftArm, chest);
            posePivot(model.rightLeg, chest);
            posePivot(model.leftLeg, chest);
            blendRotation(model.body, rotation(rig.chest));
            blendRotation(model.head, rotation(rig.head));
        }
        applyLimb(model.rightArm, rig.armR, rig.handR);
        applyLimb(model.leftArm, rig.armL, rig.handL);
        applyLimb(model.rightLeg, rig.thighR, rig.legR);
        applyLimb(model.leftLeg, rig.thighL, rig.legL);
        if (death) {
            var chest = partRotation(model.body);
            float upright = Math.abs(chest.transform(new Vector3f(0, 1, 0)).y);
            float rest = Mth.clamp((.85F - upright) / .65F, 0F, 1F);
            rest = rest * rest * (3F - 2F * rest);
            float liftAngle = forwardFall ? .10F : -.10F;
            restArm(model.leftArm, chest, -.22F, liftAngle, rest);
            restArm(model.rightArm, chest, .22F, liftAngle, rest);
            fitAboveFeetPlane(model.head, model.body, model.leftArm, model.rightArm, model.leftLeg, model.rightLeg);
        }
    }

    private static void restArm(ModelPart arm, Quaternionf chest, float outward, float liftAngle, float rest) {
        // Retarget the final arm pose for the villagers' cuboid limbs and clothing.
        // Rotate around the existing shoulder in chest space so the sleeve stays attached.
        var relaxed = new Quaternionf(chest).rotateZ(outward).rotateX(liftAngle);
        setRotation(arm, partRotation(arm).slerp(relaxed, rest));
        ModelPart forearm = arm.getChild("lower");
        setRotation(forearm, partRotation(forearm).slerp(new Quaternionf().rotationX(-.08F), rest));
    }

    private static void fitAboveFeetPlane(ModelPart... parts) {
        // The biped clip is authored for a different mesh. Keep the posed cuboids
        // above the adult model's feet plane without altering relative joint positions.
        float[] lowest = {FEET_PLANE};
        var stack = new PoseStack();
        for (ModelPart part : parts) {
            part.visit(stack, (pose, path, index, cube) -> {
                var matrix = pose.pose();
                float x = matrix.m01() >= 0 ? cube.maxX : cube.minX;
                float y = matrix.m11() >= 0 ? cube.maxY : cube.minY;
                float z = matrix.m21() >= 0 ? cube.maxZ : cube.minZ;
                float bottom = matrix.m31()
                        + (matrix.m01() * x + matrix.m11() * y + matrix.m21() * z) / 16F;
                lowest[0] = Math.max(lowest[0], bottom);
            });
        }
        float lift = (lowest[0] - FEET_PLANE) * 16F;
        for (ModelPart part : parts) {
            part.y -= lift;
        }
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

    private static void posePivot(ModelPart part, Matrix4f transform) {
        var bind = part.getInitialPose();
        var pivot = transform.transformPosition(new Vector3f(-bind.x / 16F, (24F - bind.y) / 16F, bind.z / 16F));
        part.setPos(-pivot.x * 16F, 24F - pivot.y * 16F, pivot.z * 16F);
    }

    private Matrix4f skinningTransform(Joint joint) {
        var transform = OpenMatrix4f.exportToMojangMatrix(jointTransforms[joint.getId()])
                .mul(OpenMatrix4f.exportToMojangMatrix(joint.getToOrigin()));
        if (forwardFall) {
            // Reflect the motion in depth while keeping the bind pose facing forward.
            transform.scale(1F, 1F, -1F).scaleLocal(1F, 1F, -1F);
        }
        return transform;
    }

    private Quaternionf rotation(Joint joint) {
        return skinningTransform(joint).getUnnormalizedRotation(new Quaternionf()).normalize();
    }

    private void blendRotation(ModelPart part, Quaternionf rigRotation) {
        // Epic Fight's rig is Y-up with its anatomical right on positive X.
        var target = new Quaternionf(-rigRotation.x, -rigRotation.y, rigRotation.z, rigRotation.w);
        setRotation(part, partRotation(part).slerp(target, blend));
    }

    private static Quaternionf partRotation(ModelPart part) {
        return new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
    }

    private static void setRotation(ModelPart part, Quaternionf rotation) {
        var angles = rotation.getEulerAnglesZYX(new Vector3f());
        part.setRotation(angles.x, angles.y, angles.z);
    }
}
