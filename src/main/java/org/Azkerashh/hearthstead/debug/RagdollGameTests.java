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
import org.Azkerashh.hearthstead.physics.VillagerCorpse;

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
        Vec3 deathOrigin = villager.position();
        test.runAtTickTime(45, () -> {
            Vec3 displacement = villager.position().subtract(deathOrigin);
            test.assertTrue(displacement.dot(towardAttacker) < -.12,
                    "The original entity must move with the corpse away from the hit");
            test.succeed();
        });
    }

    @GameTest(template = "debug_genetics")
    public static void corpseFallsFromPillarOverhang(GameTestHelper test) {
        for (int x = 2; x < 14; x++) {
            for (int z = 2; z < 9; z++) {
                test.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            }
        }
        for (int y = 1; y <= 4; y++) {
            test.setBlock(new BlockPos(3, y, 5), Blocks.BEDROCK);
        }
        test.setBlock(new BlockPos(4, 4, 5), Blocks.BEDROCK);
        Vec3 floor = Vec3.atLowerCornerOf(test.absolutePos(new BlockPos(4, 1, 5)));
        var villager = test.spawn(HearthsteadVillagers.MALE.get(), 4, 5, 5);
        for (boolean female : new boolean[] {false, true}) {
            var rig = new VillagerCorpse(floor.add(.79, 4, .5), 90, 1, false, female,
                    Vec3.ZERO, new Vec3(.48, .03, .018));
            Vec3[] rest = rig.pose();
            for (int tick = 0; tick < 80; tick++) {
                rig.tick(villager);
                Vec3[] pose = rig.pose();
                for (Vec3 point : pose) {
                    test.assertTrue(point.y >= floor.y - .005, "Overhang fall sent a joint through the floor");
                }
                for (int limb = 0; limb < 4; limb++) {
                    int hinge = 7 + 2 * limb;
                    test.assertTrue(Math.abs(pose[limb].distanceTo(pose[hinge])
                                    - rest[limb].distanceTo(rest[hinge])) < .12,
                            "Overhang fall pulled a joint away from the body");
                }
            }
            Vec3[] settled = rig.pose();
            test.assertTrue(settled[5].y < floor.y + .6, "The torso should reach the floor below the overhang");
            test.assertTrue(settled[6].y >= floor.y + .23, "The head should rest above the floor");
            test.assertTrue(settled[12].y >= floor.y + .18 && settled[14].y >= floor.y + .18,
                    "Boot colliders should stay above the floor");
            for (int tick = 0; tick < 15; tick++) {
                rig.tick(villager);
            }
            test.assertTrue(rig.pose()[5].distanceTo(settled[5]) < .06, "The corpse should stop drifting on the floor");
        }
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
        var otherHip = rig.add(new Vec3(-.2, .5, 0), Vec3.ZERO, .1, 4);
        var torso = rig.rigidBody(left, right, root, otherHip);
        rig.limitLimb(torso, 2, hinge, foot, 1);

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
    public static void terrainSupportsTheSpaceBetweenJoints(GameTestHelper test) {
        var rig = new Ragdoll();
        var first = rig.add(new Vec3(-.48, .6, 0), Vec3.ZERO, .07, 1);
        var second = rig.add(new Vec3(.48, .6, 0), Vec3.ZERO, .07, 1);
        rig.connect(first, second);
        rig.coverSegment(first, second, .15);

        // The raised block is under the middle of the segment. Neither joint touches it.
        Ragdoll.Terrain terrain = (position, movement, radius) -> {
            if (Math.abs(position.x) >= .24 + radius) {
                return movement;
            }
            return new Vec3(movement.x, Math.max(movement.y, .25 + radius - position.y), movement.z);
        };
        for (int tick = 0; tick < 45; tick++) {
            rig.tick(terrain);
        }

        test.assertTrue(first.position(1).lerp(second.position(1), .5).y >= .39,
                "Terrain between the joints should support the segment");
        test.assertTrue(Math.abs(first.position(1).distanceTo(second.position(1)) - .96) < .02,
                "Mid-segment contacts should preserve the joint spacing");
        test.succeed();
    }

    @GameTest(template = "debug_genetics")
    public static void bodyAnchorsStayTogetherAndSettleOnFlatGround(GameTestHelper test) {
        var rig = new Ragdoll();
        var hit = new Vec3(.04, 0, -.42);
        var leftShoulder = rig.add(new Vec3(.29, 1.42, 0), hit, .15, 2);
        var rightShoulder = rig.add(new Vec3(-.29, 1.42, 0), hit, .15, 2);
        var leftHip = rig.add(new Vec3(.12, .79, 0), hit.scale(.55), .14, 2);
        var rightHip = rig.add(new Vec3(-.12, .79, 0), hit.scale(.55), .14, 2);
        var neck = rig.add(new Vec3(0, 1.51, 0), hit, .09, 2);
        var chest = rig.add(new Vec3(0, 1.11, 0), hit, .15, 2);
        var torso = rig.rigidBody(leftShoulder, rightShoulder, leftHip, rightHip, neck, chest);
        var skull = rig.add(new Vec3(0, 1.76, 0), hit, .24, 1.6);
        rig.connect(neck, skull);
        rig.limitNeck(torso, 4, skull);
        var knees = new Ragdoll.Particle[2];
        var boots = new Ragdoll.Particle[2];
        for (int index = 0; index < 2; index++) {
            double x = index == 0 ? .12 : -.12;
            knees[index] = rig.add(new Vec3(x, .42, .015), hit.scale(.30), .14, 1);
            boots[index] = rig.add(new Vec3(x, .18, 0), hit.scale(.12), .155, .75);
            rig.connect(index == 0 ? leftHip : rightHip, knees[index]);
            rig.connect(knees[index], boots[index]);
            rig.limitLimb(torso, index + 2, knees[index], boots[index], 1);
        }

        Ragdoll.Terrain floor = (position, movement, radius) ->
                new Vec3(movement.x, Math.max(movement.y, Math.min(0, radius - position.y)), movement.z);
        double shoulderToHip = leftShoulder.position(1).distanceTo(leftHip.position(1));
        for (int tick = 0; tick < 150; tick++) {
            rig.tick(floor);
            for (float partial : new float[] {0, .5F, 1}) {
                Vec3[] anchors = torso.pose(partial);
                test.assertTrue(Math.abs(anchors[0].distanceTo(anchors[2]) - shoulderToHip) < .0001,
                        "Interpolated hip anchors must keep their exact distance from the shoulder");
                test.assertTrue(Math.abs(anchors[2].distanceTo(anchors[3]) - .24) < .0001,
                        "Interpolated hip anchors must preserve pelvis width");
            }
        }
        test.assertTrue(skull.position(1).y < .43, "The head must come down onto the floor");
        for (var boot : boots) {
            test.assertTrue(boot.position(1).y < .33, "The feet must come down onto the floor");
        }
        test.assertTrue(boots[0].position(1).distanceTo(boots[1].position(1)) < .66,
                "A frontal fall should leave the legs within a natural spread");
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
