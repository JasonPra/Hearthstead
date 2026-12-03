package org.Azkerashh.hollowhold.worldgen;

import java.util.ArrayList;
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
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import org.Azkerashh.hollowhold.HollowholdContent;

/** Fills only the unsupported columns below accepted house footprints. */
public final class VillageFoundations extends StructurePiece {
    private static final int MAX_DEPTH = VillageTerrain.MAX_FOUNDATION_DEPTH;
    private final List<BoundingBox> houses;

    public VillageFoundations(List<BoundingBox> houses) {
        super(HollowholdContent.VILLAGE_FOUNDATIONS.get(), 0, BoundingBox.encapsulatingBoxes(
                houses.stream().map(box -> new BoundingBox(box.minX(), box.minY() - MAX_DEPTH, box.minZ(),
                        box.maxX(), box.minY() - 1, box.maxZ())).toList()).orElseThrow());
        this.houses = List.copyOf(houses);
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
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
            RandomSource random, BoundingBox chunkBounds, ChunkPos chunk, BlockPos origin) {
        for (BoundingBox house : houses) {
            for (int x = Math.max(house.minX(), chunkBounds.minX()); x <= Math.min(house.maxX(), chunkBounds.maxX()); x++) {
                for (int z = Math.max(house.minZ(), chunkBounds.minZ()); z <= Math.min(house.maxZ(), chunkBounds.maxZ()); z++) {
                    fillColumn(level, new BlockPos(x, house.minY() - 1, z));
                }
            }
        }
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
            if (!state.isAir() && !state.canBeReplaced()) {
                return;
            }
            depth++;
        }

        if (depth > MAX_DEPTH) {
            return;
        }
        for (int offset = depth - 1; offset >= 0; offset--) {
            level.setBlock(top.below(offset), Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

}
