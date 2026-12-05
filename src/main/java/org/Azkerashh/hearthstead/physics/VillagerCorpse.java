package org.Azkerashh.hearthstead.physics;

import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The server's corpse rig. Point order is shared by the renderer and the network pose. */
public final class VillagerCorpse {
    public static final int POINTS = 15;
    private final Ragdoll solver = new Ragdoll();
    private final Ragdoll.Particle[] points = new Ragdoll.Particle[POINTS];
    private final Ragdoll.RigidBody torso;

    public VillagerCorpse(Vec3 origin, float yaw, float scale, boolean child, boolean female,
            Vec3 momentum, Vec3 impulse) {
        double unit = scale * (child ? .5 : 1) / 16;
        double shoulder = child || female ? 4.5 : 5;
        double hip = child ? 1.8 : 1.9;
        double shoulderY = child ? 3 : 2;
        double hipY = child ? 13 : 12;
        double top = scale * (child ? .751 : 1.501) + .08 * scale;
        if (momentum.lengthSqr() > .36) {
            momentum = momentum.normalize().scale(.6);
        }
        Vec3[] rest = {
                new Vec3(shoulder, shoulderY, 0), new Vec3(-shoulder, shoulderY, 0),
                new Vec3(hip, hipY, 0), new Vec3(-hip, hipY, 0),
                Vec3.ZERO, new Vec3(0, (shoulderY + hipY) * .5, 0),
                new Vec3(0, child ? -4 : -4.4, 0),
                new Vec3(shoulder, shoulderY + 4, .18), new Vec3(shoulder, shoulderY + (child ? 7.25 : 8), 0),
                new Vec3(-shoulder, shoulderY + 4, .18), new Vec3(-shoulder, shoulderY + (child ? 7.25 : 8), 0),
                new Vec3(hip, hipY + (child ? 5 : 6), -.18), new Vec3(hip, hipY + (child ? 9 : 8.8), 0),
                new Vec3(-hip, hipY + (child ? 5 : 6), -.18), new Vec3(-hip, hipY + (child ? 9 : 8.8), 0)
        };
        double[] force = {1, 1, .55, .55, 1, .78, 1, .65, .42, .65, .42, .30, .12, .30, .12};
        double[] radius = {2.7, 2.7, 2.6, 2.6, 1.45, 2.8, child ? 6.4 : 4.85, 2.55, 2.75,
                2.55, 2.75, 2.65, 3.7, 2.65, 3.7};
        for (int i = 0; i < points.length; i++) {
            Vec3 position = origin.add(rest[i].multiply(unit, -unit, -unit).yRot(-yaw * Mth.DEG_TO_RAD))
                    .add(0, top, 0);
            points[i] = solver.add(position, momentum.add(impulse.scale(force[i])), radius[i] * unit,
                    i < 6 ? 2 : i == 6 ? 1.6 : 1);
        }
        torso = solver.rigidBody(points[0], points[1], points[2], points[3], points[4], points[5]);
        double centerY = (shoulderY + hipY) * .5;
        // Sample the width of the vest and belt as well as the centerline.
        double bodyTop = child ? 2 : -.35;
        double bodyBottom = child ? (female ? 13 : 16.5) : (female ? 12 : 14);
        for (double y = bodyTop; y < bodyBottom; y += 2) {
            double height = Math.min(2, bodyBottom - y);
            solver.coverBody(torso, new Vec3(0, (y + height / 2 - centerY) * unit, 0),
                    new Vec3((child || female ? 4.0 : 4.55) * unit, height / 2 * unit, 2.8 * unit));
        }
        for (int i = 0; i < 5; i++) {
            solver.coverSegment(points[i], points[5], 2.75 * unit);
        }
        solver.coverSegment(points[0], points[2], 2.65 * unit);
        solver.coverSegment(points[1], points[3], 2.65 * unit);
        solver.connect(points[4], points[6]);
        solver.coverSegment(points[4], points[6], 2.35 * unit);
        solver.limitNeck(torso, 4, points[6]);
        for (int i = 0; i < 4; i++) {
            int hinge = 7 + i * 2;
            boolean arm = i < 2;
            solver.connect(points[i], points[hinge]);
            solver.connect(points[hinge], points[hinge + 1]);
            solver.coverSegment(points[i], points[hinge], (arm ? 2.4 : 2.6) * unit);
            solver.coverSegment(points[hinge], points[hinge + 1], (arm ? 2.5 : 2.85) * unit);
            solver.limitLimb(torso, i, points[hinge], points[hinge + 1], unit * 16);
        }
    }

    public void restore(Vec3[] pose) {
        for (int i = 0; i < points.length; i++) {
            points[i].restore(pose[i]);
        }
    }

    public Vec3[] pose() {
        Vec3[] anchors = torso.pose(1);
        var result = new Vec3[POINTS];
        System.arraycopy(anchors, 0, result, 0, anchors.length);
        for (int i = anchors.length; i < POINTS; i++) {
            result[i] = points[i].position(1);
        }
        return result;
    }

    public boolean isSettled() {
        return solver.isSettled();
    }

    public void tick(Entity entity) {
        solver.tick(new Ragdoll.Terrain() {
            @Override
            public Vec3 move(Vec3 position, Vec3 movement, double radius) {
                return Entity.collideBoundingBox(entity, movement,
                        AABB.ofSize(position, radius * 2, radius * 2, radius * 2), entity.level(), List.of());
            }

            @Override
            public Vec3 moveBox(Vec3 position, Vec3 movement, Vec3 halfExtents) {
                if (movement.lengthSqr() < 1.0e-10) {
                    return movement;
                }
                return Entity.collideBoundingBox(entity, movement,
                        AABB.ofSize(position, halfExtents.x * 2, halfExtents.y * 2, halfExtents.z * 2),
                        entity.level(), List.of());
            }

            @Override
            public Vec3 separate(Vec3 position, Vec3 halfExtents) {
                AABB box = AABB.ofSize(position, halfExtents.x * 2, halfExtents.y * 2, halfExtents.z * 2);
                Vec3 correction = Vec3.ZERO;
                for (var shape : entity.level().getBlockCollisions(entity, box)) {
                    for (AABB obstacle : shape.toAabbs()) {
                        AABB shifted = box.move(correction);
                        if (shifted.intersects(obstacle)) {
                            correction = correction.add(separation(shifted, obstacle));
                        }
                    }
                }
                return correction;
            }
        });
    }

    private static Vec3 separation(AABB box, AABB obstacle) {
        double x = shorter(obstacle.minX - box.maxX, obstacle.maxX - box.minX);
        double y = shorter(obstacle.minY - box.maxY, obstacle.maxY - box.minY);
        double z = shorter(obstacle.minZ - box.maxZ, obstacle.maxZ - box.minZ);
        if (Math.abs(y) <= Math.min(Math.abs(x), Math.abs(z))) {
            return new Vec3(0, y, 0);
        }
        return Math.abs(x) < Math.abs(z) ? new Vec3(x, 0, 0) : new Vec3(0, 0, z);
    }

    private static double shorter(double negative, double positive) {
        return -negative < positive ? negative : positive;
    }
}
