// HEARTHSTEAD_REGRESSION_DEBUG — removal map in README.md under Regression debug world.
package org.Azkerashh.hearthstead.debug;

import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
