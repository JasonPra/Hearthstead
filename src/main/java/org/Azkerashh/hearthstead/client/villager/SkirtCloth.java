package org.Azkerashh.hearthstead.client.villager;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Intersectionf;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** A closed cloth surface simulated in garment-local model pixels. */
final class SkirtCloth {
    private static final int AROUND = 24;
    private static final int ROWS = 8;
    private static final float STEP = .25F;

    /** The inverse of a posed collider transform, in garment-local pixels. */
    record Collider(Matrix4f intoPartSpace, Vector3f min, Vector3f max, boolean insideSkirt) {
    }

    private final Vector3f[] rest = new Vector3f[ROWS * AROUND];
    private final Vector3f[] positions = new Vector3f[rest.length];
    private final Vector3f[] previous = new Vector3f[rest.length];
    private final Vector3f offset = new Vector3f();
    private final Vector3f rayOrigin = new Vector3f();
    private final Vector3f rayDirection = new Vector3f();
    private final Vector2f rayInterval = new Vector2f();
    private float simulatedAge = Float.NaN;
    private boolean deathDrape;

    SkirtCloth(float waist, float hem, float halfWidth, float halfDepth) {
        for (int row = 0; row < ROWS; row++) {
            float t = row / (float) (ROWS - 1);
            for (int col = 0; col < AROUND; col++) {
                double angle = Math.PI / 4 + col * Math.TAU / AROUND;
                double cos = Math.cos(angle);
                double sin = Math.sin(angle);
                // Put a vertex on each belt corner. Blend into the drape below the pinned ring.
                double square = Math.max(Math.abs(cos), Math.abs(sin));
                float blend = Math.min(1, t * 3);
                float flare = t * t * (3 - 2 * t);
                float x = (float) (cos / square * (1 - blend) + roundedSquare(cos) * blend)
                        * halfWidth * (.88F + .12F * flare);
                float z = (float) (sin / square * (1 - blend) + roundedSquare(sin) * blend)
                        * halfDepth * (.88F + .12F * flare);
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

    void update(float age, Vector3f gravity, Collider[] colliders, boolean dying) {
        if (deathDrape != dying || !Float.isFinite(simulatedAge) || age < simulatedAge || age - simulatedAge > 3) {
            for (int i = 0; i < rest.length; i++) {
                positions[i].set(rest[i]);
                previous[i].set(rest[i]);
            }
            simulatedAge = age - STEP;
            deathDrape = dying;
        }
        while (simulatedAge + STEP <= age) {
            step(gravity, colliders);
            simulatedAge += STEP;
        }
        // A render can present a new pose before the next fixed step, especially on a hit.
        projectCollisions(colliders, true);
    }

    private void step(Vector3f gravity, Collider[] colliders) {
        // Verlet integration gives the hem momentum. The first ring is pinned at the waist.
        for (int i = AROUND; i < positions.length; i++) {
            var point = positions[i];
            offset.set(point).sub(previous[i]).mul(.86F);
            previous[i].set(point);
            point.add(offset).add(gravity);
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
            projectCollisions(colliders, false);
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

    private void projectCollisions(Collider[] colliders, boolean preserveVelocity) {
        for (int i = AROUND; i < positions.length; i++) {
            var point = positions[i];
            if (deathDrape) {
                // Keep each strip in its own radial plane when the skirt lies sideways.
                // Gravity still pulls the fabric along that plane and the limbs shape the drape.
                Vector3f anchor = rest[i];
                float length = (float) Math.hypot(anchor.x, anchor.z);
                float distance = Math.max(.7F * length, (point.x * anchor.x + point.z * anchor.z) / length);
                point.set(anchor.x * distance / length, anchor.y, anchor.z * distance / length);
            }
            float radius = (float) Math.hypot(point.x, point.z);
            if (radius < .001F) {
                point.x = rest[i].x;
                point.z = rest[i].z;
                radius = (float) Math.hypot(point.x, point.z);
            }
            float dx = point.x / radius;
            float dz = point.z / radius;
            // The hem crosses the raised boot cuffs. Give its faces more room between vertices.
            float clearance = deathDrape ? .32F : i / AROUND >= ROWS - 2 ? .22F : .06F;
            float innerLimit = 0;
            float outerLimit = Float.POSITIVE_INFINITY;
            for (var collider : colliders) {
                collider.intoPartSpace().transformPosition(rayOrigin.set(0, point.y, 0));
                collider.intoPartSpace().transformDirection(rayDirection.set(dx, 0, dz));
                if (Intersectionf.intersectRayAab(rayOrigin, rayDirection, collider.min(), collider.max(), rayInterval)) {
                    if (collider.insideSkirt()) {
                        // Legs and torso belong inside the cloth, even after an abrupt pose change.
                        innerLimit = Math.max(innerLimit, rayInterval.y + clearance);
                    } else if (rayInterval.x > 0) {
                        // Hands hang outside the dress. Contact should dent the fabric toward the body.
                        outerLimit = Math.min(outerLimit, rayInterval.x - .025F);
                    }
                }
            }
            float target = Math.max(innerLimit, Math.min(radius, outerLimit));
            float correction = target - radius;
            if (correction != 0) {
                point.add(dx * correction, 0, dz * correction);
                if (preserveVelocity) {
                    previous[i].add(dx * correction, 0, dz * correction);
                }
            }
        }
    }

    float sideAt(float y, float z, float side) {
        if (y < rest[0].y - .5F) {
            return 0;
        }
        rayOrigin.set(0, y, z);
        rayDirection.set(side, 0, 0);
        float farthest = 0;
        for (int row = 0; row < ROWS - 1; row++) {
            for (int col = 0; col < AROUND; col++) {
                var a = positions[index(row, col)];
                var b = positions[index(row + 1, col)];
                var c = positions[index(row + 1, col + 1)];
                var d = positions[index(row, col + 1)];
                farthest = Math.max(farthest, Intersectionf.intersectRayTriangle(rayOrigin, rayDirection, a, b, c, .001F));
                farthest = Math.max(farthest, Intersectionf.intersectRayTriangle(rayOrigin, rayDirection, a, c, d, .001F));
            }
        }
        return farthest;
    }

    void render(PoseStack.Pose pose, VertexConsumer sink, int light, int overlay, int color) {
        var normal = new Vector3f();
        for (int row = 0; row < ROWS - 1; row++) {
            for (int col = 0; col < AROUND; col++) {
                // The mirrored texture coordinate meets itself at the wrap, with no hard UV edge.
                float u0 = clothU(col);
                float u1 = clothU(col + 1);
                boolean hem = row == ROWS - 2;
                float v0 = hem ? 100 / 128F : clothV(row);
                float v1 = hem ? 102 / 128F : clothV(row + 1);
                renderPoint(sink, pose, row, col, normal, u0, v0, light, overlay, color);
                renderPoint(sink, pose, row + 1, col, normal, u0, v1, light, overlay, color);
                renderPoint(sink, pose, row + 1, col + 1, normal, u1, v1, light, overlay, color);
                renderPoint(sink, pose, row, col + 1, normal, u1, v0, light, overlay, color);
            }
        }
    }

    private static float clothU(int col) {
        return (68 + Math.min(col, AROUND - col) * (32F / AROUND)) / 128;
    }

    private static float clothV(int row) {
        // Reverse the four-pixel swatch every two mesh bands. Adjacent bands share
        // their edge UVs and the fabric uses twelve texels from waist to hem.
        int phase = row % 4;
        return (7 + 2 * Math.min(phase, 4 - phase)) / 128F;
    }

    private void renderPoint(VertexConsumer sink, PoseStack.Pose pose, int row, int col,
            Vector3f normal, float u, float v, int light, int overlay, int color) {
        var point = positions[index(row, col)];
        // Average the adjacent surface directions so every quad sharing a vertex shades it identically.
        positions[index(Math.min(row + 1, ROWS - 1), col)]
                .sub(positions[index(Math.max(row - 1, 0), col)], normal)
                .cross(positions[index(row, col + 1)].sub(positions[index(row, col + AROUND - 1)], offset));
        if (normal.lengthSquared() < .0001F) {
            normal.set(rest[index(row, col)].x, 0, rest[index(row, col)].z);
        }
        vertex(sink, pose, point, normal.normalize(), u, v, light, overlay, color);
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
