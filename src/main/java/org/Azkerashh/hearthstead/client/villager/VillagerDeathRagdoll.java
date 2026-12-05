package org.Azkerashh.hearthstead.client.villager;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.Azkerashh.hearthstead.entity.HearthsteadVillager;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Render only. The original villager's server pose drives every body part. */
final class VillagerDeathRagdoll {
    private VillagerDeathRagdoll() {
    }

    static Vec3 apply(VillagerModel<?> model, HearthsteadVillager villager, float partialTick) {
        Vec3[] points = villager.corpsePose(partialTick);
        if (points == null) {
            return null;
        }
        Vec3 center = points[5];
        Vec3 origin = new Vec3(Mth.lerp(partialTick, villager.xOld, villager.getX()),
                Mth.lerp(partialTick, villager.yOld, villager.getY()),
                Mth.lerp(partialTick, villager.zOld, villager.getZ()));
        double scale = villager.getScale();
        double unit = scale * (villager.isBaby() ? .5 : 1) / 16;
        double headScale = villager.isBaby() ? 1.5 : 1;
        double verticalOffset = scale * (villager.isBaby() ? .751 : 1.501);
        for (int i = 0; i < points.length; i++) {
            points[i] = points[i].subtract(origin).subtract(0, verticalOffset, 0)
                    .yRot(villager.corpseYaw() * Mth.DEG_TO_RAD).multiply(1 / unit, -1 / unit, -1 / unit);
        }

        Vec3 side = points[0].subtract(points[1]).normalize();
        Vec3 hips = points[2].lerp(points[3], .5);
        Vec3 shoulders = points[0].lerp(points[1], .5);
        Vec3 back = side.cross(hips.subtract(shoulders)).normalize();
        Vec3 down = back.cross(side);
        Quaternionf body = new Quaternionf().setFromNormalized(new Matrix3f()
                .setColumn(0, vector(side)).setColumn(1, vector(down)).setColumn(2, vector(back)));
        setPose(model.body, points[4], body);
        setPose(model.head, points[4].scale(1 / headScale),
                aim(body, points[6].subtract(points[4]), -1));

        var limbs = new ModelPart[] {model.leftArm, model.rightArm, model.leftLeg, model.rightLeg};
        for (int i = 0; i < limbs.length; i++) {
            int hinge = 7 + i * 2;
            Quaternionf upper = aim(body, points[hinge].subtract(points[i]), 1);
            Quaternionf lower = aim(upper, points[hinge + 1].subtract(points[hinge]), 1);
            var bindPose = limbs[i].getInitialPose();
            Vector3f root = body.transform(new Vector3f(bindPose.x, bindPose.y, bindPose.z));
            // Interpolated particles can shrink a joint's offset during a fast turn.
            // Attach the mesh at its rigid bind pivot and use the particles for its direction.
            setPose(limbs[i], points[4].add(root.x, root.y, root.z), upper);
            setRotation(limbs[i].getChild("lower"), new Quaternionf(upper).invert().mul(lower));
        }
        return center;
    }

    private static Quaternionf aim(Quaternionf base, Vec3 target, int axis) {
        if (target.lengthSqr() < 1.0e-6) {
            return new Quaternionf(base);
        }
        Vector3f direction = base.transform(new Vector3f(0, axis, 0));
        return new Quaternionf().rotationTo(direction, vector(target).normalize()).mul(base);
    }

    private static Vector3f vector(Vec3 point) {
        return new Vector3f((float) point.x, (float) point.y, (float) point.z);
    }

    private static void setPose(ModelPart part, Vec3 position, Quaternionf rotation) {
        part.setPos((float) position.x, (float) position.y, (float) position.z);
        setRotation(part, rotation);
    }

    private static void setRotation(ModelPart part, Quaternionf rotation) {
        var angles = rotation.getEulerAnglesZYX(new Vector3f());
        part.setRotation(angles.x, angles.y, angles.z);
    }
}
