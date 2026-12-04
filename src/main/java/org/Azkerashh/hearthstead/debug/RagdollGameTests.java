// HEARTHSTEAD_REGRESSION_DEBUG — removal map in README.md under Regression debug world.
package org.Azkerashh.hearthstead.debug;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.Azkerashh.hearthstead.physics.Ragdoll;

@GameTestHolder("hearthstead")
@PrefixGameTestTemplate(false)
public final class RagdollGameTests {
    private RagdollGameTests() {
    }

    @GameTest(template = "debug_genetics")
    public static void ragdollBendsAndStopsAtTerrain(GameTestHelper test) {
        for (int x = 1; x <= 4; x++) {
            test.setBlock(new BlockPos(x, 1, 2), Blocks.STONE);
        }
        for (int y = 2; y <= 4; y++) {
            test.setBlock(new BlockPos(4, y, 2), Blocks.STONE);
        }
        Vec3 corner = Vec3.atLowerCornerOf(test.absolutePos(new BlockPos(3, 2, 2)));
        double radius = .10;
        var rig = new Ragdoll();
        var shoulder = rig.add(corner.add(.32, 1.35, .5), new Vec3(.30, 0, 0), radius, 2);
        var elbow = rig.add(corner.add(.32, .90, .5), new Vec3(.20, 0, 0), radius, 1);
        var hand = rig.add(corner.add(.32, .45, .5), Vec3.ZERO, radius, 1);
        rig.connect(shoulder, elbow);
        rig.connect(elbow, hand);
        rig.limitFold(shoulder, elbow, hand);
        Ragdoll.Terrain terrain = (position, movement, extent) -> Entity.collideBoundingBox(null, movement,
                AABB.ofSize(position, 2 * extent, 2 * extent, 2 * extent), test.getLevel(), List.of());

        boolean bent = false;
        for (int tick = 0; tick < 20; tick++) {
            rig.tick(terrain);
            var upper = shoulder.position(1);
            var hinge = elbow.position(1);
            var lower = hand.position(1);
            for (var point : List.of(upper, hinge, lower)) {
                test.assertTrue(point.y >= corner.y + radius - .001, "A particle passed through the floor");
                test.assertTrue(point.x <= corner.x + 1 - radius + .001, "A particle passed through the wall");
            }
            test.assertTrue(Math.abs(upper.distanceTo(hinge) - .45) < .09, "The upper limb stretched");
            test.assertTrue(Math.abs(hinge.distanceTo(lower) - .45) < .09, "The lower limb stretched");
            bent |= upper.distanceTo(lower) < .85;
        }
        test.assertTrue(bent, "Uneven contacts should bend the elbow");
        test.assertTrue(shoulder.position(1).y < corner.y + 1.0, "Gravity should lower the upper limb");
        test.succeed();
    }
}
