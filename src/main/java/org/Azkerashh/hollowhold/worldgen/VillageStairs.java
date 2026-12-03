package org.Azkerashh.hollowhold.worldgen;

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
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import org.Azkerashh.hollowhold.HollowholdContent;

/** Stores planned road steps so each chunk can place its own part of the staircase. */
public final class VillageStairs extends StructurePiece {
    private final Map<BlockPos, Direction> steps;

    public VillageStairs(Map<BlockPos, Direction> steps) {
        super(HollowholdContent.VILLAGE_STAIRS.get(), 0, BoundingBox.encapsulatingPositions(steps.keySet()).orElseThrow());
        this.steps = Map.copyOf(steps);
    }

    public VillageStairs(CompoundTag tag) {
        super(HollowholdContent.VILLAGE_STAIRS.get(), tag);
        var savedSteps = new HashMap<BlockPos, Direction>();
        for (Tag entry : tag.getList("Steps", Tag.TAG_COMPOUND)) {
            CompoundTag step = (CompoundTag) entry;
            savedSteps.put(BlockPos.of(step.getLong("Pos")), Direction.from2DDataValue(step.getInt("Facing")));
        }
        steps = Map.copyOf(savedSteps);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        var savedSteps = new ListTag();
        steps.forEach((position, facing) -> {
            var step = new CompoundTag();
            step.putLong("Pos", position.asLong());
            step.putInt("Facing", facing.get2DDataValue());
            savedSteps.add(step);
        });
        tag.put("Steps", savedSteps);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
            RandomSource random, BoundingBox chunkBounds, ChunkPos chunk, BlockPos origin) {
        steps.forEach((position, facing) -> {
            if (!chunkBounds.isInside(position)) {
                return;
            }
            // Some vanilla road processors leave grass on a portion of the path.
            var surface = level.getBlockState(position);
            if (surface.is(Blocks.DIRT_PATH) || surface.is(Blocks.GRASS_BLOCK)) {
                level.setBlock(position, Blocks.COBBLESTONE_STAIRS.defaultBlockState()
                        .setValue(StairBlock.FACING, facing), Block.UPDATE_CLIENTS);
            }
        });
    }
}
