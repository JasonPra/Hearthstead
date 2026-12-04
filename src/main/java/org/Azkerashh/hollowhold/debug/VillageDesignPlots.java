// HOLLOWHOLD_REGRESSION_DEBUG — world guard in RegressionDebugWorld, removal map in README.md.
package org.Azkerashh.hollowhold.debug;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.Azkerashh.hollowhold.Hollowhold;

@EventBusSubscriber(modid = Hollowhold.MODID)
public final class VillageDesignPlots {
    private static final List<String> STYLES = List.of("plains", "desert", "savanna", "snowy", "taiga");
    private static final int BLANK_COLUMNS = 5;
    private static final int BLANK_ROWS = 3;
    private static final int PLOT_GAP = 8;
    private static final int FIRST_ROW_EDGE = 24;
    private static final int FIRST_COLUMN_CENTER = 7;
    private static final int BLOCK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private record Plot(String key, BlockPos center, StructureTemplate building, int column, int row, String style) {
    }

    private record Layout(List<Plot> plots, int small, int large, int outer) {
    }

    private VillageDesignPlots() {
    }

    @SubscribeEvent
    public static void populateLoadedPlots(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || level.getGameTime() % 10 != 0
                || !RegressionDebugWorld.isDebugWorld(level)) {
            return;
        }
        var progress = level.getDataStorage().computeIfAbsent(Progress.FACTORY, "hollowhold_debug_design_plots");
        if (progress.layout == null) {
            progress.layout = scanBuildings(level);
        }

        // Build only in loaded chunks and limit each pass. Flying down a column reveals its plots.
        int remaining = 2;
        for (Plot plot : progress.layout.plots()) {
            boolean built = false;
            if (!progress.completed.contains(plot.key())) {
                if (!placeIfLoaded(level, plot, progress.layout)) {
                    continue;
                }
                progress.completed.add(plot.key());
                progress.setDirty();
                built = true;
            }
            // Label existing plots too, without rebuilding them or replacing player blocks.
            String signKey = "signs/" + plot.key();
            if (!progress.completed.contains(signKey) && labelIfLoaded(level, plot, progress.layout.outer())) {
                progress.completed.add(signKey);
                progress.setDirty();
                built = true;
            }
            if (built && --remaining == 0) {
                break;
            }
        }
    }

    private static Layout scanBuildings(ServerLevel level) {
        var manager = level.getStructureManager();
        var ids = manager.listTemplates().filter(VillageDesignPlots::isVillageBuilding).distinct()
                .sorted().toList();
        int small = Integer.MAX_VALUE;
        int large = 0;
        var templates = new LinkedHashMap<ResourceLocation, StructureTemplate>();
        for (ResourceLocation id : ids) {
            StructureTemplate template = manager.get(id).orElseThrow();
            int width = Math.max(template.getSize().getX(), template.getSize().getZ());
            small = Math.min(small, width);
            large = Math.max(large, width);
            templates.put(id, template);
        }
        if (templates.isEmpty()) {
            throw new IllegalStateException("The debug preset could not find vanilla village building templates");
        }

        int outer = large * 2;
        int pitch = outer + PLOT_GAP;
        int floor = level.getMinBuildHeight();
        int firstCenterZ = FIRST_ROW_EDGE + outer / 2;
        int[] rows = new int[STYLES.size()];
        var plots = new ArrayList<Plot>();
        templates.forEach((id, template) -> {
            String style = id.getPath().split("/")[1];
            int column = STYLES.indexOf(style);
            int row = rows[column]++;
            plots.add(new Plot(id.toString(), new BlockPos(FIRST_COLUMN_CENTER + column * pitch,
                    floor, firstCenterZ + row * pitch), template, column + 1, row + 1, style));
        });
        for (int column = 0; column < BLANK_COLUMNS; column++) {
            for (int row = 0; row < BLANK_ROWS; row++) {
                plots.add(new Plot("blank/" + column + "/" + row,
                        new BlockPos(FIRST_COLUMN_CENTER - (column + 1) * pitch,
                                floor, firstCenterZ + row * pitch), null, STYLES.size() + column + 1, row + 1, "blank"));
            }
        }
        return new Layout(List.copyOf(plots), small, large, outer);
    }

    private static boolean isVillageBuilding(ResourceLocation id) {
        String[] parts = id.getPath().split("/");
        if (!id.getNamespace().equals("minecraft") || (parts.length != 4 && parts.length != 5)
                || !parts[0].equals("village") || !STYLES.contains(parts[1])
                || (parts.length == 5 && !parts[2].equals("zombie"))
                || !parts[parts.length - 2].equals("houses")) {
            return false;
        }
        // Vanilla's house pools also contain open farms, pens and standalone decorations.
        String name = parts[parts.length - 1];
        return !name.contains("_farm") && !name.contains("_animal_pen")
                && !name.contains("_accessory") && !name.contains("_meeting_point");
    }

    private static boolean placeIfLoaded(ServerLevel level, Plot plot, Layout layout) {
        BlockPos center = plot.center();
        int margin = layout.outer() / 2 + 1;
        if (!hasLoadedChunks(level, center, margin)) {
            return false;
        }
        drawRing(level, center, layout.outer(), Blocks.WHITE_CONCRETE);
        drawRing(level, center, layout.large(), Blocks.BLUE_CONCRETE);
        drawRing(level, center, layout.small(), Blocks.YELLOW_CONCRETE);
        if (plot.building() == null) {
            return true;
        }

        var size = plot.building().getSize();
        BlockPos origin = center.offset(-size.getX() / 2, 1, -size.getZ() / 2);
        var settings = new StructurePlaceSettings().setIgnoreEntities(true)
                .addProcessor(BlockIgnoreProcessor.STRUCTURE_AND_AIR)
                .addProcessor(JigsawReplacementProcessor.INSTANCE);
        return plot.building().placeInWorld(level, origin, origin, settings,
                RandomSource.create(center.asLong()), Block.UPDATE_CLIENTS);
    }

    private static boolean labelIfLoaded(ServerLevel level, Plot plot, int outerWidth) {
        BlockPos plotSign = plot.center().offset(0, 1, -outerWidth / 2);
        BlockPos columnSign = new BlockPos(plotSign.getX(), plotSign.getY(), FIRST_ROW_EDGE - 4);
        if (!isChunkLoaded(level, plotSign) || (plot.row() == 1 && !isChunkLoaded(level, columnSign))) {
            return false;
        }
        if (plot.row() == 1) {
            placeSign(level, columnSign, List.of("Column " + plot.column(), titleCase(plot.style()),
                    plot.building() == null ? "Design Plots" : "Village Set", "Rows south"));
        }
        placeSign(level, plotSign, plotSignLines(plot));
        return true;
    }

    private static List<String> plotSignLines(Plot plot) {
        var lines = new ArrayList<String>();
        lines.add("C" + plot.column() + " / Row " + plot.row());
        if (plot.building() == null) {
            lines.add("Blank Plot");
            return lines;
        }

        String template = plot.key().substring(plot.key().lastIndexOf('/') + 1)
                .substring(plot.style().length() + 1);
        if (plot.key().contains("/zombie/")) {
            template = "abandoned_" + template;
        }
        String line = "";
        for (String part : template.split("_")) {
            String word = titleCase(part);
            if (!line.isEmpty() && line.length() + 1 + word.length() > 14) {
                lines.add(line);
                line = "";
            }
            line = line.isEmpty() ? word : line + " " + word;
        }
        if (!line.isEmpty()) {
            lines.add(line);
        }
        return lines;
    }

    private static String titleCase(String word) {
        return Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }

    private static boolean isChunkLoaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ())) != null;
    }

    private static void placeSign(ServerLevel level, BlockPos pos, List<String> lines) {
        if (!level.isEmptyBlock(pos)) {
            return;
        }
        level.setBlockAndUpdate(pos, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 8));
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            var text = new SignText();
            for (int i = 0; i < Math.min(4, lines.size()); i++) {
                text = text.setMessage(i, Component.literal(lines.get(i)));
            }
            sign.setText(text, true);
            sign.setText(text, false);
        }
    }

    private static boolean hasLoadedChunks(ServerLevel level, BlockPos center, int margin) {
        for (int x = SectionPos.blockToSectionCoord(center.getX() - margin);
                x <= SectionPos.blockToSectionCoord(center.getX() + margin); x++) {
            for (int z = SectionPos.blockToSectionCoord(center.getZ() - margin);
                    z <= SectionPos.blockToSectionCoord(center.getZ() + margin); z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void drawRing(ServerLevel level, BlockPos center, int width, Block material) {
        int min = -width / 2;
        int max = min + width - 1;
        var state = material.defaultBlockState();
        for (int offset = min; offset <= max; offset++) {
            level.setBlock(center.offset(min, 0, offset), state, BLOCK_FLAGS);
            level.setBlock(center.offset(max, 0, offset), state, BLOCK_FLAGS);
            level.setBlock(center.offset(offset, 0, min), state, BLOCK_FLAGS);
            level.setBlock(center.offset(offset, 0, max), state, BLOCK_FLAGS);
        }
    }

    private static final class Progress extends SavedData {
        private static final Factory<Progress> FACTORY = new Factory<>(Progress::new, Progress::load);
        private final Set<String> completed = new HashSet<>();
        private Layout layout;

        private static Progress load(CompoundTag tag, HolderLookup.Provider registries) {
            var progress = new Progress();
            for (Tag entry : tag.getList("completed", Tag.TAG_STRING)) {
                progress.completed.add(entry.getAsString());
            }
            return progress;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var entries = new ListTag();
            completed.stream().sorted().map(StringTag::valueOf).forEach(entries::add);
            tag.put("completed", entries);
            return tag;
        }
    }
}
