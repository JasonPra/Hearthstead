package org.Azkerashh.hollowhold.worldgen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Fits a two-wide flight between two dry, level street landings. */
final class VillageStreetFlights {
    private static final int MAX_RISE = 8;
    private static final int MAX_CUT = 3;
    private static final int NO_SURFACE = Integer.MIN_VALUE;

    private VillageStreetFlights() {
    }

    static void place(WorldGenLevel level, BoundingBox bounds, ChunkPos chunk, Map<BlockPos, Direction> lanes) {
        var ground = new HashMap<BlockPos, Integer>();
        var occupied = new HashSet<BlockPos>();
        var flights = new ArrayList<Flight>();
        var candidates = lanes.keySet().stream()
                .filter(column -> bounds.intersects(column.getX() - MAX_RISE - 3, column.getZ() - MAX_RISE - 3,
                        column.getX() + MAX_RISE + 3, column.getZ() + MAX_RISE + 3))
                .sorted(Comparator.comparingInt((BlockPos pos) -> pos.getX()).thenComparingInt(BlockPos::getZ))
                .toList();

        for (BlockPos column : candidates) {
            Direction axis = lanes.get(column);
            Direction across = axis.getClockWise();
            for (Direction downhill : new Direction[]{axis, axis.getOpposite()}) {
                Flight flight = find(level, chunk, lanes, ground, column, downhill, across, axis);
                if (flight == null || flight.treads().stream().anyMatch(tread -> occupied.contains(tread.top().atY(0)))) {
                    continue;
                }
                flights.add(flight);
                flight.treads().forEach(tread -> occupied.add(tread.top().atY(0)));
            }
        }
        var street = new HashMap<BlockPos, Placement>();
        for (Flight flight : flights) {
            for (Tread tread : flight.treads()) {
                street.put(tread.top().atY(0), new Placement(tread, flight.uphill()));
            }
        }
        street.forEach((column, plan) -> {
            Tread tread = plan.tread();
            var top = tread.top();
            Direction uphill = plan.uphill();
            boolean landing = tread.landing();
            if (landing) {
                Placement behind = street.get(column.relative(uphill.getOpposite()));
                Placement ahead = street.get(column.relative(uphill));
                // Join consecutive flights at the same grade across their shared landing.
                if (behind != null && ahead != null && behind.uphill() == uphill && ahead.uphill() == uphill
                        && behind.tread().top().getY() == top.getY() - 1
                        && ahead.tread().top().getY() == top.getY() + 1) {
                    landing = false;
                } else if (ahead != null && ahead.uphill() == uphill
                        && behind != null && behind.uphill() == uphill.getOpposite()
                        && behind.tread().top().getY() > top.getY() + 1) {
                    BlockPos raised = top.atY(behind.tread().top().getY() - 1);
                    if (bounds.isInside(raised) && clear(level, raised, tread.base(), raised.getY())) {
                        top = raised;
                    }
                }
            }
            if (!bounds.isInside(top)) {
                return;
            }
            for (int y = tread.base() + 1; y < top.getY(); y++) {
                level.setBlock(top.atY(y), Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            int clearance = Math.max(2, tread.base() - top.getY());
            for (int offset = 1; offset <= clearance; offset++) {
                BlockPos space = top.above(offset);
                if (!level.getBlockState(space).isAir()) {
                    level.setBlock(space, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            var stair = Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, uphill);
            level.setBlock(top, landing ? Blocks.SPRUCE_PLANKS.defaultBlockState() : stair, Block.UPDATE_CLIENTS);
        });
    }

    private static Flight find(WorldGenLevel level, ChunkPos chunk, Map<BlockPos, Direction> lanes,
            Map<BlockPos, Integer> ground, BlockPos high, Direction downhill, Direction across, Direction axis) {
        int upper = rowHeight(level, chunk, lanes, ground, high, across, axis);
        if (upper == NO_SURFACE || !nearHeight(upper,
                rowHeight(level, chunk, lanes, ground, high.relative(downhill.getOpposite()), across, axis))) {
            return null;
        }
        int first = rowHeight(level, chunk, lanes, ground, high.relative(downhill), across, axis);
        if (first == NO_SURFACE || upper - first < 1) {
            return null;
        }

        for (int rise = 3; rise <= MAX_RISE; rise++) {
            int lower = upper - rise;
            BlockPos landing = high.relative(downhill, rise);
            if (!nearHeight(lower, rowHeight(level, chunk, lanes, ground, landing, across, axis))
                    || !nearHeight(lower, rowHeight(level, chunk, lanes, ground, landing.relative(downhill), across, axis))) {
                continue;
            }
            var treads = new ArrayList<Tread>();
            for (int run = 0; run <= rise; run++) {
                BlockPos left = high.relative(downhill, run);
                int target = upper - run;
                for (BlockPos column : List.of(left, left.relative(across))) {
                    int base = roadGround(level, chunk, lanes, ground, column, axis);
                    if (base == NO_SURFACE || base - target > MAX_CUT || target - base >= MAX_RISE
                            || !clear(level, column, base, target)) {
                        treads.clear();
                        break;
                    }
                    treads.add(new Tread(column.atY(target), base, run == rise));
                }
                if (treads.isEmpty()) {
                    break;
                }
            }
            if (!treads.isEmpty()) {
                return new Flight(List.copyOf(treads), downhill.getOpposite());
            }
        }
        return null;
    }

    private static boolean clear(WorldGenLevel level, BlockPos column, int base, int target) {
        for (int y = Math.min(base, target); y <= Math.max(base, target + 2); y++) {
            var state = level.getBlockState(column.atY(y));
            boolean soil = state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT_PATH);
            if ((!state.canBeReplaced() && !(y <= base && soil)
                    && !(y <= target && (state.is(Blocks.COBBLESTONE) || state.is(Blocks.SPRUCE_STAIRS))))
                    || !state.getFluidState().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static int rowHeight(WorldGenLevel level, ChunkPos chunk, Map<BlockPos, Direction> lanes,
            Map<BlockPos, Integer> ground, BlockPos left, Direction across, Direction axis) {
        int first = roadGround(level, chunk, lanes, ground, left, axis);
        int second = roadGround(level, chunk, lanes, ground, left.relative(across), axis);
        return first != NO_SURFACE && nearHeight(first, second) ? Math.min(first, second) : NO_SURFACE;
    }

    private static boolean nearHeight(int height, int other) {
        return other != NO_SURFACE && Math.abs(height - other) <= 1;
    }

    private static int roadGround(WorldGenLevel level, ChunkPos chunk, Map<BlockPos, Direction> lanes,
            Map<BlockPos, Integer> ground, BlockPos column, Direction axis) {
        if (lanes.get(column) != axis) {
            return NO_SURFACE;
        }
        return ground.computeIfAbsent(column, key -> {
            ChunkPos neighbor = new ChunkPos(key);
            // Adjacent carved chunks are already available during FEATURES.
            if (chunk.getChessboardDistance(neighbor) > 1 || !level.hasChunk(neighbor.x, neighbor.z)) {
                return NO_SURFACE;
            }
            var heightmap = level instanceof WorldGenRegion ? Heightmap.Types.OCEAN_FLOOR_WG : Heightmap.Types.OCEAN_FLOOR;
            int y = level.getHeight(heightmap, key.getX(), key.getZ()) - 1;
            if (level.getBlockState(key.atY(y)).is(Blocks.SPRUCE_STAIRS)) {
                // Recover the native road under a flight already placed by another chunk.
                y--;
                while (level.getBlockState(key.atY(y)).is(Blocks.COBBLESTONE)
                        && level.getHeight(heightmap, key.getX(), key.getZ()) - y <= MAX_RISE) {
                    y--;
                }
            }
            var base = level.getBlockState(key.atY(y));
            return base.is(Blocks.DIRT_PATH) || base.is(Blocks.GRASS_BLOCK) || base.is(Blocks.DIRT) ? y : NO_SURFACE;
        });
    }

    private record Flight(List<Tread> treads, Direction uphill) {
    }

    private record Tread(BlockPos top, int base, boolean landing) {
    }

    private record Placement(Tread tread, Direction uphill) {
    }
}
