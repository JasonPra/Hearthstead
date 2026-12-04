// HEARTHSTEAD_REGRESSION_DEBUG — removal map in README.md under Regression debug world.
package org.azkerashh.hearthstead.debug;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.azkerashh.hearthstead.entity.HearthsteadVillagers;
import org.azkerashh.hearthstead.entity.VillagerFamilyTree;
import org.azkerashh.hearthstead.entity.VillagerGenetics;

@GameTestHolder("hearthstead")
@PrefixGameTestTemplate(false)
public final class VillagerGeneticsGameTests {
    private VillagerGeneticsGameTests() {
    }

    @GameTest(template = "debug_genetics")
    public static void inheritsAndPreservesIndividualTraits(GameTestHelper test) {
        var level = test.getLevel();
        var mother = test.spawn(HearthsteadVillagers.FEMALE.get(), 2, 2, 2);
        var father = test.spawn(HearthsteadVillagers.MALE.get(), 4, 2, 2);
        var child = HearthsteadVillagers.GIRL.get().create(level);
        child.inheritFrom(mother, father);
        var position = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 2, 3)));
        child.moveTo(position.x, position.y, position.z, 0, 0);
        test.assertTrue(level.addFreshEntity(child), "The child must be inserted into the level");

        var tree = VillagerFamilyTree.get(level);
        var genetics = tree.find(child.getUUID()).orElseThrow();
        test.assertValueEqual(genetics.parentOne(), mother.getUUID(), "first parent");
        test.assertValueEqual(genetics.parentTwo(), father.getUUID(), "second parent");
        assertInherited(test, genetics.first(), tree.find(mother.getUUID()).orElseThrow());
        assertInherited(test, genetics.second(), tree.find(father.getUUID()).orElseThrow());

        var saved = child.saveWithoutId(new CompoundTag());
        var restored = HearthsteadVillagers.GIRL.get().create(level);
        restored.load(saved);
        test.assertValueEqual(restored.appearance(), child.appearance(), "saved appearance");
        test.assertValueEqual(restored.region(), child.region(), "saved home region");
        test.assertValueEqual(VillagerGenetics.load(saved.getCompound("Genetics")), genetics, "saved lineage");
        test.succeed();
    }

    @GameTest(template = "debug_genetics")
    public static void temperatureBiasPreservesVariation(GameTestHelper test) {
        int coldSum = 0;
        int hotSum = 0;
        var hotShades = new java.util.HashSet<Integer>();
        var coldShades = new java.util.HashSet<Integer>();
        for (int index = 0; index < 512; index++) {
            UUID individual = new UUID(0x9e3779b97f4a7c15L * index, index);
            int cold = VillagerGenetics.founder(-0.5F, individual).appearance(individual, false).skin();
            int hot = VillagerGenetics.founder(2.0F, individual).appearance(individual, false).skin();
            coldSum += cold;
            hotSum += hot;
            hotShades.add(hot);
            coldShades.add(cold);
        }
        test.assertTrue(hotSum > coldSum, "Hot climates should trend toward darker palettes");
        test.assertValueEqual(hotShades.size(), 6, "warm-climate shade variation");
        test.assertValueEqual(coldShades.size(), 6, "cold-climate shade variation");
        test.succeed();
    }

    private static void assertInherited(GameTestHelper test, VillagerGenetics.Traits child, VillagerGenetics parent) {
        test.assertTrue(child.skin() == parent.first().skin() || child.skin() == parent.second().skin(),
                "Skin allele must come from the parent");
        test.assertTrue(child.eyes() == parent.first().eyes() || child.eyes() == parent.second().eyes(),
                "Eye allele must come from the parent");
        test.assertTrue(child.hair() == parent.first().hair() || child.hair() == parent.second().hair(),
                "Hair allele must come from the parent");
    }
}
