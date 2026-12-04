package org.azkerashh.hearthstead.block;

import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.azkerashh.hearthstead.Hearthstead;

public final class VillageWorkstations {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Hearthstead.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Hearthstead.MODID);
    private static final DeferredRegister<PoiType> JOB_SITES = DeferredRegister.create(Registries.POINT_OF_INTEREST_TYPE,
            Hearthstead.MODID);

    public static final DeferredBlock<VillageWorkbench> DRAFTING_TABLE = workbench("drafting_table", VillageWorkbench.Kind.DRAFTING);
    public static final DeferredBlock<VillageWorkbench> FORESTER_WORKBENCH = workbench("forester_workbench", VillageWorkbench.Kind.FORESTRY);
    public static final DeferredBlock<VillageWorkbench> MINERS_BENCH = workbench("miners_bench", VillageWorkbench.Kind.MINING);
    public static final DeferredBlock<VillageWorkbench> COURIER_DISPATCH_DESK = workbench("courier_dispatch_desk", VillageWorkbench.Kind.COURIER);
    public static final DeferredBlock<BarrelBlock> GUARD_POST = registerBlock("guard_post", BarrelBlock::new);
    public static final DeferredBlock<GravelSieveBlock> GRAVEL_SIEVE = registerBlock("gravel_sieve", GravelSieveBlock::new);
    public static final DeferredBlock<ChestBlock> JAIL_EVIDENCE_CHEST = registerBlock("jail_evidence_chest",
            properties -> new ChestBlock(properties, () -> BlockEntityType.CHEST));
    public static final DeferredBlock<BarrelBlock> MERCHANT_STOCK_CHEST = registerBlock("merchant_stock_chest", BarrelBlock::new);
    public static final DeferredBlock<PrisonBunk> PRISON_BUNK = registerBlock("prison_bunk", PrisonBunk::new);

    static {
        for (var block : List.of(DRAFTING_TABLE, FORESTER_WORKBENCH, MINERS_BENCH, COURIER_DISPATCH_DESK, GUARD_POST)) {
            JOB_SITES.register(block.getId().getPath(),
                    () -> new PoiType(Set.copyOf(block.get().getStateDefinition().getPossibleStates()), 1, 1));
        }
    }

    private VillageWorkstations() {
    }

    private static DeferredBlock<VillageWorkbench> workbench(String id, VillageWorkbench.Kind kind) {
        return registerBlock(id, properties -> new VillageWorkbench(kind, properties));
    }

    private static <T extends Block> DeferredBlock<T> registerBlock(String id, Function<BlockBehaviour.Properties, T> factory) {
        var block = BLOCKS.registerBlock(id, factory, BlockBehaviour.Properties.of()
                .mapColor(MapColor.WOOD).strength(2.5F).sound(SoundType.WOOD).noOcclusion());
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    public static void addCreativeItems(CreativeModeTab.Output output) {
        ITEMS.getEntries().forEach(item -> output.accept(item.get()));
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        JOB_SITES.register(modBus);
        modBus.addListener(VillageWorkstations::registerContainerBlocks);
    }

    // Reuse vanilla persistence, menus, and lid animation for our storage blocks.
    private static void registerContainerBlocks(BlockEntityTypeAddBlocksEvent event) {
        event.modify(BlockEntityType.CHEST, JAIL_EVIDENCE_CHEST.get());
        event.modify(BlockEntityType.BARREL, MERCHANT_STOCK_CHEST.get(), GUARD_POST.get());
    }
}
