package org.azkerashh.hearthstead.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A two-block bed whose Riftfall model is baked into the chunk. */
public final class PrisonBunk extends BedBlock {
    // BedBlock's public codec is typed to BedBlock, so the fixed gray variant uses that contract.
    private static final MapCodec<BedBlock> CODEC = simpleCodec(PrisonBunk::new);

    public PrisonBunk(Properties properties) {
        super(DyeColor.GRAY, properties);
    }

    @Override
    public MapCodec<BedBlock> codec() {
        return CODEC;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return null;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }
}
