package org.Azkerashh.hollowhold.worldgen;

import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

/** Checks the terrain around a proposed village center without loading chunks. */
public final class VillageTerrain {
    private static final int SAMPLE_DISTANCE = 16;
    private static final int MAX_STEP = 7;
    private static final int MAX_NEARBY_RELIEF = 12;
    private static final int MAX_LAYOUT_RELIEF = 24;
    static final int MAX_FOUNDATION_DEPTH = 12;
    static final int NO_DRY_GROUND = Integer.MIN_VALUE;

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

    public static boolean supportsLayout(Structure.GenerationContext context, List<StructurePiece> pieces) {
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;

        // Sample occupied ground rather than the entire rectangle around the village.
        for (StructurePiece piece : pieces) {
            var bounds = piece.getBoundingBox();
            int x = bounds.minX() + (bounds.maxX() - bounds.minX()) / 2;
            int z = bounds.minZ() + (bounds.maxZ() - bounds.minZ()) / 2;
            int ground = context.chunkGenerator().getBaseHeight(
                    x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
            lowest = Math.min(lowest, ground);
            highest = Math.max(highest, ground);
            if (highest - lowest > MAX_LAYOUT_RELIEF) {
                return false;
            }
        }
        return true;
    }

    static boolean supportsFarm(BoundingBox bounds, ToIntFunction<BlockPos> ground) {
        // Probe every other column, including both outer edges of the one-block buffer.
        int maxX = bounds.maxX() + 1;
        int maxZ = bounds.maxZ() + 1;
        for (int x = bounds.minX() - 1; ; x = Math.min(x + 2, maxX)) {
            for (int z = bounds.minZ() - 1; ; z = Math.min(z + 2, maxZ)) {
                if (ground.applyAsInt(new BlockPos(x, 0, z)) < bounds.minY()) {
                    return false;
                }
                if (z == maxZ) {
                    break;
                }
            }
            if (x == maxX) {
                break;
            }
        }
        return true;
    }

    static FoundationSite inspectFoundation(BoundingBox box, ToIntFunction<BlockPos> ground) {
        int[] xs = {box.minX(), box.getCenter().getX(), box.maxX()};
        int[] zs = {box.minZ(), box.getCenter().getZ(), box.maxZ()};
        var low = new boolean[3][3];
        int gaps = 0;
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                int height = ground.applyAsInt(new BlockPos(xs[x], 0, zs[z]));
                if (height == VillageTerrain.NO_DRY_GROUND || height < box.minY() - MAX_FOUNDATION_DEPTH) {
                    return FoundationSite.CROSSING;
                }
                if (height < box.minY()) {
                    low[x][z] = true;
                    gaps++;
                }
            }
        }
        // A low strip open on both sides, between two higher banks, is a ravine.
        if ((low[1][0] && low[1][1] && low[1][2] && !low[0][1] && !low[2][1])
                || (low[0][1] && low[1][1] && low[2][1] && !low[1][0] && !low[1][2])) {
            return FoundationSite.CROSSING;
        }
        if (gaps == 0 || gaps >= 5) {
            return FoundationSite.BUILD;
        }
        return FoundationSite.HOLE;
    }

    static int dryGroundHeight(Structure.GenerationContext context, int x, int z) {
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
    enum FoundationSite {
        BUILD,
        HOLE,
        CROSSING
    }
}
