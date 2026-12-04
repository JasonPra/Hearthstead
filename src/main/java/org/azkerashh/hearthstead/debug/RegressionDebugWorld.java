// HEARTHSTEAD_REGRESSION_DEBUG — removal map in README.md under Regression debug world.
package org.azkerashh.hearthstead.debug;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.azkerashh.hearthstead.Hearthstead;
import org.azkerashh.hearthstead.entity.HearthsteadVillager;
import org.azkerashh.hearthstead.entity.HearthsteadVillagers;

/** Builds the inspection fixtures once, when the dedicated debug preset creates world spawn. */
@EventBusSubscriber(modid = Hearthstead.MODID)
public final class RegressionDebugWorld {
    private static final String DEBUG_NAMESPACE = "hearthstead_debug";
    private static final ResourceKey<Biome> DEBUG_BIOME =
            ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(DEBUG_NAMESPACE, "regression"));

    private RegressionDebugWorld() {
    }

    @SubscribeEvent
    public static void createSpawn(LevelEvent.CreateSpawnPosition event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !isDebugWorld(level)) {
            return;
        }

        int floorY = level.getMinBuildHeight();
        var father = createVillager(level, HearthsteadVillagers.MALE.get());
        var mother = createVillager(level, HearthsteadVillagers.FEMALE.get());
        placeVillagerCage(level, new BlockPos(5, floorY, 5), father);
        placeVillagerCage(level, new BlockPos(9, floorY, 5), mother);
        var boy = createVillager(level, HearthsteadVillagers.BOY.get());
        var girl = createVillager(level, HearthsteadVillagers.GIRL.get());
        boy.inheritFrom(mother, father);
        girl.inheritFrom(mother, father);
        placeVillagerCage(level, new BlockPos(1, floorY, 5), boy);
        placeVillagerCage(level, new BlockPos(13, floorY, 5), girl);
        level.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0, level.getServer());
        event.getSettings().setGameType(GameType.CREATIVE);
        event.getSettings().setSpawn(new BlockPos(7, floorY + 1, -2), 0.0F);
        event.setCanceled(true);
    }

    // HEARTHSTEAD_REGRESSION_DEBUG — VillageDesignPlots uses the same world guard.
    static boolean isDebugWorld(ServerLevel level) {
        return level.dimension().equals(Level.OVERWORLD)
                && level.getChunkSource().getGenerator() instanceof FlatLevelSource flat
                && flat.settings().getBiome().is(DEBUG_BIOME);
    }

    private static HearthsteadVillager createVillager(ServerLevel level, EntityType<HearthsteadVillager> type) {
        HearthsteadVillager villager = type.create(level);
        if (villager == null) {
            throw new IllegalStateException("Unable to create debug villager for " + type);
        }
        return villager;
    }

    private static void placeVillagerCage(ServerLevel level, BlockPos floor, HearthsteadVillager villager) {
        // Each cage has a 1×1 interior with two blocks of headroom and a complete barrier roof.
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlockAndUpdate(floor.offset(dx, 0, dz), Blocks.BEDROCK.defaultBlockState());
                level.setBlockAndUpdate(floor.offset(dx, 3, dz), Blocks.BARRIER.defaultBlockState());
                if (dx != 0 || dz != 0) {
                    level.setBlockAndUpdate(floor.offset(dx, 1, dz), Blocks.BARRIER.defaultBlockState());
                    level.setBlockAndUpdate(floor.offset(dx, 2, dz), Blocks.BARRIER.defaultBlockState());
                }
            }
        }

        villager.moveTo(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 180.0F, 0.0F);
        villager.setYHeadRot(180.0F);
        villager.setYBodyRot(180.0F);
        if (!level.addFreshEntity(villager)) {
            throw new IllegalStateException("Unable to place debug villager for " + villager.getType());
        }
    }
}
