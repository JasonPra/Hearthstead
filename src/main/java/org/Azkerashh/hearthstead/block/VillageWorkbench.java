package org.Azkerashh.hearthstead.block;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Player work surfaces that also serve as registered village job sites. */
public final class VillageWorkbench extends Block {
    private static final MapCodec<VillageWorkbench> CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(Kind.CODEC.fieldOf("kind").forGetter(block -> block.kind), propertiesCodec())
                    .apply(instance, VillageWorkbench::new));
    private static final VoxelShape TABLE = Shapes.or(box(0, 12, 0, 16, 16, 16),
            box(1, 0, 1, 4, 12, 4), box(12, 0, 1, 15, 12, 4),
            box(1, 0, 12, 4, 12, 15), box(12, 0, 12, 15, 12, 15));

    public enum Kind implements StringRepresentable {
        DRAFTING("drafting"),
        FORESTRY("forestry"),
        MINING("mining"),
        COURIER("courier");

        private static final StringRepresentable.EnumCodec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    private final Kind kind;

    public VillageWorkbench(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    @Override
    protected MapCodec<VillageWorkbench> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return kind == Kind.DRAFTING || kind == Kind.COURIER ? TABLE : Shapes.block();
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        var access = ContainerLevelAccess.create(level, pos);
        return new SimpleMenuProvider((id, inventory, player) -> switch (kind) {
            case DRAFTING, COURIER -> new CartographyTableMenu(id, inventory, access) {
                @Override
                public boolean stillValid(Player user) {
                    return stillValid(access, user, VillageWorkbench.this);
                }
            };
            case FORESTRY -> new CraftingMenu(id, inventory, access) {
                @Override
                public boolean stillValid(Player user) {
                    return stillValid(access, user, VillageWorkbench.this);
                }
            };
            case MINING -> new SmithingMenu(id, inventory, access) {
                @Override
                protected boolean isValidBlock(BlockState current) {
                    return current.is(VillageWorkbench.this);
                }
            };
        }, Component.translatable(getDescriptionId()));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            player.openMenu(getMenuProvider(state, level, pos));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
