package org.Azkerashh.hollowhold.worldgen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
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
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import org.Azkerashh.hollowhold.HollowholdContent;

/** Grades enclosed holes and fills any remaining unsupported house columns. */
public final class VillageFoundations extends StructurePiece {
    private static final int MAX_DEPTH = VillageTerrain.MAX_FOUNDATION_DEPTH;
    private final List<BoundingBox> houses;
    private final List<BlockPos> grading;

    public VillageFoundations(List<BoundingBox> houses, Collection<BlockPos> grading) {
        super(HollowholdContent.VILLAGE_FOUNDATIONS.get(), 0, gradingBounds(houses, grading));
        this.houses = List.copyOf(houses);
        this.grading = List.copyOf(grading);
    }

    private static BoundingBox gradingBounds(List<BoundingBox> houses, Collection<BlockPos> grading) {
        BoundingBox bounds = BoundingBox.encapsulatingBoxes(houses.stream()
                .map(box -> new BoundingBox(box.minX(), box.minY() - MAX_DEPTH, box.minZ(),
                        box.maxX(), box.minY() - 1, box.maxZ()))
                .toList()).orElseThrow();
        var all = new ArrayList<BoundingBox>();
        all.add(bounds);
        for (BlockPos column : grading) {
            all.add(new BoundingBox(column.getX(), column.getY() - MAX_DEPTH, column.getZ(),
                    column.getX(), column.getY(), column.getZ()));
        }
        return BoundingBox.encapsulatingBoxes(all).orElseThrow();
    }

    public VillageFoundations(CompoundTag tag) {
        super(HollowholdContent.VILLAGE_FOUNDATIONS.get(), tag);
        var saved = new ArrayList<BoundingBox>();
        for (Tag entry : tag.getList("Houses", Tag.TAG_COMPOUND)) {
            int[] bounds = ((CompoundTag) entry).getIntArray("Bounds");
            if (bounds.length == 6) {
                saved.add(new BoundingBox(bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5]));
            }
        }
        houses = List.copyOf(saved);
        grading = Arrays.stream(tag.getLongArray("Grading")).mapToObj(BlockPos::of).toList();
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        var saved = new ListTag();
        for (BoundingBox box : houses) {
            var entry = new CompoundTag();
            entry.putIntArray("Bounds", new int[]{box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()});
            saved.add(entry);
        }
        tag.put("Houses", saved);
        tag.putLongArray("Grading", grading.stream().mapToLong(BlockPos::asLong).toArray());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
            RandomSource random, BoundingBox chunkBounds, ChunkPos chunk, BlockPos origin) {
        for (BlockPos column : grading) {
            if (chunkBounds.isInside(column)) {
                fillColumn(level, column);
            }
        }
        for (BoundingBox house : houses) {
            var footprint = new ArrayList<BlockPos>();
            for (int x = Math.max(house.minX(), chunkBounds.minX()); x <= Math.min(house.maxX(), chunkBounds.maxX()); x++) {
                for (int z = Math.max(house.minZ(), chunkBounds.minZ()); z <= Math.min(house.maxZ(), chunkBounds.maxZ()); z++) {
                    footprint.add(new BlockPos(x, 0, z));
                }
            }
            // Carvers run after village planning. Grade any additional fully enclosed hole this chunk can see.
            VillageTerrain.enclosedHoleFill(house, column -> actualGround(level, column), footprint,
                    column -> chunkBounds.isInside(column.atY(house.minY())))
                    .ifPresent(columns -> columns.forEach(column -> fillColumn(level, column)));
            footprint.forEach(column -> fillColumn(level, column.atY(house.minY() - 1)));
        }
    }

    private static int actualGround(WorldGenLevel level, BlockPos column) {
        int x = column.getX();
        int z = column.getZ();
        int surface = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
        return level.getFluidState(column.atY(surface)).isEmpty() ? surface : VillageTerrain.NO_DRY_GROUND;
    }

    private static void fillColumn(WorldGenLevel level, BlockPos top) {
        int depth = 0;
        while (depth <= MAX_DEPTH) {
            BlockPos position = top.below(depth);
            if (position.getY() < level.getMinBuildHeight()) {
                return;
            }
            var state = level.getBlockState(position);
            if (state.isFaceSturdy(level, position, Direction.UP)) {
                break;
            }
            if (!state.getFluidState().isEmpty() || (!state.isAir() && !state.canBeReplaced())) {
                return;
            }
            depth++;
        }

        if (depth > MAX_DEPTH) {
            return;
        }
        for (int offset = depth - 1; offset >= 0; offset--) {
            level.setBlock(top.below(offset), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

}
