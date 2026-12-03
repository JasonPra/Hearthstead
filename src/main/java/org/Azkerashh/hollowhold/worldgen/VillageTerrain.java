package org.Azkerashh.hollowhold.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;

/** Checks the terrain around a proposed village center without loading chunks. */
public final class VillageTerrain {
    private static final int SAMPLE_DISTANCE = 16;

    private VillageTerrain() {
    }

    public static boolean supportsVillage(Structure.GenerationContext context, BlockPos center) {
        int x = center.getX();
        int z = center.getZ();
        if (!isDryLand(context, x, z)) {
            return false;
        }

        // Require room to grow in at least two directions. The other sides can be shoreline.
        int dryDirections = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (isDryLand(context, x + direction.getStepX() * SAMPLE_DISTANCE,
                    z + direction.getStepZ() * SAMPLE_DISTANCE)) {
                dryDirections++;
                if (dryDirections == 2) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isDryLand(Structure.GenerationContext context, int x, int z) {
        var generator = context.chunkGenerator();
        int surface = generator.getBaseHeight(
                x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
        if (surface <= context.heightAccessor().getMinBuildHeight()) {
            return false;
        }

        // Water raises the world surface above the solid floor, including in inland lakes.
        int floor = generator.getBaseHeight(
                x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
        return floor == surface;
    }
}
