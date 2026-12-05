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
import org.Azkerashh.hearthstead.entity.HearthsteadVillager;
import org.Azkerashh.hearthstead.physics.Ragdoll;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class VillagerDeathRagdoll {
    private final Ragdoll physics = new Ragdoll();
    private final float yaw;
    private final boolean child;
    private final Ragdoll.RigidBody torso;
    private final Limb[] limbs;
    private final Ragdoll.Particle skull;
    private final Quaternionf startTorsoBasis;
    private final PartPose body;
    private final PartPose head;
    private final Vec3 shoulderCenter;
    private int simulatedTick;
    private Vec3 shadowCenter;
    private int settledTick = -1;

    VillagerDeathRagdoll(LivingEntity entity, float yaw, Vec3 origin, boolean child, Snapshot pose, Snapshot previous) {
        this.yaw = yaw;
        this.child = child;
        float entityScale = entity.getScale();
        // Seed the soles above the ground so swept contacts start outside the floor.
        var start = new Frame(origin.add(0, .055 * entityScale, 0), yaw, child, entityScale);
        this.body = pose.body;
        this.head = pose.head;
        this.simulatedTick = Math.max(0, entity.deathTime - 1);
        Vec3 velocity = entity instanceof HearthsteadVillager villager ? villager.deathMomentum() : entity.getDeltaMovement();
        Vec3 impulse = entity instanceof HearthsteadVillager villager ? villager.deathImpulse() : Vec3.ZERO;
        if (velocity.lengthSqr() > .36) {
            velocity = velocity.normalize().scale(.6);
        }
        Vec3 upperVelocity = velocity.add(impulse);
        Vec3 pelvisVelocity = velocity.add(impulse.scale(.55));
        var starts = pose.limbs;
        shoulderCenter = middle(starts[0].upper.position, starts[1].upper.position);
        startTorsoBasis = torsoBasis(starts[0].upper.position, starts[1].upper.position,
                starts[2].upper.position, starts[3].upper.position);

        double scale = entityScale * (child ? .5 : 1);
        Vec3 neck = head.position.scale(child ? 1.5 : 1);
        Vec3 torsoCenter = middle(shoulderCenter, middle(starts[2].upper.position, starts[3].upper.position));
        var anchors = new Ragdoll.Particle[] {
                physics.add(start.world(starts[0].upper.position), upperVelocity, .16 * scale, 2),
                physics.add(start.world(starts[1].upper.position), upperVelocity, .16 * scale, 2),
                physics.add(start.world(starts[2].upper.position), pelvisVelocity, .145 * scale, 2),
                physics.add(start.world(starts[3].upper.position), pelvisVelocity, .145 * scale, 2),
                physics.add(start.world(neck), upperVelocity, .09 * scale, 2),
                physics.add(start.world(torsoCenter), velocity.add(impulse.scale(.78)), .15 * scale, 2)
        };
        torso = physics.rigidBody(anchors);
        // Cover the trunk between the pelvis, shoulders and sternum.
        physics.coverSegment(anchors[0], anchors[2], .165 * scale);
        physics.coverSegment(anchors[1], anchors[3], .165 * scale);
        for (int index = 0; index < 5; index++) {
            physics.coverSegment(anchors[index], anchors[5], .165 * scale);
        }
        Vec3 headCenter = pose.headCenter(child);
        skull = physics.add(start.world(headCenter),
                carryMotion(start, upperVelocity, headCenter, previous == null ? headCenter : previous.headCenter(child)),
                (child ? .18 : .24) * entityScale, 1.6);
        physics.connect(anchors[4], skull);
        physics.coverSegment(anchors[4], skull, (child ? .13 : .145) * entityScale);
        physics.limitNeck(torso, 4, skull);

        limbs = new Limb[starts.length];
        for (int index = 0; index < starts.length; index++) {
            boolean arm = index < 2;
            LimbPose seed = starts[index];
            LimbPose earlier = previous == null ? seed : previous.limbs[index];
            // A small bend gives straight joints a direction to buckle under load.
            // Impacts and the last rendered motion supply their velocity.
            Vec3 hingePoint = seed.hinge;
            Vec3 upperDirection = hingePoint.subtract(seed.upper.position).normalize();
            Vec3 lowerDirection = seed.end.subtract(hingePoint).normalize();
            if (upperDirection.dot(lowerDirection) > .999) {
                hingePoint = hingePoint.add(rotate(seed.upper.rotation, new Vec3(0, 0, arm ? .18 : -.18)));
            }
            var hinge = physics.add(start.world(hingePoint),
                    carryMotion(start, velocity.add(impulse.scale(arm ? .65 : .30)), seed.hinge, earlier.hinge), (arm ? .13 : .14) * scale, 1);
            var end = physics.add(start.world(seed.end),
                    carryMotion(start, velocity.add(impulse.scale(arm ? .42 : .12)), seed.end, earlier.end), (arm ? .12 : .155) * scale, .75);
            physics.connect(anchors[index], hinge);
            physics.connect(hinge, end);
            physics.coverSegment(anchors[index], hinge, (arm ? .147 : .16) * scale);
            physics.coverSegment(hinge, end, (arm ? .15 : .178) * scale);
            physics.limitLimb(torso, index, hinge, end, scale);
            limbs[index] = new Limb(seed, hinge, end);
        }
    }

    private static Vec3 carryMotion(Frame frame, Vec3 velocity, Vec3 point, Vec3 previous) {
        Vec3 jointMotion = frame.world(point).subtract(frame.world(previous));
        double speed = jointMotion.length();
        return velocity.add(speed > .25 ? jointMotion.scale(.25 / speed) : jointMotion);
    }

    void apply(VillagerModel<?> model, LivingEntity entity, float partialTick) {
        int nextTick = Math.min(entity.deathTime, simulatedTick + 6);
        while (simulatedTick < nextTick && !physics.isSettled()) {
            physics.tick((position, movement, radius) -> {
                var bounds = AABB.ofSize(position, radius * 2, radius * 2, radius * 2);
                // Sweeps only prevent new overlaps. A seeded or projected contact
                // can already be partly inside a block and needs to get out first.
                double lift = 0;
                for (var shape : entity.level().getBlockCollisions(entity, bounds)) {
                    for (var block : shape.toAabbs()) {
                        if (block.intersects(bounds) && block.maxY > position.y - radius
                                && block.maxY - bounds.minY <= radius * 2) {
                            lift = Math.max(lift, block.maxY - bounds.minY);
                        }
                    }
                }
                Vec3 recovery = new Vec3(0, lift, 0);
                return recovery.add(Entity.collideBoundingBox(entity, movement, bounds.move(recovery),
                        entity.level(), List.of()));
            });
            simulatedTick++;
        }
        if (physics.isSettled() && settledTick < 0) {
            settledTick = entity.deathTime;
        }
        var frame = new Frame(renderOrigin(entity, partialTick), yaw, child, entity.getScale());
        Vec3[] anchors = torso.pose(partialTick);
        Vec3 leftShoulder = frame.model(anchors[0]);
        Vec3 rightShoulder = frame.model(anchors[1]);
        Quaternionf basis = torsoBasis(leftShoulder, rightShoulder,
                frame.model(anchors[2]), frame.model(anchors[3]));
        Quaternionf rotation = basis.mul(new Quaternionf(startTorsoBasis).invert());
        Vec3 center = middle(leftShoulder, rightShoulder);
        setPose(model.body, center.add(rotate(rotation, body.position.subtract(shoulderCenter))),
                new Quaternionf(rotation).mul(body.rotation));
        double headScale = child ? 1.5 : 1;
        Vec3 headPivot = frame.model(anchors[4]);
        Vec3 headDirection = frame.model(skull.position(partialTick)).subtract(headPivot);
        Quaternionf headRotation = new Quaternionf(rotation).mul(head.rotation);
        if (headDirection.lengthSqr() > 1.0e-6) {
            Vector3f up = headRotation.transform(new Vector3f(0, -1, 0));
            headRotation.premul(new Quaternionf().rotationTo(up, vector(headDirection).normalize()));
        }
        setPose(model.head, headPivot.scale(1 / headScale), headRotation);

        limbs[0].apply(model.leftArm, frame, rotation, frame.model(anchors[0]), partialTick);
        limbs[1].apply(model.rightArm, frame, rotation, frame.model(anchors[1]), partialTick);
        limbs[2].apply(model.leftLeg, frame, rotation, frame.model(anchors[2]), partialTick);
        limbs[3].apply(model.rightLeg, frame, rotation, frame.model(anchors[3]), partialTick);

        // The collision particles describe the skeleton. Check the overhanging
        // corners of the posed cubes as well before drawing near the ground.
        var ground = new GroundContact(entity, frame);
        ground.check(model.head, headScale);
        for (var part : new ModelPart[] {model.body, model.leftArm, model.rightArm, model.leftLeg, model.rightLeg}) {
            ground.check(part, 1);
        }
        float lift = (float) (Math.min(ground.lift, .065 * frame.scale) / frame.unit());
        model.head.y -= lift / (float) headScale;
        model.body.y -= lift;
        model.leftArm.y -= lift;
        model.rightArm.y -= lift;
        model.leftLeg.y -= lift;
        model.rightLeg.y -= lift;
        shadowCenter = anchors[5].add(0, lift * frame.unit(), 0);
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

    Vec3 shadowCenter() {
        return shadowCenter;
    }

    boolean clothCanRest(int deathTime) {
        return settledTick >= 0 && deathTime - settledTick > 10;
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
        Vec3 headCenter(boolean child) {
            return head.position.scale(child ? 1.5 : 1).add(rotate(head.rotation, new Vec3(0, -4, 0)));
        }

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

    private record Limb(LimbPose seed, Ragdoll.Particle hinge, Ragdoll.Particle end) {
        void apply(ModelPart part, Frame frame, Quaternionf torsoRotation, Vec3 first, float partial) {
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
