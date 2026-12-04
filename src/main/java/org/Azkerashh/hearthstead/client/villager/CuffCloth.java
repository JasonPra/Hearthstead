package org.Azkerashh.hearthstead.client.villager;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** A sewn wrist cuff with an attached upper ring and a contact-deformed lower edge. */
final class CuffCloth {
    private static final int POINTS = 8;
    private static final int RINGS = 3;
    private final Vector3f[][] rings = new Vector3f[RINGS][POINTS];
    private final Vector3f edge = new Vector3f();
    private final Vector3f normal = new Vector3f();

    CuffCloth() {
        for (var ring : rings) {
            for (int col = 0; col < POINTS; col++) {
                ring[col] = new Vector3f();
            }
        }
    }

    void render(PoseStack.Pose pose, VertexConsumer sink, Matrix4f armToBody, boolean left,
            boolean female, SkirtCloth skirt, int light, int overlay, int color) {
        float armWidth = female ? 3F : 4F;
        float center = left ? armWidth / 2 - 1 : 1 - armWidth / 2;
        float width = armWidth / 2 + .45F;
        float side = left ? 1F : -1F;
        float hipWidth = female ? 4.05F : 4.55F;
        for (int row = 0; row < RINGS; row++) {
            for (int col = 0; col < POINTS; col++) {
                // Halfway points keep the cloth from cutting diagonally across a hip corner.
                float x = switch (col) {
                    case 0, 6, 7 -> 1;
                    case 2, 3, 4 -> -1;
                    default -> 0;
                };
                float z = switch (col) {
                    case 0, 1, 2 -> 1;
                    case 4, 5, 6 -> -1;
                    default -> 0;
                };
                var point = armToBody.transformPosition(rings[row][col].set(center + x * width,
                        4.5F + row * .9F, z * 2.5F).div(16)).mul(16);
                if (row > 0 && point.y > 5 && point.y < 13.5F && side * point.x < 5.5F) {
                    boolean atBelt = point.y >= 9 && point.y <= 10.3F;
                    float torsoWidth = female && point.y >= 9.95F ? 3.5F : hipWidth - .2F;
                    float boundary = Math.abs(point.z) <= (atBelt ? 2.72F : 2.5F) && point.y <= 12
                            ? (atBelt ? hipWidth : torsoWidth) : 0F;
                    if (skirt != null) {
                        boundary = Math.max(boundary, skirt.sideAt(point.y, point.z, side));
                    }
                    if (boundary > 0) {
                        point.x = side * Math.max(side * point.x, boundary + .1F);
                    }
                }
            }
        }
        for (int row = 0; row < RINGS - 1; row++) {
            for (int col = 0; col < POINTS; col++) {
                int next = (col + 1) % POINTS;
                var a = rings[row][col];
                var b = rings[row + 1][col];
                var c = rings[row + 1][next];
                var d = rings[row][next];
                b.sub(a, normal).cross(d.sub(a, edge));
                if (normal.lengthSquared() < .00001F) {
                    continue;
                }
                normal.normalize();
                // Continue sampling the existing cuff fabric from the adult outfit atlas.
                float u0 = (101 + col * 1.05F) / 128;
                float u1 = u0 + 1.05F / 128;
                float v0 = (5F + row * .9F) / 128;
                float v1 = v0 + .9F / 128;
                vertex(sink, pose, a, u0, v0, light, overlay, color);
                vertex(sink, pose, b, u0, v1, light, overlay, color);
                vertex(sink, pose, c, u1, v1, light, overlay, color);
                vertex(sink, pose, d, u1, v0, light, overlay, color);
            }
        }
        renderLip(pose, sink, armToBody, center, 0, light, overlay, color);
        renderLip(pose, sink, armToBody, center, RINGS - 1, light, overlay, color);
    }

    private void renderLip(PoseStack.Pose pose, VertexConsumer sink, Matrix4f armToBody,
            float center, int row, int light, int overlay, int color) {
        var midpoint = armToBody.transformPosition(new Vector3f(center / 16, (4.5F + row * .9F) / 16, 0)).mul(16);
        var inner = new Vector3f();
        armToBody.transformDirection(normal.set(0, row == 0 ? -1 : 1, 0)).normalize();
        for (int col = 0; col < POINTS; col++) {
            int next = (col + (row == 0 ? 1 : POINTS - 1)) % POINTS;
            var a = rings[row][col];
            var b = rings[row][next];
            vertex(sink, pose, a, 101F / 128, 5F / 128, light, overlay, color);
            vertex(sink, pose, b, 102F / 128, 5F / 128, light, overlay, color);
            vertex(sink, pose, inner.set(b).lerp(midpoint, .42F), 102F / 128, 6F / 128, light, overlay, color);
            vertex(sink, pose, inner.set(a).lerp(midpoint, .42F), 101F / 128, 6F / 128, light, overlay, color);
        }
    }

    private void vertex(VertexConsumer sink, PoseStack.Pose pose, Vector3f point, float u, float v,
            int light, int overlay, int color) {
        sink.addVertex(pose, point.x / 16, point.y / 16, point.z / 16)
                .setColor(color).setUv(u, v).setOverlay(overlay).setLight(light)
                .setNormal(pose, normal.x, normal.y, normal.z);
    }
}
