package org.Azkerashh.hearthstead.physics;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** A fixed-step particle rig with distance constraints and swept terrain contacts. */
public final class Ragdoll {
    private static final int SUBSTEPS = 3;
    private static final int SOLVER_PASSES = 7;
    private static final double STEP = 1.0 / SUBSTEPS;
    private static final double GRAVITY = .065;
    private static final double DRAG = Math.pow(.97, STEP);
    private final List<Particle> particles = new ArrayList<>();
    private final List<Link> links = new ArrayList<>();
    private final List<Segment> segments = new ArrayList<>();
    private final List<LimbLimit> limbs = new ArrayList<>();
    private final List<RigidBody> bodies = new ArrayList<>();
    private final List<NeckLimit> necks = new ArrayList<>();
    private int quietTicks;

    @FunctionalInterface
    public interface Terrain {
        Vec3 move(Vec3 position, Vec3 movement, double radius);

        default Vec3 moveBox(Vec3 position, Vec3 movement, Vec3 halfExtents) {
            return move(position, movement, Math.max(halfExtents.x, Math.max(halfExtents.y, halfExtents.z)));
        }

        default Vec3 separate(Vec3 position, Vec3 halfExtents) {
            return Vec3.ZERO;
        }
    }

    public Particle add(Vec3 position, Vec3 velocity, double radius, double mass) {
        var particle = new Particle(position, velocity, radius, 1 / mass);
        particles.add(particle);
        return particle;
    }

    public void connect(Particle first, Particle second) {
        double length = first.position.distanceTo(second.position);
        links.add(new Link(first, second, length, length));
    }

    /** Swept contacts along the length of a limb or torso support. */
    public void coverSegment(Particle first, Particle second, double radius) {
        int samples = Math.max(2, (int) Math.ceil(first.position.distanceTo(second.position) / radius));
        for (int i = 0; i < samples; i++) {
            segments.add(new Segment(first, second, (i + .5) / samples, radius));
        }
    }

    /** A swept box on a rigid body's posed frame, with model-local half extents. */
    public void coverBody(RigidBody body, Vec3 center, Vec3 halfExtents) {
        body.contacts.add(new BodyContact(center, halfExtents));
    }

    public void limitFold(Particle first, Particle hinge, Particle end) {
        double upper = first.position.distanceTo(hinge.position);
        double lower = hinge.position.distanceTo(end.position);
        // Keep the two segments from folding completely back through each other.
        double minimum = Math.sqrt(upper * upper + lower * lower - upper * lower);
        links.add(new Link(first, end, Math.min(minimum, first.position.distanceTo(end.position)), upper + lower));
    }

    /** The first four anchors are the left and right shoulders, then the left and right hips. */
    public RigidBody rigidBody(Particle... anchors) {
        var body = new RigidBody(anchors);
        bodies.add(body);
        return body;
    }

    public void limitLimb(RigidBody torso, int anchor, Particle hinge, Particle end, double scale) {
        limbs.add(new LimbLimit(torso, anchor, hinge, end, scale));
    }

    public void limitNeck(RigidBody torso, int anchor, Particle skull) {
        necks.add(new NeckLimit(torso, anchor, skull));
    }

    public boolean isSettled() {
        return quietTicks >= 8;
    }

    public void tick(Terrain terrain) {
        if (isSettled()) {
            return;
        }
        for (var particle : particles) {
            particle.previous = particle.position;
        }
        for (int step = 0; step < SUBSTEPS; step++) {
            substep(terrain);
        }
        quietTicks++;
        for (var particle : particles) {
            if (particle.position.distanceToSqr(particle.previous) > .00035 || particle.velocity.lengthSqr() > .001) {
                quietTicks = 0;
                break;
            }
        }
        if (isSettled()) {
            for (var particle : particles) {
                particle.previous = particle.position;
            }
        }
    }

    private void substep(Terrain terrain) {
        for (var particle : particles) {
            particle.stepStart = particle.position;
            Vec3 movement = particle.velocity.scale(DRAG).add(0, -GRAVITY * STEP, 0).scale(STEP);
            particle.motionBudget = movement.length() * SUBSTEPS;
            particle.grounded = false;
            particle.move(terrain, movement);
        }
        for (var segment : segments) {
            segment.solve(terrain, true);
        }

        for (int pass = 0; pass < SOLVER_PASSES; pass++) {
            for (var particle : particles) {
                particle.beforeConstraints = particle.position;
            }
            for (var body : bodies) {
                body.solve(terrain);
            }
            for (var limb : limbs) {
                limb.solve();
            }
            for (var neck : necks) {
                neck.solve();
            }
            for (var link : links) {
                link.solve();
            }
            for (var particle : particles) {
                Vec3 correction = particle.position.subtract(particle.beforeConstraints);
                particle.position = particle.beforeConstraints;
                particle.move(terrain, correction);
            }
            for (var segment : segments) {
                segment.solve(terrain, false);
            }
        }

        for (var particle : particles) {
            Vec3 velocity = particle.position.subtract(particle.stepStart).scale(SUBSTEPS);
            // Dampen tangential velocity when a particle is resting on a block.
            if (particle.grounded || velocity.y < .002 && Math.abs(terrain.move(particle.position,
                    new Vec3(0, -.012, 0), particle.radius).y) < .002) {
                velocity = new Vec3(velocity.x * .86, 0, velocity.z * .86);
            }
            // Constraint projection enforces geometry. It must not add kinetic energy.
            double speed = velocity.length();
            particle.velocity = speed > particle.motionBudget ? velocity.scale(particle.motionBudget / speed) : velocity;
        }
    }

    public static final class Particle {
        private final double radius;
        private final double inverseMass;
        private Vec3 position;
        private Vec3 previous;
        private Vec3 beforeConstraints;
        private Vec3 stepStart;
        private Vec3 velocity;
        private double motionBudget;
        private boolean grounded;

        private Particle(Vec3 position, Vec3 velocity, double radius, double inverseMass) {
            this.position = position;
            this.previous = position;
            this.velocity = velocity;
            this.radius = radius;
            this.inverseMass = inverseMass;
        }

        void restore(Vec3 point) {
            position = point;
            previous = point;
            velocity = Vec3.ZERO;
        }

        public Vec3 position(float partialTick) {
            return previous.lerp(position, partialTick);
        }

        private void move(Terrain terrain, Vec3 movement) {
            if (movement.lengthSqr() > 1.0e-10) {
                Vec3 allowed = terrain.move(position, movement, radius);
                grounded |= movement.y < -1.0e-5 && allowed.y > movement.y + 1.0e-5;
                position = position.add(allowed);
            }
        }
    }

    public static final class RigidBody {
        private final Particle[] anchors;
        private final Vec3[] localPoints;
        private final BodyFrame rest;
        private final List<BodyContact> contacts = new ArrayList<>();

        private RigidBody(Particle[] anchors) {
            this.anchors = anchors.clone();
            rest = frame(1);
            localPoints = new Vec3[anchors.length];
            for (int index = 0; index < anchors.length; index++) {
                localPoints[index] = rest.local(anchors[index].position);
            }
        }

        public Vec3[] pose(float partialTick) {
            BodyFrame frame = frame(partialTick);
            var points = new Vec3[localPoints.length];
            for (int index = 0; index < points.length; index++) {
                points[index] = frame.world(localPoints[index]);
            }
            return points;
        }

        private void solve(Terrain terrain) {
            BodyFrame target = frame(1);
            BodyFrame start = frame(anchors[0].stepStart, anchors[1].stepStart,
                    anchors[2].stepStart.lerp(anchors[3].stepStart, .5));
            Vec3 correction = Vec3.ZERO;
            for (var contact : contacts) {
                Vec3 point = target.world(contact.center).add(correction);
                Vec3 extent = contact.extent(target);
                Vec3 from = start.world(contact.center);
                Vec3 previousExtent = contact.extent(start);
                Vec3 sweepExtent = new Vec3(Math.min(previousExtent.x, extent.x),
                        Math.min(previousExtent.y, extent.y), Math.min(previousExtent.z, extent.z));
                Vec3 movement = point.subtract(from);
                Vec3 allowed = terrain.moveBox(from, movement, sweepExtent);
                // Account for the new orientation as well as the support's translation.
                correction = correction.add(allowed.subtract(movement))
                        .add(terrain.separate(from.add(allowed), extent));
            }
            Vec3[] points = pose(1);
            if (correction.lengthSqr() > 0) {
                for (int index = 0; index < points.length; index++) {
                    points[index] = points[index].add(correction);
                    anchors[index].grounded |= correction.y > 0;
                }
            }
            for (int index = 0; index < points.length; index++) {
                anchors[index].position = points[index];
            }
        }

        private BodyFrame frame(float partialTick) {
            Vec3 left = anchors[0].position(partialTick);
            Vec3 right = anchors[1].position(partialTick);
            return frame(left, right, anchors[2].position(partialTick).lerp(anchors[3].position(partialTick), .5));
        }

        private BodyFrame frame(Vec3 left, Vec3 right, Vec3 hips) {
            Vec3 shoulders = left.lerp(right, .5);
            Vec3 center = shoulders.lerp(hips, .5);
            Vec3 side = left.subtract(right).normalize();
            Vec3 back = side.cross(hips.subtract(shoulders)).normalize();
            if (side.lengthSqr() < .5 || back.lengthSqr() < .5) {
                return rest == null
                        ? new BodyFrame(center, new Vec3(1, 0, 0), new Vec3(0, -1, 0), new Vec3(0, 0, -1))
                        : new BodyFrame(center, rest.side, rest.down, rest.back);
            }
            return new BodyFrame(center, side, back.cross(side), back);
        }
    }

    private record BodyContact(Vec3 center, Vec3 halfExtents) {
        Vec3 extent(BodyFrame frame) {
            return new Vec3(
                    Math.abs(frame.side.x) * halfExtents.x + Math.abs(frame.down.x) * halfExtents.y + Math.abs(frame.back.x) * halfExtents.z,
                    Math.abs(frame.side.y) * halfExtents.x + Math.abs(frame.down.y) * halfExtents.y + Math.abs(frame.back.y) * halfExtents.z,
                    Math.abs(frame.side.z) * halfExtents.x + Math.abs(frame.down.z) * halfExtents.y + Math.abs(frame.back.z) * halfExtents.z);
        }
    }

    private record BodyFrame(Vec3 center, Vec3 side, Vec3 down, Vec3 back) {
        Vec3 local(Vec3 point) {
            Vec3 offset = point.subtract(center);
            return new Vec3(offset.dot(side), offset.dot(down), offset.dot(back));
        }

        Vec3 world(Vec3 point) {
            return center.add(side.scale(point.x)).add(down.scale(point.y)).add(back.scale(point.z));
        }
    }

    private record LimbLimit(RigidBody torso, int anchor, Particle hinge, Particle end, double scale) {
        void solve() {
            var body = torso.frame(1);
            Vec3 root = torso.anchors[anchor].position;
            Vec3 outward = body.side.scale(anchor % 2 == 0 ? 1 : -1);
            boolean arm = anchor < 2;
            double inwardAllowance = (arm ? .14 : .035) * scale;
            double outwardAllowance = arm ? Double.POSITIVE_INFINITY : .23 * scale;
            if (!arm) {
                limitThigh(body, root, outward);
            }
            clampSpread(hinge, root, outward, inwardAllowance, outwardAllowance);
            clampSpread(end, root, outward, inwardAllowance, outwardAllowance);

            Vec3 upper = hinge.position.subtract(root).normalize();
            Vec3 bend = body.side.cross(upper).normalize().scale(arm ? -1 : 1);
            Vec3 lower = end.position.subtract(hinge.position);
            if (bend.lengthSqr() < .001 || lower.lengthSqr() < .001) {
                return;
            }
            double angle = Math.clamp(Math.atan2(lower.dot(bend), lower.dot(upper)), 0,
                    Math.toRadians(arm ? 110 : 82));
            Vec3 target = upper.scale(Math.cos(angle)).add(bend.scale(Math.sin(angle))).scale(lower.length());
            end.position = hinge.position.add(target);
            clampSpread(end, root, outward, inwardAllowance, outwardAllowance);
        }

        private void limitThigh(BodyFrame body, Vec3 root, Vec3 outward) {
            Vec3 thigh = hinge.position.subtract(root);
            double length = thigh.length();
            if (length < .001) {
                return;
            }
            Vec3 direction = thigh.scale(1 / length);
            double lateral = Math.clamp(direction.dot(outward), -.09, .30);
            double pitch = Math.clamp(Math.atan2(-direction.dot(body.back), direction.dot(body.down)),
                    Math.toRadians(-22), Math.toRadians(55));
            double sagittal = Math.sqrt(1 - lateral * lateral);
            Vec3 limited = body.down.scale(Math.cos(pitch) * sagittal)
                    .add(body.back.scale(-Math.sin(pitch) * sagittal)).add(outward.scale(lateral));
            hinge.position = root.add(limited.scale(length));
        }

        private static void clampSpread(Particle part, Vec3 root, Vec3 outward, double inward, double outwardLimit) {
            double lateral = part.position.subtract(root).dot(outward);
            part.position = part.position.add(outward.scale(Math.clamp(lateral, -inward, outwardLimit) - lateral));
        }
    }

    private record NeckLimit(RigidBody torso, int anchor, Particle skull) {
        void solve() {
            Vec3 neck = torso.anchors[anchor].position;
            Vec3 up = torso.frame(1).down.scale(-1);
            Vec3 offset = skull.position.subtract(neck);
            double length = offset.length();
            double axial = offset.dot(up);
            double maxTilt = Math.toRadians(32);
            if (length > .001 && axial < length * Math.cos(maxTilt)) {
                Vec3 sideways = offset.subtract(up.scale(axial)).normalize();
                skull.position = neck.add(up.scale(length * Math.cos(maxTilt)))
                        .add(sideways.scale(length * Math.sin(maxTilt)));
            }
        }
    }

    private record Segment(Particle first, Particle second, double fraction, double radius) {
        void solve(Terrain terrain, boolean initialStep) {
            Vec3 startFirst = initialStep ? first.stepStart : first.beforeConstraints;
            Vec3 startSecond = initialStep ? second.stepStart : second.beforeConstraints;
            Vec3 start = startFirst.lerp(startSecond, fraction);
            Vec3 movement = first.position.lerp(second.position, fraction).subtract(start);
            Vec3 extent = new Vec3(radius, radius, radius);
            Vec3 separation = terrain.separate(start, extent);
            Vec3 allowed = terrain.move(start.add(separation), movement.subtract(separation), radius);
            Vec3 correction = separation.add(allowed).subtract(movement);
            if (correction.lengthSqr() < 1.0e-10) {
                return;
            }

            // A contact nearer one joint moves that joint more, subject to its mass.
            if (movement.y < -1.0e-5 && correction.y > 1.0e-5) {
                first.grounded = true;
                second.grounded = true;
            }
            double nearFirst = 1 - fraction;
            double weight = nearFirst * nearFirst * first.inverseMass + fraction * fraction * second.inverseMass;
            first.move(terrain, correction.scale(nearFirst * first.inverseMass / weight));
            second.move(terrain, correction.scale(fraction * second.inverseMass / weight));
        }
    }

    private record Link(Particle first, Particle second, double min, double max) {
        void solve() {
            Vec3 offset = second.position.subtract(first.position);
            double distance = offset.length();
            if (distance < 1.0e-6) {
                return;
            }
            double target = Math.clamp(distance, min, max);
            if (target == distance) {
                return;
            }
            Vec3 correction = offset.scale((distance - target) / (distance * (first.inverseMass + second.inverseMass)));
            first.position = first.position.add(correction.scale(first.inverseMass));
            second.position = second.position.subtract(correction.scale(second.inverseMass));
        }
    }
}
