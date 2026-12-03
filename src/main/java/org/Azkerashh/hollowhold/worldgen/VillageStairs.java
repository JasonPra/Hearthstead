package org.Azkerashh.hollowhold.worldgen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import org.Azkerashh.hollowhold.HollowholdContent;
import org.jetbrains.annotations.Nullable;

/** Saves road repairs with the village so adjacent chunks use the same stair and bridge plans. */
public final class VillageStairs extends StructurePiece {
    private final Map<BlockPos, Step> steps;
    private final Map<BlockPos, Direction> lanes;

    public VillageStairs(Map<BlockPos, Step> steps) {
        this(steps, Map.of());
    }

    public VillageStairs(Map<BlockPos, Step> steps, Map<BlockPos, Direction> lanes) {
        super(HollowholdContent.VILLAGE_STAIRS.get(), 0, getBounds(steps, lanes));
        this.steps = Map.copyOf(steps);
        this.lanes = Map.copyOf(lanes);
    }

    private static BoundingBox getBounds(Map<BlockPos, Step> steps, Map<BlockPos, Direction> lanes) {
        var bounds = new ArrayList<BoundingBox>();
        BoundingBox.encapsulatingPositions(steps.keySet()).ifPresent(top -> {
            int bottom = steps.values().stream().mapToInt(Step::baseY).min().orElseThrow();
            bounds.add(new BoundingBox(top.minX() - 1, bottom - 5, top.minZ() - 1,
                    top.maxX() + 1, top.maxY() + 2, top.maxZ() + 1));
        });
        BoundingBox.encapsulatingPositions(lanes.keySet()).ifPresent(bounds::add);
        return BoundingBox.encapsulatingBoxes(bounds).orElseThrow();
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
                case LANDING, CONNECTOR -> null;
            };
            savedSteps.put(top, new Step(base, facing, kind));
        }
        steps = Map.copyOf(savedSteps);
        var savedLanes = new HashMap<BlockPos, Direction>();
        for (Tag entry : tag.getList("FlightLanes", Tag.TAG_COMPOUND)) {
            var lane = (CompoundTag) entry;
            savedLanes.put(BlockPos.of(lane.getLong("Pos")), Direction.from2DDataValue(lane.getInt("Along")));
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
        lanes.forEach((column, along) -> {
            var lane = new CompoundTag();
            lane.putLong("Pos", column.asLong());
            lane.putInt("Along", along.get2DDataValue());
            savedLanes.add(lane);
        });
        tag.put("FlightLanes", savedLanes);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
            RandomSource random, BoundingBox chunkBounds, ChunkPos chunk, BlockPos origin) {
        steps.forEach((position, plan) -> {
            switch (plan.kind()) {
                case BRIDGE, BRIDGE_END -> placeBridge(level, chunkBounds, position, plan);
                case STAIR, LANDING, CONNECTOR -> placeRoad(level, chunkBounds, position, plan);
            }
        });
        if (!lanes.isEmpty()) {
            VillageStreetFlights.place(level, chunkBounds, chunk, lanes);
        }
    }

    private static void placeRoad(WorldGenLevel level, BoundingBox bounds, BlockPos top, Step plan) {
        if (!bounds.isInside(top)) {
            return;
        }
        var surface = level.getBlockState(top.atY(plan.baseY()));
        if (!surface.is(Blocks.DIRT_PATH) && !surface.is(Blocks.GRASS_BLOCK)
                && !(plan.kind() == Kind.CONNECTOR && surface.is(Blocks.DIRT))) {
            return;
        }
        // Leave walls, doors, and other obstructions in place.
        for (int y = plan.baseY() + 1; y <= top.getY() + 2; y++) {
            if (!level.getBlockState(top.atY(y)).isAir()) {
                return;
            }
        }
        for (int y = plan.baseY() + 1; y < top.getY(); y++) {
            level.setBlock(top.atY(y), Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        BlockState state = switch (plan.kind()) {
            case STAIR -> Blocks.COBBLESTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, plan.facing());
            case CONNECTOR -> Blocks.DIRT_PATH.defaultBlockState();
            default -> Blocks.COBBLESTONE.defaultBlockState();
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
        STAIR, LANDING, CONNECTOR, BRIDGE, BRIDGE_END;

        static Kind read(String name) {
            return switch (name) {
                case "LANDING" -> LANDING;
                case "CONNECTOR" -> CONNECTOR;
                case "BRIDGE" -> BRIDGE;
                case "BRIDGE_END" -> BRIDGE_END;
                default -> STAIR;
            };
        }
    }

    record Step(int baseY, @Nullable Direction facing, Kind kind) {
        static Step stair(int baseY, Direction facing) {
            return new Step(baseY, facing, Kind.STAIR);
        }

        static Step landing(int baseY) {
            return new Step(baseY, null, Kind.LANDING);
        }

        static Step connector(int baseY) {
            return new Step(baseY, null, Kind.CONNECTOR);
        }

        static Step bridge(int baseY, Direction facing, boolean end) {
            return new Step(baseY, facing, end ? Kind.BRIDGE_END : Kind.BRIDGE);
        }
    }
}
