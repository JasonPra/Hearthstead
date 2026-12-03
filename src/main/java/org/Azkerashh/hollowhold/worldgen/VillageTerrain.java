package org.Azkerashh.hollowhold.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;

/** Checks the terrain around a proposed village center without loading chunks. */
public final class VillageTerrain {
    private static final int SAMPLE_DISTANCE = 16;
    private static final int MAX_STEP = 7;
    private static final int MAX_NEARBY_RELIEF = 12;
    private static final int NO_DRY_GROUND = Integer.MIN_VALUE;

    private VillageTerrain() {
    }

    public static boolean supportsVillage(Structure.GenerationContext context, BlockPos center) {
        int x = center.getX();
        int z = center.getZ();
        int centerHeight = dryGroundHeight(context, x, z);
        if (centerHeight == NO_DRY_GROUND) {
            return false;
        }

        // Allow shoreline and gentle hills, but keep the center clear of nearby cliffs.
        int usableDirections = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            int dx = direction.getStepX() * SAMPLE_DISTANCE;
            int dz = direction.getStepZ() * SAMPLE_DISTANCE;
            int nearHeight = dryGroundHeight(context, x + dx, z + dz);
            if (nearHeight == NO_DRY_GROUND) {
                continue;
            }

            int nearStep = Math.abs(nearHeight - centerHeight);
            if (nearStep > MAX_NEARBY_RELIEF) {
                return false;
            }
            if (nearStep > MAX_STEP) {
                continue;
            }

            // Check beyond the town square so a small terrace cannot qualify on its own.
            int farHeight = dryGroundHeight(context, x + 2 * dx, z + 2 * dz);
            if (farHeight != NO_DRY_GROUND && Math.abs(farHeight - nearHeight) <= MAX_STEP) {
                usableDirections++;
            }
        }
        return usableDirections >= 2;
    }

    private static int dryGroundHeight(Structure.GenerationContext context, int x, int z) {
        var generator = context.chunkGenerator();
        int surface = generator.getBaseHeight(
                x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
        if (surface <= context.heightAccessor().getMinBuildHeight()) {
            return NO_DRY_GROUND;
        }

        // Water raises the world surface above the solid floor, including in inland lakes.
        int floor = generator.getBaseHeight(
                x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
        return floor == surface ? surface : NO_DRY_GROUND;
    }
}
