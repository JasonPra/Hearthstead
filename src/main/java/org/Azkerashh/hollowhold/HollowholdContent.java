package org.Azkerashh.hollowhold;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.Azkerashh.hollowhold.block.GravelPathBlock;
import org.Azkerashh.hollowhold.worldgen.VillageFoundations;
import org.Azkerashh.hollowhold.worldgen.VillageStairs;

/** Registers Hollowhold blocks, items, and creative tabs on the mod event bus. */
public final class HollowholdContent {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Hollowhold.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Hollowhold.MODID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Hollowhold.MODID);

    private static final DeferredRegister<StructurePieceType> STRUCTURE_PIECES =
            DeferredRegister.create(Registries.STRUCTURE_PIECE, Hollowhold.MODID);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> VILLAGE_STAIRS =
            STRUCTURE_PIECES.register("village_stairs", () -> (StructurePieceType.ContextlessType) VillageStairs::new);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> VILLAGE_FOUNDATIONS =
            STRUCTURE_PIECES.register("village_foundations", () -> (StructurePieceType.ContextlessType) VillageFoundations::new);

    public static final DeferredBlock<GravelPathBlock> GRAVEL_PATH = BLOCKS.registerBlock(
            "gravel_path", GravelPathBlock::new, BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(0.6F)
                    .sound(SoundType.GRAVEL));
    public static final DeferredItem<BlockItem> GRAVEL_PATH_ITEM = ITEMS.registerSimpleBlockItem(GRAVEL_PATH);

    // Resolve the registered item when Minecraft builds the tab.
    static {
        TABS.register("hollowhold", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.hollowhold"))
                .icon(() -> GRAVEL_PATH_ITEM.get().getDefaultInstance())
                .displayItems((parameters, output) -> output.accept(GRAVEL_PATH_ITEM.get()))
                .build());
    }

    private HollowholdContent() {
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
        STRUCTURE_PIECES.register(modBus);
    }
}
