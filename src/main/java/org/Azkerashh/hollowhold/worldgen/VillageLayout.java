package org.Azkerashh.hollowhold.worldgen;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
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
    private static final int MAX_STAIR_FILL = 6;
    private static final int TOWN_SQUARE_CLEARANCE = 8;
    private static final int BUILDING_CLEARANCE = 3;
    private static final int MAX_LOCAL_ROAD_SAMPLES = 64;
    private static final int MAX_BRIDGE_SPAN = 12;
    private static final int UNSAMPLED_ROAD = Integer.MAX_VALUE;
    private VillageLayout() {
    }

    public static void addPieces(Structure.GenerationContext context, List<StructurePiece> pieces,
            StructurePiecesBuilder builder) {
        var accepted = new ArrayList<StructurePiece>();
        var buildings = new ArrayList<PoolElementStructurePiece>();
        var farms = new LinkedHashMap<PoolElementStructurePiece, List<BlockPos>>();
        var roadsByPiece = new LinkedHashMap<StructurePiece, Set<BlockPos>>();
        var junctions = snapshotJunctions(pieces);
        boolean lostBranch = false;
        var heights = new HashMap<BlockPos, Integer>();
        var steps = new LinkedHashMap<BlockPos, VillageStairs.Step>();
        var foundationHouses = new LinkedHashMap<StructurePiece, Set<BlockPos>>();
        var houseConnectors = new LinkedHashMap<StructurePiece, Map<BlockPos, VillageStairs.Step>>();
        ToIntFunction<BlockPos> ground = column -> heights.computeIfAbsent(column,
                key -> VillageTerrain.dryGroundHeight(context, key.getX(), key.getZ()));

        for (StructurePiece piece : pieces) {
            if (!(piece instanceof PoolElementStructurePiece poolPiece)
                    || !(poolPiece.getElement() instanceof SinglePoolElement element)) {
                accepted.add(piece);
                continue;
            }

            var access = (VillageTemplateAccess) element;
            var template = access.hollowhold$getTemplate(context.structureTemplateManager());
            var settings = new StructurePlaceSettings().setRotation(poolPiece.getRotation());
            BlockPos origin = poolPiece.getPosition();
            boolean farm = !template.filterBlocks(origin, settings, Blocks.FARMLAND).isEmpty();
            if (farm) {
                farms.put(poolPiece, template.filterBlocks(origin, settings, Blocks.WATER).stream()
                        .map(water -> water.pos())
                        .toList());
            }

            if (element.getProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING) {
                var road = new LinkedHashSet<BlockPos>();
                for (var path : template.filterBlocks(origin, settings, Blocks.DIRT_PATH)) {
                    if (path.pos().getY() != origin.getY()) {
                        continue;
                    }
                    road.add(path.pos().atY(0));
                }
                roadsByPiece.put(piece, road);
            } else {
                if (!farm && access.hollowhold$getTemplateSource().left().filter(id ->
                        id.getNamespace().equals("minecraft") && id.getPath().contains("/houses/")).isPresent()) {
                    var approach = new LinkedHashMap<BlockPos, VillageStairs.Step>();
                    var fill = VillageTerrain.inspectFoundation(piece.getBoundingBox(), ground)
                            == VillageTerrain.FoundationSite.CROSSING
                            ? Optional.<Set<BlockPos>>empty()
                            : VillageTerrain.enclosedHoleFill(piece.getBoundingBox(), ground);
                    if (fill.isEmpty() && VillageHousePlacement.moveOffCrossing(
                            poolPiece, pieces, template, settings, ground, approach)) {
                        fill = VillageTerrain.enclosedHoleFill(piece.getBoundingBox(), ground);
                    }
                    if (fill.isEmpty()) {
                        lostBranch |= poolPiece.getJunctions().size() > 1;
                        continue;
                    }
                    if (!approach.isEmpty()) {
                        houseConnectors.put(piece, approach);
                    }
                    foundationHouses.put(piece, fill.get());
                }
                buildings.add(poolPiece);
            }
            accepted.add(piece);
        }

        for (var plot : farms.entrySet()) {
            PoolElementStructurePiece farm = plot.getKey();
            boolean irrigationSupported = plot.getValue().stream()
                    .allMatch(water -> ground.applyAsInt(water.atY(0)) >= farm.getBoundingBox().minY());
            if (!irrigationSupported || !VillageTerrain.supportsFarm(farm.getBoundingBox(), ground)) {
                lostBranch |= farm.getJunctions().size() > 1;
                accepted.remove(farm);
            }
        }
        if (accepted.isEmpty() || accepted.getFirst() != pieces.getFirst()) {
            return;
        }
        if (lostBranch) {
            // A skipped building can be a connector. Discard only the pieces cut off from the square.
            Set<StructurePiece> reachable = connectedPieces(accepted, junctions);
            accepted.removeIf(piece -> !reachable.contains(piece));
        }
        buildings.retainAll(accepted);
        foundationHouses.keySet().retainAll(accepted);
        houseConnectors.keySet().retainAll(accepted);
        houseConnectors.values().forEach(steps::putAll);
        roadsByPiece.keySet().retainAll(accepted);
        var roads = new LinkedHashSet<BlockPos>();
        roadsByPiece.values().forEach(roads::addAll);

        boolean needsStairs = !VillageTerrain.supportsLayout(context, accepted);
        int initialSamples = heights.size();
        // Cap terrain queries for a stair route, even when a large street network is proposed.
        var connectorHeights = new HashMap<BlockPos, Integer>();
        foundationHouses.values().forEach(columns ->
                columns.forEach(column -> connectorHeights.merge(column.atY(0), column.getY() + 1, Math::max)));
        steps.keySet().forEach(position -> connectorHeights.put(position.atY(0), position.getY() + 1));
        ToIntFunction<BlockPos> roadGround = column -> {
            Integer planned = connectorHeights.get(column);
            if (planned != null) {
                return planned;
            }
            Integer sampled = heights.get(column);
            if (sampled != null) {
                return sampled;
            }
            if (heights.size() - initialSamples >= MAX_ROAD_SAMPLES) {
                return UNSAMPLED_ROAD;
            }
            return ground.applyAsInt(column);
        };
        steps.keySet().forEach(position -> roads.add(position.atY(0)));
        if (!planStairs(roads, buildings, roadGround, steps, needsStairs) && needsStairs) {
            return;
        }

        int beforeLocalSamples = heights.size();
        ToIntFunction<BlockPos> localGround = column -> {
            Integer planned = connectorHeights.get(column);
            if (planned != null) {
                return planned;
            }
            Integer sampled = heights.get(column);
            if (sampled != null) {
                return sampled;
            }
            return heights.size() - beforeLocalSamples < MAX_LOCAL_ROAD_SAMPLES
                    ? ground.applyAsInt(column) : UNSAMPLED_ROAD;
        };
        planStreetDrops(roadsByPiece, roads, localGround, steps);

        // Keep the square and doors on ordinary dirt paths. Use wood stairs on open approaches.
        BoundingBox square = accepted.getFirst().getBoundingBox();
        steps.replaceAll((position, step) -> switch (step.kind()) {
            case STAIR, LANDING -> nearVillageBuilding(position, square, buildings) ? step.gradedPath() : step;
            default -> step;
        });

        builder.addPiece(accepted.getFirst());
        if (!foundationHouses.isEmpty()) {
            var columns = new LinkedHashSet<BlockPos>();
            foundationHouses.values().forEach(columns::addAll);
            builder.addPiece(new VillageFoundations(
                    foundationHouses.keySet().stream().map(StructurePiece::getBoundingBox).toList(), columns));
        }
        accepted.stream().skip(1).forEach(builder::addPiece);
        var lanes = new LinkedHashMap<BlockPos, VillageStairs.Lane>();
        roadsByPiece.forEach((piece, columns) -> {
            BoundingBox bounds = piece.getBoundingBox();
            Direction along = bounds.getXSpan() >= bounds.getZSpan() ? Direction.EAST : Direction.SOUTH;
            for (BlockPos column : columns) {
                lanes.putIfAbsent(column, new VillageStairs.Lane(along, nearVillageBuilding(column, square, buildings)));
            }
        });
        if (!steps.isEmpty() || !lanes.isEmpty()) {
            builder.addPiece(new VillageStairs(steps, lanes));
        }
    }

    private static void planStreetDrops(Map<StructurePiece, Set<BlockPos>> streets, Set<BlockPos> roads,
            ToIntFunction<BlockPos> ground, Map<BlockPos, VillageStairs.Step> steps) {
        var plannedHeights = new HashMap<BlockPos, Integer>();
        steps.keySet().forEach(pos -> plannedHeights.put(pos.atY(0), pos.getY() + 1));
        for (var street : streets.entrySet()) {
            BoundingBox box = street.getKey().getBoundingBox();
            Direction along = box.getXSpan() >= box.getZSpan() ? Direction.EAST : Direction.SOUTH;
            BlockPos middle = box.getCenter().atY(0);
            for (BlockPos column : street.getValue()) {
                if (along.getAxis() == Direction.Axis.X ? column.getZ() != middle.getZ() : column.getX() != middle.getX()) {
                    continue;
                }
                BlockPos adjacent = column.relative(along);
                if (!roads.contains(adjacent)) {
                    continue;
                }
                int here = ground.applyAsInt(column);
                int there = ground.applyAsInt(adjacent);
                if (!isSampledRoad(here) || !isSampledRoad(there)) {
                    continue;
                }
                int rise = Math.abs(here - there);
                if (rise < 2 || rise > MAX_STAIR_FILL + 1) {
                    continue;
                }

                BlockPos high = here > there ? column : adjacent;
                Direction downhill = here > there ? along : along.getOpposite();
                var route = new HashMap<BlockPos, BlockPos>();
                route.put(high, high);
                BlockPos end = high;
                for (int distance = 1; distance <= rise + 1; distance++) {
                    BlockPos next = end.relative(downhill);
                    if (!roads.contains(next)) {
                        break;
                    }
                    route.put(next, end);
                    end = next;
                }
                if (!end.equals(high)) {
                    traceSteps(end, route, ground, plannedHeights, steps);
                }
            }
        }
    }

    private static boolean isSampledRoad(int height) {
        return height != UNSAMPLED_ROAD && height != VillageTerrain.NO_DRY_GROUND;
    }

    private static boolean nearVillageBuilding(BlockPos position, BoundingBox square,
            List<PoolElementStructurePiece> buildings) {
        if (withinHorizontal(position, square, TOWN_SQUARE_CLEARANCE)) {
            return true;
        }
        return buildings.stream().anyMatch(building ->
                withinHorizontal(position, building.getBoundingBox(), BUILDING_CLEARANCE));
    }

    private static boolean withinHorizontal(BlockPos position, BoundingBox box, int margin) {
        int x = position.getX();
        int z = position.getZ();
        return box.intersects(x - margin, z - margin, x + margin, z + margin);
    }

    private static Map<StructurePiece, List<StructurePiece>> snapshotJunctions(List<StructurePiece> pieces) {
        var graph = new IdentityHashMap<StructurePiece, List<StructurePiece>>();
        for (StructurePiece piece : pieces) {
            if (!(piece instanceof PoolElementStructurePiece poolPiece)) {
                continue;
            }
            for (var junction : poolPiece.getJunctions()) {
                for (StructurePiece neighbor : pieces) {
                    if (neighbor == piece || !(neighbor instanceof PoolElementStructurePiece other)) {
                        continue;
                    }
                    var bounds = neighbor.getBoundingBox();
                    int x = junction.getSourceX();
                    int z = junction.getSourceZ();
                    if (!bounds.intersects(x, z, x, z)) {
                        continue;
                    }
                    var own = piece.getBoundingBox();
                    boolean reciprocal = other.getJunctions().stream().anyMatch(back ->
                            own.intersects(back.getSourceX(), back.getSourceZ(), back.getSourceX(), back.getSourceZ()));
                    if (reciprocal) {
                        graph.computeIfAbsent(piece, key -> new ArrayList<>()).add(neighbor);
                    }
                }
            }
        }
        return graph;
    }

    private static Set<StructurePiece> connectedPieces(List<StructurePiece> pieces,
            Map<StructurePiece, List<StructurePiece>> graph) {
        var candidates = new HashSet<>(pieces);
        var reachable = new HashSet<StructurePiece>();
        var queue = new ArrayDeque<StructurePiece>();
        queue.add(pieces.getFirst());
        reachable.add(pieces.getFirst());
        while (!queue.isEmpty()) {
            for (StructurePiece neighbor : graph.getOrDefault(queue.removeFirst(), List.of())) {
                if (candidates.contains(neighbor) && reachable.add(neighbor)) {
                    queue.addLast(neighbor);
                }
            }
        }
        return reachable;
    }

    private static boolean planStairs(Set<BlockPos> roads, List<PoolElementStructurePiece> buildings,
            ToIntFunction<BlockPos> ground, Map<BlockPos, VillageStairs.Step> steps, boolean requireAllConnections) {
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

        // Track even unchanged road heights so two routes cannot plan conflicting landings.
        var roadHeights = new HashMap<BlockPos, Integer>();
        for (PoolElementStructurePiece building : buildings) {
            boolean connected = false;
            for (var junction : building.getJunctions()) {
                BlockPos entrance = new BlockPos(junction.getSourceX(), 0, junction.getSourceZ());
                if (!parent.containsKey(entrance) || !isRoadAccess(ground, entrance, junction.getSourceGroundY())) {
                    continue;
                }

                if (traceSteps(entrance, parent, ground, roadHeights, steps)) {
                    connected = true;
                    break;
                }
            }
            if (!connected && requireAllConnections) {
                return false;
            }
        }
        return !steps.isEmpty();
    }

    static boolean traceSteps(BlockPos entrance, Map<BlockPos, BlockPos> parent,
            ToIntFunction<BlockPos> ground, Map<BlockPos, Integer> roadHeights,
            Map<BlockPos, VillageStairs.Step> steps) {
        var route = new ArrayList<BlockPos>();
        BlockPos column = entrance;
        while (true) {
            route.add(column);
            BlockPos next = parent.get(column);
            if (next.equals(column)) {
                break;
            }
            column = next;
        }

        int length = route.size();
        int[] natural = new int[length];
        for (int i = 0; i < length; i++) {
            natural[i] = ground.applyAsInt(route.get(i));
            if (natural[i] == UNSAMPLED_ROAD) {
                return false;
            }
        }

        // Bridge a straight water crossing or ravine between two comparable banks.
        var routeSteps = new LinkedHashMap<BlockPos, VillageStairs.Step>();
        if (!planCrossings(route, natural, routeSteps)) {
            return false;
        }

        // Raise low road cells toward the high side without undercutting either terrace.
        int[] profile = natural.clone();
        for (int i = 1; i < length; i++) {
            profile[i] = Math.max(profile[i], profile[i - 1] - 1);
        }
        for (int i = length - 2; i >= 0; i--) {
            profile[i] = Math.max(profile[i], profile[i + 1] - 1);
        }

        // Door and square elevations are fixed. Only short, supported runs fit this planner.
        if (profile[0] != natural[0] || profile[length - 1] != natural[length - 1]) {
            return false;
        }
        for (int i = 0; i < length; i++) {
            Integer existing = roadHeights.get(route.get(i));
            if (profile[i] - natural[i] > MAX_STAIR_FILL || (existing != null && existing != profile[i])
                    || (profile[i] != natural[i] && routeSteps.containsKey(route.get(i).atY(natural[i] - 1)))) {
                return false;
            }
        }

        for (int i = 0; i < length; i++) {
            if (profile[i] > natural[i]) {
                routeSteps.put(route.get(i).atY(profile[i] - 1), VillageStairs.Step.landing(natural[i] - 1));
            }
        }
        for (int i = 1; i < length; i++) {
            if (profile[i] == profile[i - 1]) {
                continue;
            }
            int lower = profile[i] < profile[i - 1] ? i : i - 1;
            int upper = lower == i ? i - 1 : i;
            BlockPos uphill = route.get(upper).subtract(route.get(lower));
            Direction facing = Direction.fromDelta(uphill.getX(), 0, uphill.getZ());
            BlockPos top = route.get(upper).atY(profile[upper] - 1);
            var step = VillageStairs.Step.stair(natural[upper] - 1, facing);
            routeSteps.merge(top, step, (existing, replacement) ->
                    existing.kind() == VillageStairs.Kind.LANDING ? replacement : existing);
        }
        for (var entry : routeSteps.entrySet()) {
            VillageStairs.Step previous = steps.get(entry.getKey());
            var next = entry.getValue();
            if (previous != null && previous.facing() != null && next.facing() != null) {
                boolean compatible = switch (previous.kind()) {
                    case STAIR -> next.kind() == VillageStairs.Kind.STAIR && previous.facing() == next.facing();
                    case BRIDGE, BRIDGE_END -> (next.kind() == VillageStairs.Kind.BRIDGE
                            || next.kind() == VillageStairs.Kind.BRIDGE_END)
                            && previous.facing().getAxis() == next.facing().getAxis();
                    default -> false;
                };
                if (!compatible) {
                    return false;
                }
            }
        }
        for (int i = 0; i < length; i++) {
            roadHeights.put(route.get(i), profile[i]);
        }
        routeSteps.forEach((position, step) -> steps.merge(position, step,
                (previous, replacement) -> previous.facing() != null ? previous : replacement));
        return true;
    }

    private static boolean planCrossings(List<BlockPos> route, int[] heights,
            Map<BlockPos, VillageStairs.Step> steps) {
        for (int left = 0; left + 2 < heights.length; left++) {
            if (heights[left] == VillageTerrain.NO_DRY_GROUND) {
                return false;
            }
            int bank = heights[left];
            if ((long) bank - heights[left + 1] < 4) {
                continue;
            }
            BlockPos from = route.get(left);
            BlockPos first = route.get(left + 1);
            Direction direction = Direction.fromDelta(first.getX() - from.getX(), 0, first.getZ() - from.getZ());
            for (int right = left + 2; right < heights.length && right - left <= MAX_BRIDGE_SPAN + 1; right++) {
                if (!route.get(right).equals(from.relative(direction, right - left))) {
                    break;
                }
                if ((long) bank - heights[right] >= 4) {
                    continue;
                }
                if (heights[right] != bank) {
                    break;
                }
                for (int i = left + 1; i < right; i++) {
                    heights[i] = bank;
                    steps.put(route.get(i).atY(bank - 1), VillageStairs.Step.bridge(
                            bank - 1, direction, i == left + 1 || i == right - 1));
                }
                left = right - 1;
                break;
            }
        }
        for (int height : heights) {
            if (height == VillageTerrain.NO_DRY_GROUND) {
                return false;
            }
        }
        return true;
    }

    private static boolean isRoadAccess(ToIntFunction<BlockPos> ground, BlockPos column, int entranceHeight) {
        int height = ground.applyAsInt(column);
        return height != VillageTerrain.NO_DRY_GROUND && height != UNSAMPLED_ROAD
                && Math.abs(height - entranceHeight) <= 1;
    }
}
