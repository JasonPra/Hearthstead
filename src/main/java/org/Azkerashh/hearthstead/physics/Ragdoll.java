package org.Azkerashh.hearthstead.physics;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** A fixed-step particle rig with distance constraints and swept terrain contacts. */
public final class Ragdoll {
    private static final int SUBSTEPS = 3;
    private static final int SOLVER_PASSES = 4;
    private static final double STEP = 1.0 / SUBSTEPS;
    private static final double GRAVITY = .065;
    private static final double DRAG = Math.pow(.97, STEP);
    private final List<Particle> particles = new ArrayList<>();
    private final List<Link> links = new ArrayList<>();
    private final List<LimbLimit> limbs = new ArrayList<>();
    private int quietTicks;

    @FunctionalInterface
    public interface Terrain {
        Vec3 move(Vec3 position, Vec3 movement, double radius);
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

    public void limitFold(Particle first, Particle hinge, Particle end) {
        double upper = first.position.distanceTo(hinge.position);
        double lower = hinge.position.distanceTo(end.position);
        // Keep the two segments from folding completely back through each other.
        double minimum = Math.sqrt(upper * upper + lower * lower - upper * lower);
        links.add(new Link(first, end, Math.min(minimum, first.position.distanceTo(end.position)), upper + lower));
    }

    public void limitLimb(Particle leftShoulder, Particle rightShoulder, Particle root, Particle hinge,
            Particle end, boolean left, boolean arm, double scale) {
        limbs.add(new LimbLimit(leftShoulder, rightShoulder, root, hinge, end, left, arm, scale));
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
            particle.move(terrain, movement);
        }

        for (int pass = 0; pass < SOLVER_PASSES; pass++) {
            for (var particle : particles) {
                particle.beforeConstraints = particle.position;
            }
            for (var limb : limbs) {
                limb.solve();
            }
            for (var link : links) {
                link.solve();
            }
            for (var particle : particles) {
                Vec3 correction = particle.position.subtract(particle.beforeConstraints);
                particle.position = particle.beforeConstraints;
                particle.move(terrain, correction);
            }
        }

        for (var particle : particles) {
            Vec3 velocity = particle.position.subtract(particle.stepStart).scale(SUBSTEPS);
            // Dampen tangential velocity when a particle is resting on a block.
            if (velocity.y < .002 && Math.abs(terrain.move(particle.position,
                    new Vec3(0, -.012, 0), particle.radius).y) < .002) {
                velocity = new Vec3(velocity.x * .86, Math.max(0, velocity.y), velocity.z * .86);
            }
            particle.velocity = velocity;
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

        private Particle(Vec3 position, Vec3 velocity, double radius, double inverseMass) {
            this.position = position;
            this.previous = position;
            this.velocity = velocity;
            this.radius = radius;
            this.inverseMass = inverseMass;
        }

        public Vec3 position(float partialTick) {
            return previous.lerp(position, partialTick);
        }

        private void move(Terrain terrain, Vec3 movement) {
            if (movement.lengthSqr() > 1.0e-10) {
                position = position.add(terrain.move(position, movement, radius));
            }
        }
    }

    private record LimbLimit(Particle leftShoulder, Particle rightShoulder, Particle root, Particle hinge,
            Particle end, boolean left, boolean arm, double scale) {
        void solve() {
            Vec3 side = leftShoulder.position.subtract(rightShoulder.position).normalize();
            Vec3 outward = side.scale(left ? 1 : -1);
            double inwardAllowance = (arm ? .14 : .035) * scale;
            keepOnSide(hinge, outward, inwardAllowance);
            keepOnSide(end, outward, inwardAllowance);

            Vec3 upper = hinge.position.subtract(root.position).normalize();
            Vec3 bend = side.cross(upper).normalize().scale(arm ? -1 : 1);
            Vec3 lower = end.position.subtract(hinge.position);
            if (bend.lengthSqr() < .001 || lower.lengthSqr() < .001) {
                return;
            }
            double angle = Math.atan2(lower.dot(bend), lower.dot(upper));
            angle = Math.clamp(angle, 0, Math.toRadians(arm ? 120 : 105));
            Vec3 target = upper.scale(Math.cos(angle)).add(bend.scale(Math.sin(angle))).scale(lower.length());
            end.position = end.position.lerp(hinge.position.add(target), .65);
            keepOnSide(end, outward, inwardAllowance);
        }

        private void keepOnSide(Particle part, Vec3 outward, double allowance) {
            double lateral = part.position.subtract(root.position).dot(outward);
            if (lateral < -allowance) {
                part.position = part.position.add(outward.scale(-allowance - lateral));
            }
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
