// HEARTHSTEAD_REGRESSION_DEBUG — removal map in README.md under Regression debug world.
package org.Azkerashh.hearthstead.debug;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.Azkerashh.hearthstead.entity.HearthsteadVillagers;
import org.Azkerashh.hearthstead.entity.VillagerEpicFightPatch;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.damagesource.StunType;

@GameTestHolder("hearthstead")
@PrefixGameTestTemplate(false)
public final class VillagerEpicFightGameTests {
    private VillagerEpicFightGameTests() {
    }

    @GameTest(template = "debug_genetics")
    public static void lethalHitFromBehindSelectsForwardFall(GameTestHelper test) {
        var behind = test.spawn(EntityType.ZOMBIE, 2, 2, 1);
        var inFront = test.spawn(EntityType.ZOMBIE, 5, 2, 3);
        var rearHit = test.spawn(HearthsteadVillagers.FEMALE.get(), 2, 2, 2);
        var frontHit = test.spawn(HearthsteadVillagers.MALE.get(), 5, 2, 2);
        rearHit.yBodyRot = frontHit.yBodyRot = 0;
        rearHit.hurt(test.getLevel().damageSources().mobAttack(behind), 100);
        frontHit.hurt(test.getLevel().damageSources().mobAttack(inFront), 100);
        test.assertTrue(rearHit.isDeadOrDying() && rearHit.fallsForwardOnDeath(),
                "An adult hit from behind should fall forward");
        test.assertTrue(frontHit.isDeadOrDying() && !frontHit.fallsForwardOnDeath(),
                "An adult hit from the front should fall backward");
        test.succeed();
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
    public static void adultAndChildDeathUseTheirOwnLifetimes(GameTestHelper test) {
        var adult = test.spawn(HearthsteadVillagers.FEMALE.get(), 2, 2, 2);
        var child = test.spawn(HearthsteadVillagers.GIRL.get(), 4, 2, 2);
        adult.hurt(test.getLevel().damageSources().generic(), 100);
        child.hurt(test.getLevel().damageSources().generic(), 100);
        test.runAtTickTime(25, () -> {
            test.assertTrue(child.isRemoved(), "The child should use vanilla death timing");
            test.assertTrue(adult.isDeadOrDying() && !adult.isRemoved(), "The adult should remain after the animation");
        });
        test.runAtTickTime(598, () -> test.assertTrue(!adult.isRemoved(),
                "The adult should remain until its thirty-second timer expires"));
        test.runAtTickTime(601, () -> {
            test.assertTrue(adult.isRemoved(), "The adult should despawn when its timer expires");
            test.succeed();
        });
    }

    @GameTest(template = "debug_genetics")
    public static void villagersPlayEpicFightHitReactions(GameTestHelper test) {
        var types = List.of(HearthsteadVillagers.MALE, HearthsteadVillagers.FEMALE,
                HearthsteadVillagers.BOY, HearthsteadVillagers.GIRL);
        for (int index = 0; index < types.size(); index++) {
            var villager = test.spawn(types.get(index).get(), 1 + index, 2, 2);
            var patch = EpicFightCapabilities.getEntityPatch(villager, VillagerEpicFightPatch.class);
            test.assertTrue(patch != null && patch.getArmature() != null && patch.getAnimator() != null,
                    "Villager needs an initialized Epic Fight patch and biped armature");
            test.assertTrue(villager.isNoAi(), "Epic Fight must preserve the villager's no-AI setting");
            test.assertTrue(patch.applyStun(StunType.SHORT, 0.25F), "Villager must accept Epic Fight hit reactions");
            test.assertTrue(patch.getAnimator().getPlayer(Animations.BIPED_HIT_SHORT).isPresent(),
                    "Villager must begin playing Epic Fight's short hit animation");
        }
        test.succeed();
    }
}
