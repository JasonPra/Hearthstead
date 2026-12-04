package org.Azkerashh.hearthstead.client.villager;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;

/** A closed cloth surface simulated in garment-local model pixels. */
final class SkirtCloth {
    private static final int AROUND = 16;
    private static final int ROWS = 6;
    private static final float STEP = .25F;

    /** Both endpoints are in garment-local space so other animation rigs can supply their poses. */
    record Leg(Vector3f hip, Vector3f ankle, float radius) {
    }

    private final Vector3f[] rest = new Vector3f[ROWS * AROUND];
    private final Vector3f[] positions = new Vector3f[rest.length];
    private final Vector3f[] previous = new Vector3f[rest.length];
    private final Vector3f offset = new Vector3f();
    private final Vector3f axis = new Vector3f();
    private final Vector3f nearest = new Vector3f();
    private float simulatedAge = Float.NaN;

    SkirtCloth(float waist, float hem, float halfWidth, float halfDepth) {
        for (int row = 0; row < ROWS; row++) {
            float t = row / (float) (ROWS - 1);
            for (int col = 0; col < AROUND; col++) {
                double angle = (col + .5) * Math.TAU / AROUND;
                float x = roundedSquare(Math.cos(angle)) * halfWidth * (.84F + .16F * t);
                float z = roundedSquare(Math.sin(angle)) * halfDepth * (.85F + .15F * t);
                int index = index(row, col);
                rest[index] = new Vector3f(x, waist + t * (hem - waist), z);
                positions[index] = new Vector3f(rest[index]);
                previous[index] = new Vector3f(rest[index]);
            }
        }
    }

    private static float roundedSquare(double value) {
        return (float) Math.copySign(Math.pow(Math.abs(value), .62), value);
    }

    void update(float age, Leg left, Leg right) {
        if (!Float.isFinite(simulatedAge) || age < simulatedAge || age - simulatedAge > 3) {
            for (int i = 0; i < rest.length; i++) {
                positions[i].set(rest[i]);
                previous[i].set(rest[i]);
            }
            simulatedAge = age - STEP;
        }
        while (simulatedAge + STEP <= age) {
            step(left, right);
            simulatedAge += STEP;
        }
    }

    private void step(Leg left, Leg right) {
        // Verlet integration gives the hem momentum. The first ring is pinned at the waist.
        for (int i = AROUND; i < positions.length; i++) {
            var point = positions[i];
            offset.set(point).sub(previous[i]).mul(.86F);
            previous[i].set(point);
            point.add(offset).add(0, .085F, 0);
            // A small restoring force keeps the fabric draped after the legs move away.
            point.lerp(rest[i], .026F);
        }
        for (int pass = 0; pass < 5; pass++) {
            for (int row = 1; row < ROWS; row++) {
                for (int col = 0; col < AROUND; col++) {
                    int point = index(row, col);
                    constrain(point, index(row, col + 1), .65F);
                    constrain(point, index(row - 1, col), .92F);
                    constrain(point, index(row - 1, col + 1), .30F);
                }
            }
            for (int i = AROUND; i < positions.length; i++) {
                collide(i, left);
                collide(i, right);
            }
        }
    }

    private void constrain(int a, int b, float stiffness) {
        offset.set(positions[b]).sub(positions[a]);
        float length = offset.length();
        if (length < .0001F) {
            return;
        }
        boolean pinned = b < AROUND;
        offset.mul(stiffness * (length - rest[a].distance(rest[b])) / length * (pinned ? 1 : .5F));
        positions[a].add(offset);
        if (!pinned) {
            positions[b].sub(offset);
        }
    }

    private void collide(int i, Leg leg) {
        var point = positions[i];
        leg.ankle().sub(leg.hip(), axis);
        float projection = axis.dot(offset.set(point).sub(leg.hip())) / Math.max(.001F, axis.lengthSquared());
        nearest.set(leg.hip()).fma(Math.clamp(projection, 0, 1), axis);
        offset.set(point).sub(nearest);
        float distance = offset.length();
        if (distance >= leg.radius()) {
            return;
        }
        if (distance < .001F) {
            offset.set(rest[i].x, 0, rest[i].z).normalize();
        } else {
            offset.div(distance);
        }
        point.set(nearest).fma(leg.radius(), offset);
    }

    void render(PoseStack.Pose pose, VertexConsumer sink, int light, int overlay, int color) {
        var normal = new Vector3f();
        for (int row = 0; row < ROWS - 1; row++) {
            for (int col = 0; col < AROUND; col++) {
                var a = positions[index(row, col)];
                var b = positions[index(row + 1, col)];
                var c = positions[index(row + 1, col + 1)];
                var d = positions[index(row, col + 1)];
                b.sub(a, normal).cross(d.sub(a, offset));
                if (normal.lengthSquared() < .0001F) {
                    continue;
                }
                normal.normalize();
                float u0 = (68 + col * 1.25F) / 128;
                float u1 = u0 + 1.25F / 128;
                // Continue the existing tunic cloth on the skirt and use its linen trim at the hem.
                float v0 = (row == ROWS - 2 ? 100 : 5 + row * 2) / 128F;
                float v1 = v0 + 2 / 128F;
                vertex(sink, pose, a, normal, u0, v0, light, overlay, color);
                vertex(sink, pose, b, normal, u0, v1, light, overlay, color);
                vertex(sink, pose, c, normal, u1, v1, light, overlay, color);
                vertex(sink, pose, d, normal, u1, v0, light, overlay, color);
            }
        }
    }

    private static void vertex(VertexConsumer sink, PoseStack.Pose pose, Vector3f point,
            Vector3f normal, float u, float v, int light, int overlay, int color) {
        sink.addVertex(pose, point.x / 16, point.y / 16, point.z / 16)
                .setColor(color).setUv(u, v).setOverlay(overlay).setLight(light)
                .setNormal(pose, normal.x, normal.y, normal.z);
    }

    private static int index(int row, int col) {
        return row * AROUND + col % AROUND;
    }
}
