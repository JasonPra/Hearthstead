package org.Azkerashh.hollowhold;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.Azkerashh.hollowhold.block.GravelPathBlock;
import org.Azkerashh.hollowhold.entity.HollowholdVillagers;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;

/** Registers Hollowhold blocks, items, and creative tabs on the mod event bus. */
public final class HollowholdContent {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Hollowhold.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Hollowhold.MODID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Hollowhold.MODID);

    public static final DeferredBlock<GravelPathBlock> GRAVEL_PATH = BLOCKS.registerBlock(
            "gravel_path", GravelPathBlock::new, BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(0.6F)
                    .sound(SoundType.GRAVEL));
    public static final DeferredItem<BlockItem> GRAVEL_PATH_ITEM = ITEMS.registerSimpleBlockItem(GRAVEL_PATH);

    private static final DeferredItem<DeferredSpawnEggItem> MALE_VILLAGER_EGG = ITEMS.register(
            "male_villager_spawn_egg", () -> new DeferredSpawnEggItem(
                    HollowholdVillagers.MALE, 0x694A32, 0x6B8160, new Item.Properties()));
    private static final DeferredItem<DeferredSpawnEggItem> FEMALE_VILLAGER_EGG = ITEMS.register(
            "female_villager_spawn_egg", () -> new DeferredSpawnEggItem(
                    HollowholdVillagers.FEMALE, 0x694A32, 0xAF8069, new Item.Properties()));

    private static final DeferredItem<DeferredSpawnEggItem> BOY_EGG = ITEMS.register(
            "villager_boy_spawn_egg", () -> new DeferredSpawnEggItem(
                    HollowholdVillagers.BOY, 0x4D8797, 0xD9C79D, new Item.Properties()));
    private static final DeferredItem<DeferredSpawnEggItem> GIRL_EGG = ITEMS.register(
            "villager_girl_spawn_egg", () -> new DeferredSpawnEggItem(
                    HollowholdVillagers.GIRL, 0x975945, 0xD9C79D, new Item.Properties()));

    // Resolve the registered item when Minecraft builds the tab.
    static {
        TABS.register("hollowhold", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.hollowhold"))
                .icon(() -> GRAVEL_PATH_ITEM.get().getDefaultInstance())
                .displayItems((parameters, output) -> {
                    output.accept(GRAVEL_PATH_ITEM.get());
                    output.accept(MALE_VILLAGER_EGG.get());
                    output.accept(FEMALE_VILLAGER_EGG.get());
                    output.accept(BOY_EGG.get());
                    output.accept(GIRL_EGG.get());
                })
                .build());
    }

    private HollowholdContent() {
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
    }
}
