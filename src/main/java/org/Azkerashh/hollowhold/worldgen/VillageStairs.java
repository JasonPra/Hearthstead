package org.Azkerashh.hollowhold.worldgen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import org.Azkerashh.hollowhold.HollowholdContent;
import org.jetbrains.annotations.Nullable;

/** Saves road repairs with the village so adjacent chunks use the same stair and bridge plans. */
public final class VillageStairs extends StructurePiece {
    private static final int REPAIR_DISTANCE = 7;
    private static final int NO_SURFACE = Integer.MIN_VALUE;
    private final Map<BlockPos, Step> steps;
    private final Map<BlockPos, Lane> lanes;

    public VillageStairs(Map<BlockPos, Step> steps, Map<BlockPos, Lane> lanes) {
        super(HollowholdContent.VILLAGE_STAIRS.get(), 0, getBounds(steps, lanes));
        this.steps = Map.copyOf(steps);
        this.lanes = Map.copyOf(lanes);
    }

    private static BoundingBox getBounds(Map<BlockPos, Step> steps, Map<BlockPos, Lane> lanes) {
        var boxes = new ArrayList<BoundingBox>();
        BoundingBox.encapsulatingPositions(steps.keySet()).ifPresent(top -> {
            int bottom = steps.values().stream().mapToInt(Step::baseY).min().orElseThrow();
            boxes.add(new BoundingBox(top.minX() - 1, bottom - 5, top.minZ() - 1,
                    top.maxX() + 1, top.maxY() + 2, top.maxZ() + 1));
        });
        BoundingBox.encapsulatingPositions(lanes.keySet()).ifPresent(boxes::add);
        return BoundingBox.encapsulatingBoxes(boxes).orElseThrow();
    }

    public VillageStairs(CompoundTag tag) {
        super(HollowholdContent.VILLAGE_STAIRS.get(), tag);
        var savedSteps = new HashMap<BlockPos, Step>();
        for (Tag entry : tag.getList("Steps", Tag.TAG_COMPOUND)) {
            CompoundTag step = (CompoundTag) entry;
            BlockPos top = BlockPos.of(step.getLong("Pos"));
            int base = step.contains("BaseY", Tag.TAG_INT) ? step.getInt("BaseY") : top.getY();
            // Older saves only store a position and staircase facing.
            Kind kind = Kind.read(step.getString("Kind"));
            Direction facing = switch (kind) {
                case STAIR, BRIDGE, BRIDGE_END -> Direction.from2DDataValue(step.getInt("Facing"));
                case LANDING, CONNECTOR, GRADED_PATH -> null;
            };
            savedSteps.put(top, new Step(base, facing, kind));
        }
        steps = Map.copyOf(savedSteps);
        var savedLanes = new HashMap<BlockPos, Lane>();
        for (Tag entry : tag.getList("Lanes", Tag.TAG_COMPOUND)) {
            CompoundTag lane = (CompoundTag) entry;
            savedLanes.put(BlockPos.of(lane.getLong("Pos")),
                    new Lane(Direction.from2DDataValue(lane.getInt("Along")), lane.getBoolean("Grade")));
        }
        lanes = Map.copyOf(savedLanes);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        var savedSteps = new ListTag();
        steps.forEach((position, plan) -> {
            var step = new CompoundTag();
            step.putLong("Pos", position.asLong());
            step.putInt("BaseY", plan.baseY());
            step.putString("Kind", plan.kind().name());
            if (plan.facing() != null) {
                step.putInt("Facing", plan.facing().get2DDataValue());
            }
            savedSteps.add(step);
        });
        tag.put("Steps", savedSteps);
        var savedLanes = new ListTag();
        lanes.forEach((column, plan) -> {
            var lane = new CompoundTag();
            lane.putLong("Pos", column.asLong());
            lane.putInt("Along", plan.along().get2DDataValue());
            lane.putBoolean("Grade", plan.grade());
            savedLanes.add(lane);
        });
        tag.put("Lanes", savedLanes);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
            RandomSource random, BoundingBox chunkBounds, ChunkPos chunk, BlockPos origin) {
        steps.forEach((position, plan) -> {
            switch (plan.kind()) {
                case BRIDGE, BRIDGE_END -> placeBridge(level, chunkBounds, position, plan);
                case STAIR, LANDING, CONNECTOR, GRADED_PATH -> placeRoad(level, chunkBounds, position, plan);
            }
        });
        repairCarvedRoads(level, chunkBounds, chunk);
    }

    private void repairCarvedRoads(WorldGenLevel level, BoundingBox bounds, ChunkPos chunk) {
        var heights = new HashMap<BlockPos, Integer>();
        var adjustments = new HashMap<BlockPos, Step>();
        lanes.forEach((column, lane) -> {
            if (!bounds.intersects(column.getX(), column.getZ(), column.getX(), column.getZ())) {
                return;
            }

            int base = surface(level, chunk, column, heights);
            if (base == NO_SURFACE) {
                return;
            }
            int top = base;
            Direction uphill = lane.along();
            for (Direction direction : new Direction[]{lane.along(), lane.along().getOpposite()}) {
                for (int distance = 1; distance <= REPAIR_DISTANCE; distance++) {
                    BlockPos next = column.relative(direction, distance);
                    if (!lanes.containsKey(next)) {
                        break;
                    }
                    int adjacent = surface(level, chunk, next, heights);
                    if (adjacent == NO_SURFACE) {
                        break;
                    }
                    if (adjacent - distance > top) {
                        top = adjacent - distance;
                        uphill = direction;
                    }
                }
            }
            if (top > base && top - base < REPAIR_DISTANCE
                    && lanes.containsKey(column.relative(uphill.getOpposite()))) {
                adjustments.put(column.atY(top), lane.grade() ? Step.stair(base, uphill).gradedPath()
                        : Step.stair(base, uphill));
            }
        });
        adjustments.forEach((position, plan) -> placeRoad(level, bounds, position, plan));
    }

    private static int surface(WorldGenLevel level, ChunkPos chunk, BlockPos column, Map<BlockPos, Integer> heights) {
        return heights.computeIfAbsent(column, key -> {
            ChunkPos owner = new ChunkPos(key);
            // FEATURES has the carved terrain of immediate neighbors. Never request a farther chunk.
            if (chunk.getChessboardDistance(owner) > 1 || !level.hasChunk(owner.x, owner.z)) {
                return NO_SURFACE;
            }
            Heightmap.Types heightmap = level instanceof WorldGenRegion
                    ? Heightmap.Types.OCEAN_FLOOR_WG : Heightmap.Types.OCEAN_FLOOR;
            int top = level.getHeight(heightmap, key.getX(), key.getZ()) - 1;
            var state = level.getBlockState(key.atY(top));
            if (!(state.is(Blocks.DIRT_PATH) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT)
                    || state.is(Blocks.SPRUCE_STAIRS))) {
                return NO_SURFACE;
            }
            return level.getFluidState(key.atY(top + 1)).isEmpty() ? top : NO_SURFACE;
        });
    }

    private static void placeRoad(WorldGenLevel level, BoundingBox bounds, BlockPos top, Step plan) {
        if (!bounds.isInside(top)) {
            return;
        }
        var surface = level.getBlockState(top.atY(plan.baseY()));
        if (!surface.is(Blocks.DIRT_PATH) && !surface.is(Blocks.GRASS_BLOCK)
                && !surface.is(Blocks.DIRT) && !surface.is(Blocks.SPRUCE_STAIRS)) {
            return;
        }
        // Clear grass along the route while preserving buildings and fluids.
        for (int y = plan.baseY() + 1; y <= top.getY() + 2; y++) {
            var obstruction = level.getBlockState(top.atY(y));
            if (!obstruction.canBeReplaced() || !obstruction.getFluidState().isEmpty()) {
                return;
            }
        }
        var fill = plan.kind() == Kind.GRADED_PATH ? Blocks.DIRT.defaultBlockState()
                : Blocks.SPRUCE_PLANKS.defaultBlockState();
        for (int y = plan.baseY() + 1; y < top.getY(); y++) {
            level.setBlock(top.atY(y), fill, Block.UPDATE_CLIENTS);
        }
        for (int y = top.getY() + 1; y <= top.getY() + 2; y++) {
            BlockPos clearance = top.atY(y);
            if (!level.getBlockState(clearance).isAir()) {
                level.setBlock(clearance, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        BlockState state = switch (plan.kind()) {
            case STAIR -> Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, plan.facing());
            case CONNECTOR, GRADED_PATH -> Blocks.DIRT_PATH.defaultBlockState();
            default -> Blocks.SPRUCE_PLANKS.defaultBlockState();
        };
        level.setBlock(top, state, Block.UPDATE_CLIENTS);
    }

    private static void placeBridge(WorldGenLevel level, BoundingBox bounds, BlockPos center, Step plan) {
        placeIfOpen(level, bounds, center, Blocks.SPRUCE_PLANKS.defaultBlockState());
        Direction side = plan.facing().getClockWise();
        BlockState beam = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, plan.facing().getAxis());
        // Set both longitudinal connections because the next rail may be in another chunk.
        BlockState rail = switch (plan.facing().getAxis()) {
            case X -> Blocks.SPRUCE_FENCE.defaultBlockState().setValue(FenceBlock.EAST, true).setValue(FenceBlock.WEST, true);
            case Z -> Blocks.SPRUCE_FENCE.defaultBlockState().setValue(FenceBlock.NORTH, true).setValue(FenceBlock.SOUTH, true);
            case Y -> throw new IllegalArgumentException("Bridge must have a horizontal axis");
        };
        for (int offset : new int[]{-1, 1}) {
            BlockPos edge = center.relative(side, offset);
            placeIfOpen(level, bounds, edge, Blocks.SPRUCE_PLANKS.defaultBlockState());
            placeIfOpen(level, bounds, edge.above(), rail);
            placeIfOpen(level, bounds, edge.below(), beam);
            if (plan.kind() == Kind.BRIDGE_END) {
                for (int depth = 2; depth <= 5; depth++) {
                    if (!placeIfOpen(level, bounds, edge.below(depth), Blocks.COBBLESTONE.defaultBlockState())) {
                        break;
                    }
                }
            }
        }
    }

    private static boolean placeIfOpen(WorldGenLevel level, BoundingBox bounds, BlockPos pos, BlockState block) {
        if (!bounds.isInside(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (!state.isAir() && !state.is(Blocks.WATER) && !state.is(Blocks.DIRT_PATH) && !state.is(Blocks.GRASS_BLOCK)) {
            return false;
        }
        level.setBlock(pos, block, Block.UPDATE_CLIENTS);
        return true;
    }

    enum Kind {
        STAIR, LANDING, CONNECTOR, GRADED_PATH, BRIDGE, BRIDGE_END;

        static Kind read(String name) {
            return switch (name) {
                case "LANDING" -> LANDING;
                case "CONNECTOR" -> CONNECTOR;
                case "GRADED_PATH" -> GRADED_PATH;
                case "BRIDGE" -> BRIDGE;
                case "BRIDGE_END" -> BRIDGE_END;
                default -> STAIR;
            };
        }
    }

    record Lane(Direction along, boolean grade) {
    }

    record Step(int baseY, @Nullable Direction facing, Kind kind) {
        static Step stair(int baseY, Direction facing) {
            return new Step(baseY, facing, Kind.STAIR);
        }

        static Step landing(int baseY) {
            return new Step(baseY, null, Kind.LANDING);
        }

        Step gradedPath() {
            return new Step(baseY, null, Kind.GRADED_PATH);
        }

        static Step connector(int baseY) {
            return new Step(baseY, null, Kind.CONNECTOR);
        }

        static Step bridge(int baseY, Direction facing, boolean end) {
            return new Step(baseY, facing, end ? Kind.BRIDGE_END : Kind.BRIDGE);
        }
    }
}
