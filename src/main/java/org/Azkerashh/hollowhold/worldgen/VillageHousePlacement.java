package org.Azkerashh.hollowhold.worldgen;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** Keeps an entrance aligned with its original street when a house needs to move. */
final class VillageHousePlacement {
    private static final int MAX_SHIFT = 12;

    private VillageHousePlacement() {
    }

    static boolean moveOffCrossing(PoolElementStructurePiece house, List<StructurePiece> occupied,
            StructureTemplate template, StructurePlaceSettings settings, ToIntFunction<BlockPos> ground,
            Map<BlockPos, VillageStairs.Step> connectors) {
        if (house.getJunctions().size() != 1) {
            return false;
        }
        JigsawJunction junction = house.getJunctions().getFirst();
        BlockPos street = new BlockPos(junction.getSourceX(), 0, junction.getSourceZ());
        for (var connector : template.filterBlocks(house.getPosition(), settings, Blocks.JIGSAW)) {
            Direction facing = JigsawBlock.getFrontFacing(connector.state());
            if (!facing.getAxis().isHorizontal() || !connector.pos().relative(facing).atY(0).equals(street)) {
                continue;
            }

            Direction away = facing.getOpposite();
            int streetHeight = ground.applyAsInt(street);
            if (streetHeight == VillageTerrain.NO_DRY_GROUND
                    || Math.abs(streetHeight - junction.getSourceGroundY()) > 1) {
                return false;
            }
            for (int distance = 4; distance <= MAX_SHIFT; distance += 4) {
                int dx = away.getStepX() * distance;
                int dz = away.getStepZ() * distance;
                var moved = house.getBoundingBox().moved(dx, 0, dz);
                if (occupied.stream().anyMatch(piece -> piece != house && piece.getBoundingBox().intersects(moved))
                        || VillageTerrain.inspectFoundation(moved, ground) != VillageTerrain.FoundationSite.BUILD) {
                    continue;
                }

                // Keep the shifted door reachable from the same street, including a short crossing.
                BlockPos entrance = street.relative(away, distance);
                int entranceHeight = ground.applyAsInt(entrance);
                if (entranceHeight == VillageTerrain.NO_DRY_GROUND
                        || Math.abs(entranceHeight - junction.getSourceGroundY()) > 1) {
                    continue;
                }
                var route = new HashMap<BlockPos, BlockPos>();
                route.put(street, street);
                for (int offset = 1; offset <= distance; offset++) {
                    BlockPos column = street.relative(away, offset);
                    if (occupied.stream().anyMatch(piece ->
                            piece != house && piece.getBoundingBox().isInside(column.atY(streetHeight)))) {
                        break;
                    }
                    route.put(column, column.relative(facing));
                }

                var extension = new LinkedHashMap<BlockPos, VillageStairs.Step>();
                var profile = new HashMap<BlockPos, Integer>();
                if (!route.containsKey(entrance)
                        || !VillageLayout.traceSteps(entrance, route, ground, profile, extension)) {
                    continue;
                }
                for (int offset = 1; offset <= distance; offset++) {
                    BlockPos column = street.relative(away, offset);
                    int roadY = profile.get(column) - 1;
                    extension.putIfAbsent(column.atY(roadY), VillageStairs.Step.connector(roadY));
                }
                extension.forEach(connectors::putIfAbsent);
                house.move(dx, 0, dz);
                house.getJunctions().set(0, new JigsawJunction(junction.getSourceX() + dx,
                        junction.getSourceGroundY(), junction.getSourceZ() + dz, junction.getDeltaY(),
                        junction.getDestProjection()));
                return true;
            }
        }
        return false;
    }
}
