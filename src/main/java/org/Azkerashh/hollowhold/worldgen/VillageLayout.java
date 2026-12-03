package org.Azkerashh.hollowhold.worldgen;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import org.Azkerashh.hollowhold.mixin.VillageTemplateAccess;

/** Plans connections and screens farm plots before any village blocks are placed. */
public final class VillageLayout {
    private static final int MAX_ROAD_SAMPLES = 128;
    private VillageLayout() {
    }

    public static void addPieces(Structure.GenerationContext context, List<StructurePiece> pieces,
            StructurePiecesBuilder builder) {
        var accepted = new ArrayList<StructurePiece>();
        var buildings = new ArrayList<PoolElementStructurePiece>();
        var farms = new LinkedHashMap<PoolElementStructurePiece, List<BlockPos>>();
        var roads = new LinkedHashSet<BlockPos>();
        var heights = new HashMap<BlockPos, Integer>();

        for (StructurePiece piece : pieces) {
            if (!(piece instanceof PoolElementStructurePiece poolPiece)
                    || !(poolPiece.getElement() instanceof SinglePoolElement element)) {
                accepted.add(piece);
                continue;
            }

            var template = ((VillageTemplateAccess) element).hollowhold$getTemplate(context.structureTemplateManager());
            var settings = new StructurePlaceSettings().setRotation(poolPiece.getRotation());
            BlockPos origin = poolPiece.getPosition();
            if (!template.filterBlocks(origin, settings, Blocks.FARMLAND).isEmpty()) {
                farms.put(poolPiece, template.filterBlocks(origin, settings, Blocks.WATER).stream()
                        .map(water -> water.pos())
                        .toList());
            }

            if (element.getProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING) {
                for (var path : template.filterBlocks(origin, settings, Blocks.DIRT_PATH)) {
                    if (path.pos().getY() != origin.getY()) {
                        continue;
                    }
                    roads.add(path.pos().atY(0));
                }
            } else {
                buildings.add(poolPiece);
            }
            accepted.add(piece);
        }

        boolean needsStairs = !VillageTerrain.supportsLayout(context, accepted);
        var steps = new LinkedHashMap<BlockPos, Direction>();
        ToIntFunction<BlockPos> ground = column -> heights.computeIfAbsent(column,
                key -> VillageTerrain.dryGroundHeight(context, key.getX(), key.getZ()));
        // Cap terrain queries for a stair route, even when a large street network is proposed.
        ToIntFunction<BlockPos> roadGround = column -> {
            Integer sampled = heights.get(column);
            if (sampled != null) {
                return sampled;
            }
            if (heights.size() >= MAX_ROAD_SAMPLES) {
                return VillageTerrain.NO_DRY_GROUND;
            }
            return ground.applyAsInt(column);
        };
        if (needsStairs && !planStairs(roads, buildings, roadGround, steps)) {
            return;
        }

        for (var plot : farms.entrySet()) {
            PoolElementStructurePiece farm = plot.getKey();
            boolean irrigationSupported = plot.getValue().stream()
                    .allMatch(water -> ground.applyAsInt(water.atY(0)) >= farm.getBoundingBox().minY());
            if (!irrigationSupported || !VillageTerrain.supportsFarm(farm.getBoundingBox(), ground)) {
                // Removing a terminal plot leaves the rest of the village's connections intact.
                if (farm == accepted.getFirst() || farm.getJunctions().size() > 1) {
                    return;
                }
                accepted.remove(farm);
                buildings.remove(farm);
            }
        }
        accepted.forEach(builder::addPiece);
        if (needsStairs) {
            builder.addPiece(new VillageStairs(steps));
        }
    }

    private static boolean planStairs(Set<BlockPos> roads, List<PoolElementStructurePiece> buildings,
            ToIntFunction<BlockPos> ground, Map<BlockPos, Direction> steps) {
        if (buildings.isEmpty()) {
            return false;
        }

        // Trace the street graph cheaply, then sample heights only on routes used by buildings.
        var parent = new HashMap<BlockPos, BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        for (var junction : buildings.getFirst().getJunctions()) {
            BlockPos column = new BlockPos(junction.getSourceX(), 0, junction.getSourceZ());
            if (roads.contains(column) && isRoadAccess(ground, column, junction.getSourceGroundY())
                    && parent.putIfAbsent(column, column) == null) {
                queue.addLast(column);
            }
        }

        while (!queue.isEmpty()) {
            BlockPos current = queue.removeFirst();
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos next = current.relative(direction);
                if (roads.contains(next) && parent.putIfAbsent(next, current) == null) {
                    queue.addLast(next);
                }
            }
        }

        // Most buildings have one street entrance. Check connectivity before querying terrain.
        for (PoolElementStructurePiece building : buildings) {
            if (building.getJunctions().stream().noneMatch(junction ->
                    parent.containsKey(new BlockPos(junction.getSourceX(), 0, junction.getSourceZ())))) {
                return false;
            }
        }

        for (PoolElementStructurePiece building : buildings) {
            boolean connected = false;
            for (var junction : building.getJunctions()) {
                BlockPos entrance = new BlockPos(junction.getSourceX(), 0, junction.getSourceZ());
                if (!parent.containsKey(entrance) || !isRoadAccess(ground, entrance, junction.getSourceGroundY())) {
                    continue;
                }

                var routeSteps = new LinkedHashMap<BlockPos, Direction>();
                if (traceSteps(entrance, parent, ground, routeSteps)) {
                    routeSteps.forEach(steps::putIfAbsent);
                    connected = true;
                    break;
                }
            }
            if (!connected) {
                return false;
            }
        }
        return !steps.isEmpty();
    }

    private static boolean traceSteps(BlockPos entrance, Map<BlockPos, BlockPos> parent,
            ToIntFunction<BlockPos> ground, Map<BlockPos, Direction> steps) {
        BlockPos current = entrance;
        int height = ground.applyAsInt(current);
        while (!current.equals(parent.get(current))) {
            BlockPos next = parent.get(current);
            int nextHeight = ground.applyAsInt(next);
            if (nextHeight == VillageTerrain.NO_DRY_GROUND || Math.abs(nextHeight - height) > 1) {
                return false;
            }

            // The upper stair faces uphill, with its low tread toward the lower road block.
            Direction uphill = Direction.fromDelta(next.getX() - current.getX(), 0, next.getZ() - current.getZ());
            if (nextHeight > height) {
                steps.put(next.atY(nextHeight - 1), uphill);
            } else if (nextHeight < height) {
                steps.put(current.atY(height - 1), uphill.getOpposite());
            }
            current = next;
            height = nextHeight;
        }
        return true;
    }

    private static boolean isRoadAccess(ToIntFunction<BlockPos> ground, BlockPos column, int entranceHeight) {
        int height = ground.applyAsInt(column);
        return height != VillageTerrain.NO_DRY_GROUND && Math.abs(height - entranceHeight) <= 1;
    }
}
