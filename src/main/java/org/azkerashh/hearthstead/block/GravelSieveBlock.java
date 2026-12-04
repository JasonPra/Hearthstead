package org.azkerashh.hearthstead.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class GravelSieveBlock extends Block {
    private static final MapCodec<GravelSieveBlock> CODEC = simpleCodec(GravelSieveBlock::new);
    private static final VoxelShape SHAPE = Shapes.or(box(0, 10, 0, 16, 14, 16),
            box(1, 0, 1, 4, 10, 4), box(12, 0, 1, 15, 10, 4),
            box(1, 0, 12, 4, 10, 15), box(12, 0, 12, 15, 10, 15));

    public GravelSieveBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<GravelSieveBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(Items.GRAVEL)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            stack.consume(1, player);
            player.getInventory().placeItemBackInInventory(new ItemStack(Items.SAND));
            // Use Riftfall's independent trace-output chances for manual sifting.
            var random = level.getRandom();
            if (random.nextFloat() < 0.02F) {
                player.getInventory().placeItemBackInInventory(new ItemStack(Items.IRON_NUGGET));
            }
            if (random.nextFloat() < 0.005F) {
                player.getInventory().placeItemBackInInventory(new ItemStack(Items.GOLD_NUGGET));
            }
            if (random.nextFloat() < 0.002F) {
                player.getInventory().placeItemBackInInventory(new ItemStack(Items.REDSTONE));
            }
            level.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.7F, 1.1F);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
}
