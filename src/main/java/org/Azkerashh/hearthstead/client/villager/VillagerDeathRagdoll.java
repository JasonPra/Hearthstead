package org.Azkerashh.hearthstead.client.villager;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.Azkerashh.hearthstead.physics.Ragdoll;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class VillagerDeathRagdoll {
    private final Ragdoll physics = new Ragdoll();
    private final float yaw;
    private final boolean child;
    private final Ragdoll.Particle[] torso;
    private final Limb[] limbs;
    private final Quaternionf startTorsoBasis;
    private final PartPose body;
    private final PartPose head;
    private final Vec3 shoulderCenter;
    private int simulatedTick;

    VillagerDeathRagdoll(LivingEntity entity, float yaw, Vec3 origin, boolean child, Snapshot pose) {
        this.yaw = yaw;
        this.child = child;
        float entityScale = entity.getScale();
        // Seed the soles above the ground so swept contacts start outside the floor.
        var start = new Frame(origin.add(0, .03 * entityScale, 0), yaw, child, entityScale);
        this.body = pose.body;
        this.head = pose.head;
        this.simulatedTick = Math.max(0, entity.deathTime - 1);
        Vec3 velocity = entity.getDeltaMovement();
        if (velocity.lengthSqr() > .36) {
            velocity = velocity.normalize().scale(.6);
        }
        // The feet tend to catch on the ground while the heavier upper body keeps moving.
        double direction = (entity.getUUID().getLeastSignificantBits() & 255) / 256.0 * Math.TAU;
        Vec3 lean = new Vec3(Math.cos(direction) * .12, 0, Math.sin(direction) * .12);
        Vec3 upperVelocity = velocity.add(lean);
        var starts = pose.limbs;
        shoulderCenter = middle(starts[0].upper.position, starts[1].upper.position);
        startTorsoBasis = torsoBasis(starts[0].upper.position, starts[1].upper.position,
                starts[2].upper.position, starts[3].upper.position);

        double scale = entityScale * (child ? .5 : 1);
        Vec3 headCenter = head.position.scale(child ? 1.5 : 1)
                .add(vector(head.rotation.transform(new Vector3f(0, -4, 0))));
        Vec3 torsoCenter = middle(shoulderCenter, middle(starts[2].upper.position, starts[3].upper.position));
        torso = new Ragdoll.Particle[] {
                physics.add(start.world(starts[0].upper.position), upperVelocity, .16 * scale, 2),
                physics.add(start.world(starts[1].upper.position), upperVelocity, .16 * scale, 2),
                physics.add(start.world(starts[2].upper.position), velocity, .145 * scale, 2),
                physics.add(start.world(starts[3].upper.position), velocity, .145 * scale, 2),
                physics.add(start.world(headCenter), upperVelocity, (child ? .18 : .24) * entityScale, 1.6),
                physics.add(start.world(torsoCenter), velocity.add(lean.scale(.5)), .15 * scale, 2)
        };
        for (int first = 0; first < torso.length; first++) {
            for (int second = first + 1; second < torso.length; second++) {
                physics.connect(torso[first], torso[second]);
            }
        }

        limbs = new Limb[starts.length];
        for (int index = 0; index < starts.length; index++) {
            boolean arm = index < 2;
            LimbPose seed = starts[index];
            Vec3 limbVelocity = arm ? upperVelocity : velocity;
            var hinge = physics.add(start.world(seed.hinge), limbVelocity, (arm ? .13 : .14) * scale, 1);
            var end = physics.add(start.world(seed.end), limbVelocity, (arm ? .12 : .155) * scale, .75);
            physics.connect(torso[index], hinge);
            physics.connect(hinge, end);
            physics.limitFold(torso[index], hinge, end);
            limbs[index] = new Limb(seed, torso[index], hinge, end);
        }
    }

    void apply(VillagerModel<?> model, LivingEntity entity, float partialTick) {
        while (simulatedTick < entity.deathTime) {
            physics.tick((position, movement, radius) -> {
                var bounds = AABB.ofSize(position, radius * 2, radius * 2, radius * 2);
                return Entity.collideBoundingBox(entity, movement, bounds, entity.level(), List.of());
            });
            simulatedTick++;
        }
        var frame = new Frame(renderOrigin(entity, partialTick), yaw, child, entity.getScale());
        Vec3 leftShoulder = frame.model(torso[0].position(partialTick));
        Vec3 rightShoulder = frame.model(torso[1].position(partialTick));
        Quaternionf basis = torsoBasis(leftShoulder, rightShoulder,
                frame.model(torso[2].position(partialTick)), frame.model(torso[3].position(partialTick)));
        Quaternionf rotation = basis.mul(new Quaternionf(startTorsoBasis).invert());
        Vec3 center = middle(leftShoulder, rightShoulder);
        setPose(model.body, center.add(rotate(rotation, body.position.subtract(shoulderCenter))),
                new Quaternionf(rotation).mul(body.rotation));
        double headScale = child ? 1.5 : 1;
        Vec3 headPivot = center.add(rotate(rotation, head.position.scale(headScale).subtract(shoulderCenter)));
        setPose(model.head, headPivot.scale(1 / headScale), new Quaternionf(rotation).mul(head.rotation));

        limbs[0].apply(model.leftArm, frame, rotation, partialTick);
        limbs[1].apply(model.rightArm, frame, rotation, partialTick);
        limbs[2].apply(model.leftLeg, frame, rotation, partialTick);
        limbs[3].apply(model.rightLeg, frame, rotation, partialTick);

        // The collision particles describe the skeleton. Check the overhanging
        // corners of the posed cubes as well before drawing near the ground.
        var ground = new GroundContact(entity, frame);
        ground.check(model.head, headScale);
        for (var part : new ModelPart[] {model.body, model.leftArm, model.rightArm, model.leftLeg, model.rightLeg}) {
            ground.check(part, 1);
        }
        float lift = (float) (ground.lift / frame.unit());
        model.head.y -= lift / (float) headScale;
        model.body.y -= lift;
        model.leftArm.y -= lift;
        model.rightArm.y -= lift;
        model.leftLeg.y -= lift;
        model.rightLeg.y -= lift;
    }

    private static final class GroundContact {
        private final LivingEntity entity;
        private final Frame frame;
        private final Map<BlockPos, List<AABB>> shapes = new HashMap<>();
        private final Vector3f corner = new Vector3f();
        private double lift;

        GroundContact(LivingEntity entity, Frame frame) {
            this.entity = entity;
            this.frame = frame;
        }

        void check(ModelPart part, double headScale) {
            part.visit(new PoseStack(), (pose, path, index, cube) -> {
                for (int edge = 0; edge < 8; edge++) {
                    float x = (edge & 1) == 0 ? cube.minX : cube.maxX;
                    float y = (edge & 2) == 0 ? cube.minY : cube.maxY;
                    float z = (edge & 4) == 0 ? cube.minZ : cube.maxZ;
                    pose.pose().transformPosition(corner.set(x / 16, y / 16, z / 16));
                    checkCorner(frame.world(vector(corner).scale(16 * headScale)));
                }
            });
        }

        private void checkCorner(Vec3 point) {
            var block = BlockPos.containing(point);
            for (var shape : shapes.computeIfAbsent(block, this::collisionBoxes)) {
                if (point.x < shape.minX || point.x > shape.maxX || point.z < shape.minZ || point.z > shape.maxZ
                        || point.y < shape.minY || point.y >= shape.maxY) {
                    continue;
                }
                double penetration = shape.maxY - point.y;
                if (penetration <= .58 * frame.scale) {
                    lift = Math.max(lift, penetration + .005);
                }
            }
        }

        private List<AABB> collisionBoxes(BlockPos pos) {
            var level = entity.level();
            return level.getBlockState(pos).getCollisionShape(level, pos).toAabbs().stream()
                    .map(shape -> shape.move(pos)).toList();
        }
    }

    static Vec3 renderOrigin(LivingEntity entity, float partialTick) {
        return new Vec3(Mth.lerp(partialTick, entity.xOld, entity.getX()),
                Mth.lerp(partialTick, entity.yOld, entity.getY()),
                Mth.lerp(partialTick, entity.zOld, entity.getZ()));
    }

    private static Quaternionf torsoBasis(Vec3 left, Vec3 right, Vec3 leftHip, Vec3 rightHip) {
        Vector3f x = vector(left.subtract(right)).normalize();
        Vector3f down = vector(middle(leftHip, rightHip).subtract(middle(left, right)));
        Vector3f z = x.cross(down, new Vector3f()).normalize();
        Vector3f y = z.cross(x, new Vector3f()).normalize();
        return new Quaternionf().setFromNormalized(new Matrix3f().setColumn(0, x).setColumn(1, y).setColumn(2, z));
    }

    private static Vec3 middle(Vec3 first, Vec3 second) {
        return first.lerp(second, .5);
    }

    private static Vector3f vector(Vec3 point) {
        return new Vector3f((float) point.x, (float) point.y, (float) point.z);
    }

    private static Vec3 vector(Vector3f point) {
        return new Vec3(point.x, point.y, point.z);
    }

    private static Vec3 rotate(Quaternionf rotation, Vec3 point) {
        return vector(rotation.transform(vector(point)));
    }

    private static void setPose(ModelPart part, Vec3 position, Quaternionf rotation) {
        part.setPos((float) position.x, (float) position.y, (float) position.z);
        setRotation(part, rotation);
    }

    private static void setRotation(ModelPart part, Quaternionf rotation) {
        var angles = rotation.getEulerAnglesZYX(new Vector3f());
        part.setRotation(angles.x, angles.y, angles.z);
    }

    private record Frame(Vec3 origin, float yaw, boolean child, float scale) {
        double unit() {
            return scale * (child ? .5 / 16 : 1.0 / 16);
        }

        Vec3 world(Vec3 point) {
            return origin.add(point.multiply(unit(), -unit(), -unit())
                    .yRot(-yaw * Mth.DEG_TO_RAD)).add(0, scale * (child ? .751 : 1.501), 0);
        }

        Vec3 model(Vec3 point) {
            double unit = 1 / unit();
            Vec3 local = point.subtract(origin).subtract(0, scale * (child ? .751 : 1.501), 0)
                    .yRot(yaw * Mth.DEG_TO_RAD);
            return local.multiply(unit, -unit, -unit);
        }
    }

    record Snapshot(PartPose body, PartPose head, LimbPose[] limbs) {
        static Snapshot capture(VillagerModel<?> model, boolean child) {
            return new Snapshot(PartPose.capture(model.body), PartPose.capture(model.head), new LimbPose[] {
                    LimbPose.capture(model.leftArm, child ? 7.5 : 8.3),
                    LimbPose.capture(model.rightArm, child ? 7.5 : 8.3),
                    LimbPose.capture(model.leftLeg, child ? 9 : 9.6),
                    LimbPose.capture(model.rightLeg, child ? 9 : 9.6)
            });
        }
    }

    private record PartPose(Vec3 position, Quaternionf rotation) {
        static PartPose capture(ModelPart part) {
            return new PartPose(new Vec3(part.x, part.y, part.z),
                    new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot));
        }
    }

    private record LimbPose(PartPose upper, Quaternionf lowerRotation, Vec3 hinge, Vec3 end) {
        static LimbPose capture(ModelPart part, double endY) {
            var upper = PartPose.capture(part);
            var lower = PartPose.capture(part.getChild("lower"));
            var absoluteLower = new Quaternionf(upper.rotation).mul(lower.rotation);
            Vec3 hinge = upper.position.add(rotate(upper.rotation, lower.position));
            Vec3 end = hinge.add(rotate(absoluteLower, new Vec3(0, endY - lower.position.y, 0)));
            return new LimbPose(upper, absoluteLower, hinge, end);
        }
    }

    private record Limb(LimbPose seed, Ragdoll.Particle start, Ragdoll.Particle hinge, Ragdoll.Particle end) {
        void apply(ModelPart part, Frame frame, Quaternionf torsoRotation, float partial) {
            Vec3 first = frame.model(start.position(partial));
            Vec3 joint = frame.model(hinge.position(partial));
            Vec3 tip = frame.model(end.position(partial));
            Quaternionf upper = aim(new Quaternionf(torsoRotation).mul(seed.upper.rotation), joint.subtract(first));
            Quaternionf lower = aim(new Quaternionf(torsoRotation).mul(seed.lowerRotation), tip.subtract(joint));
            setPose(part, first, upper);
            setRotation(part.getChild("lower"), new Quaternionf(upper).invert().mul(lower));
        }

        private static Quaternionf aim(Quaternionf rotation, Vec3 direction) {
            if (direction.lengthSqr() < 1.0e-6) {
                return rotation;
            }
            Vector3f original = rotation.transform(new Vector3f(0, 1, 0));
            return new Quaternionf().rotationTo(original, vector(direction).normalize()).mul(rotation);
        }
    }
}
