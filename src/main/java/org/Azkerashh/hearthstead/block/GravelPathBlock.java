package org.Azkerashh.hearthstead.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A compacted gravel surface that stays in place like a paved road. */
public final class GravelPathBlock extends Block {
    private static final MapCodec<GravelPathBlock> CODEC = simpleCodec(GravelPathBlock::new);
    // Match the height of the vanilla path model used by the block resource.
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 15, 16);

    public GravelPathBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<GravelPathBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }
}
