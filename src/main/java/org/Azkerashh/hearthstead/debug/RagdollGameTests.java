// HEARTHSTEAD_REGRESSION_DEBUG — removal map in README.md under Regression debug world.
package org.Azkerashh.hearthstead.debug;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.Azkerashh.hearthstead.entity.HearthsteadVillagers;
import org.Azkerashh.hearthstead.physics.Ragdoll;

@GameTestHolder("hearthstead")
@PrefixGameTestTemplate(false)
public final class RagdollGameTests {
    private RagdollGameTests() {
    }

    @GameTest(template = "debug_genetics")
    public static void livingVillagersFallWithoutAi(GameTestHelper test) {
        test.setBlock(new BlockPos(2, 1, 2), Blocks.STONE);
        var villager = test.spawn(HearthsteadVillagers.MALE.get(), 2, 4, 2);
        double floor = test.absolutePos(new BlockPos(2, 2, 2)).getY();
        test.runAtTickTime(20, () -> {
            test.assertTrue(villager.isAlive() && villager.isNoAi(), "Gravity should work without enabling AI");
            test.assertTrue(villager.onGround() && Math.abs(villager.getY() - floor) < .02,
                    "The living villager should fall and land on the block");
            test.succeed();
        });
    }

    @GameTest(template = "debug_genetics", timeoutTicks = 620)
    public static void corpseStaysForThirtySeconds(GameTestHelper test) {
        var villager = test.spawn(HearthsteadVillagers.FEMALE.get(), 2, 2, 2);
        villager.hurt(test.getLevel().damageSources().generic(), 100);
        long deathTime = test.getLevel().getGameTime();
        test.runAtTickTime(598, () -> test.assertTrue(villager.isDeadOrDying() && !villager.isRemoved(),
                "The corpse should remain just before the thirty-second deadline"));
        test.runAtTickTime(601, () -> {
            test.assertTrue(villager.isRemoved(), "The corpse should despawn after thirty seconds (world ticks: "
                    + (test.getLevel().getGameTime() - deathTime) + ", entity death ticks: " + villager.deathTime + ")");
            test.succeed();
        });
    }

    @GameTest(template = "debug_genetics")
    public static void lethalHitPreservesMomentumAndImpactDirection(GameTestHelper test) {
        var villager = test.spawn(HearthsteadVillagers.MALE.get(), 2, 2, 2);
        var attacker = test.spawn(EntityType.ZOMBIE, 2, 2, 3);
        Vec3 incoming = new Vec3(.15, -.1, .05);
        villager.setDeltaMovement(incoming);
        test.assertTrue(villager.hurt(test.getLevel().damageSources().mobAttack(attacker), 100),
                "The lethal hit should be accepted");
        test.assertTrue(villager.isDeadOrDying(), "The hit should kill the villager");
        test.assertTrue(villager.deathMomentum().distanceTo(incoming) < .001,
                "The death pose should inherit motion from before the hit");
        Vec3 towardAttacker = attacker.position().subtract(villager.position()).multiply(1, 0, 1).normalize();
        test.assertTrue(villager.deathImpulse().dot(towardAttacker) < -.15,
                "The death impulse should point away from the attacker");
        test.succeed();
    }

    @GameTest(template = "debug_genetics")
    public static void kneesStayOnTheirOwnSide(GameTestHelper test) {
        var rig = new Ragdoll();
        var left = rig.add(new Vec3(.3, 1, 0), Vec3.ZERO, .1, 5);
        var right = rig.add(new Vec3(-.3, 1, 0), Vec3.ZERO, .1, 5);
        var root = rig.add(new Vec3(.2, .5, 0), Vec3.ZERO, .1, 4);
        var hinge = rig.add(new Vec3(.2, 0, -.02), Vec3.ZERO, .1, 1);
        var foot = rig.add(new Vec3(.2, -.5, 0), new Vec3(-.35, 0, -.30), .1, 1);
        rig.connect(left, right);
        rig.connect(left, root);
        rig.connect(right, root);
        rig.connect(root, hinge);
        rig.connect(hinge, foot);
        rig.limitLimb(left, right, root, hinge, foot, true, false, 1);

        for (int tick = 0; tick < 8; tick++) {
            rig.tick((position, movement, radius) -> movement);
            Vec3 side = left.position(1).subtract(right.position(1)).normalize();
            Vec3 thigh = hinge.position(1).subtract(root.position(1)).normalize();
            Vec3 shin = foot.position(1).subtract(hinge.position(1)).normalize();
            test.assertTrue(foot.position(1).subtract(root.position(1)).dot(side) >= -.055,
                    "The left foot should stay out of the right leg's space");
            test.assertTrue(shin.dot(side.cross(thigh).normalize()) >= -.075,
                    "The knee should resist bending backward");
        }
        test.succeed();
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
