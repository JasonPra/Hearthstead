package org.Azkerashh.hearthstead.client.villager;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Intersectionf;
import org.joml.Vector3f;

/** Visual contact between the posed belt and a relaxed villager's hands. */
final class BeltClearance {
    private static final float MAX_OUTWARD_ROLL = .22F;

    private BeltClearance() {
    }

    static void apply(ModelPart body, ModelPart leftArm, ModelPart rightArm,
            boolean dress, boolean clearLeft, boolean clearRight) {
        float armWidth = dress ? 3F : 4F;
        var belt = Box.posed(body, 0, 9.65F, 0, dress ? 4.17F : 4.67F, .77F, 2.77F);
        if (clearLeft) {
            clearHand(belt, leftArm, armWidth / 2 - 1, armWidth, -1);
        }
        if (clearRight) {
            clearHand(belt, rightArm, 1 - armWidth / 2, armWidth, 1);
        }
    }

    private static void clearHand(Box belt, ModelPart arm, float centerX, float width, int side) {
        if (!handIntersects(belt, arm, centerX, width)) {
            return;
        }
        // Find the smallest extra roll that clears the belt without moving the shoulder.
        float original = arm.zRot;
        float close = 0;
        float clear = MAX_OUTWARD_ROLL;
        arm.zRot = original + side * clear;
        if (handIntersects(belt, arm, centerX, width)) {
            return;
        }
        for (int pass = 0; pass < 7; pass++) {
            float middle = (close + clear) * .5F;
            arm.zRot = original + side * middle;
            if (handIntersects(belt, arm, centerX, width)) {
                close = middle;
            } else {
                clear = middle;
            }
        }
        arm.zRot = original + side * clear;
    }

    private static boolean handIntersects(Box belt, ModelPart arm, float centerX, float width) {
        var pose = new PoseStack();
        arm.translateAndRotate(pose);
        var forearm = arm.getChild("lower");
        forearm.translateAndRotate(pose);
        var hand = Box.posed(pose, centerX, 8.15F - forearm.y, 0, width / 2, 1.85F, 2);
        return Intersectionf.testObOb(belt.center, belt.xAxis, belt.yAxis, belt.zAxis, belt.halfSize,
                hand.center, hand.xAxis, hand.yAxis, hand.zAxis, hand.halfSize);
    }

    private record Box(Vector3f center, Vector3f xAxis, Vector3f yAxis, Vector3f zAxis, Vector3f halfSize) {
        private static Box posed(ModelPart part, float x, float y, float z, float halfX, float halfY, float halfZ) {
            var stack = new PoseStack();
            part.translateAndRotate(stack);
            return posed(stack, x, y, z, halfX, halfY, halfZ);
        }

        private static Box posed(PoseStack stack, float x, float y, float z, float halfX, float halfY, float halfZ) {
            var transform = stack.last().pose();
            var center = transform.transformPosition(new Vector3f(x / 16, y / 16, z / 16)).mul(16);
            var xAxis = transform.transformDirection(new Vector3f(1, 0, 0));
            var yAxis = transform.transformDirection(new Vector3f(0, 1, 0));
            var zAxis = transform.transformDirection(new Vector3f(0, 0, 1));
            var halfSize = new Vector3f(halfX * xAxis.length(), halfY * yAxis.length(), halfZ * zAxis.length());
            return new Box(center, xAxis.normalize(), yAxis.normalize(), zAxis.normalize(), halfSize);
        }
    }
}
