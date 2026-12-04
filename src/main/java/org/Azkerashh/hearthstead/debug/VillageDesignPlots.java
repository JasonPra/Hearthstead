// HEARTHSTEAD_REGRESSION_DEBUG — world guard in RegressionDebugWorld, removal map in README.md.
package org.Azkerashh.hearthstead.debug;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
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
import org.Azkerashh.hearthstead.Hearthstead;

@EventBusSubscriber(modid = Hearthstead.MODID)
public final class VillageDesignPlots {
    private static final List<String> STYLES = List.of("plains", "desert", "savanna", "snowy", "taiga");
    private static final int PLOT_GAP = 8;
    private static final int FIRST_ROW_EDGE = 24;
    private static final int FIRST_COLUMN_CENTER = 7;
    private static final int COMPATIBILITY_SIGN_COLUMNS = 10;
    private static final int COMPATIBILITY_SIGN_SPACING = 3;
    private static final int SIGN_LINE_LENGTH = 14;
    private static final int BLOCK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private record Plot(String key, BlockPos center, StructureTemplate building, int column, int row, String style, boolean columnStart) {
    }

    private record GallerySign(BlockPos pos, List<String> lines) {
    }

    private record Layout(List<Plot> plots, int small, int large, int outer,
            List<GallerySign> gallerySigns, Map<Long, List<BlockPos>> familyOutlines) {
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
        var progress = level.getDataStorage().computeIfAbsent(Progress.FACTORY, "hearthstead_debug_design_plots");
        if (progress.layout == null) {
            progress.layout = scanBuildings(level, progress.grouped);
        }

        int signBudget = 8;
        for (var sign : progress.layout.gallerySigns()) {
            String key = "compatibility/" + sign.pos().asLong();
            if (!progress.completed.contains(key) && isChunkLoaded(level, sign.pos())) {
                placeSign(level, sign.pos(), sign.lines());
                progress.completed.add(key);
                progress.setDirty();
                if (--signBudget == 0) {
                    break;
                }
            }
        }

        int outlineBudget = 4;
        for (var outline : progress.layout.familyOutlines().entrySet()) {
            long chunk = outline.getKey();
            String key = "family_outline/" + chunk;
            if (!progress.completed.contains(key)
                    && level.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk)) != null) {
                var yellow = Blocks.YELLOW_CONCRETE.defaultBlockState();
                for (BlockPos pos : outline.getValue()) {
                    if (level.getBlockState(pos).is(Blocks.BEDROCK)) {
                        level.setBlock(pos, yellow, BLOCK_FLAGS);
                    }
                }
                progress.completed.add(key);
                progress.setDirty();
                if (--outlineBudget == 0) {
                    break;
                }
            }
        }

        // Build only in loaded chunks and limit each pass. Flying down a column reveals its plots.
        int remaining = 2;
        for (Plot plot : progress.layout.plots()) {
            boolean built = false;
            if (!progress.completed.contains(plot.key())) {
                if (!placeIfLoaded(level, plot, progress.layout, progress.grouped)) {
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

    private static Layout scanBuildings(ServerLevel level, boolean grouped) {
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
        var plots = new ArrayList<Plot>();
        var signs = new ArrayList<>(scanVillageCompatibility(level, floor, pitch));
        var outlines = new LinkedHashMap<Long, List<BlockPos>>();
        var startedColumns = new boolean[STYLES.size()];
        int townHallRow;
        if (grouped) {
            // Reserve one band per building type. Every column starts that type on the same row.
            var families = templates.keySet().stream().collect(Collectors.groupingBy(
                    VillageDesignPlots::buildingFamily, TreeMap::new, Collectors.toList()));
            int firstRow = 0;
            for (var family : families.entrySet()) {
                var rows = new int[STYLES.size()];
                for (var id : family.getValue()) {
                    int column = STYLES.indexOf(styleOf(id));
                    plots.add(makePlot(id, templates.get(id), column, firstRow + rows[column]++,
                            floor, firstCenterZ, pitch, startedColumns));
                }
                int familyDepth = Arrays.stream(rows).max().orElseThrow();
                int north = firstCenterZ + firstRow * pitch - outer / 2 - 2;
                int south = firstCenterZ + (firstRow + familyDepth - 1) * pitch + outer / 2 + 1;
                int west = FIRST_COLUMN_CENTER - outer / 2 - 2;
                int east = FIRST_COLUMN_CENTER + (STYLES.size() - 1) * pitch + outer / 2 + 1;
                addFamilyOutline(outlines, floor, west, east, north, south);
                var name = Arrays.stream(family.getKey().split("_"))
                        .map(VillageDesignPlots::titleCase).collect(Collectors.joining(" "));
                signs.add(new GallerySign(new BlockPos(FIRST_COLUMN_CENTER, floor + 1, north),
                        List.of("Building Family", name, "Yellow Outline")));
                firstRow += familyDepth;
            }
            townHallRow = firstRow;
        } else {
            // Keep coordinates from earlier gallery saves so existing builds stay put.
            var rows = new int[STYLES.size()];
            templates.forEach((id, template) -> {
                int column = STYLES.indexOf(styleOf(id));
                plots.add(makePlot(id, template, column, rows[column]++, floor,
                        firstCenterZ, pitch, startedColumns));
            });
            townHallRow = Arrays.stream(rows).max().orElseThrow();
        }

        // Append design copies so their placement and saved progress are independent of the library plots.
        for (int column = 0; column < STYLES.size(); column++) {
            String style = STYLES.get(column);
            var libraryId = ResourceLocation.withDefaultNamespace("village/" + style + "/houses/" + style + "_library_1");
            var library = templates.get(libraryId);
            if (library == null) {
                continue;
            }
            var plotId = ResourceLocation.fromNamespaceAndPath(Hearthstead.MODID,
                    "design/" + style + "/" + style + "_town_hall_starter");
            plots.add(makePlot(plotId, library, column, townHallRow, floor, firstCenterZ, pitch, startedColumns));
        }
        int starterNorth = firstCenterZ + townHallRow * pitch - outer / 2 - 2;
        addFamilyOutline(outlines, floor, FIRST_COLUMN_CENTER - outer / 2 - 2,
                FIRST_COLUMN_CENTER + (STYLES.size() - 1) * pitch + outer / 2 + 1,
                starterNorth, starterNorth + outer + 3);
        signs.add(new GallerySign(new BlockPos(FIRST_COLUMN_CENTER, floor + 1, starterNorth),
                List.of("Town Hall", "Starter Plots", "Library Copies")));
        return new Layout(List.copyOf(plots), small, large, outer, List.copyOf(signs), outlines);
    }

    private static Plot makePlot(ResourceLocation id, StructureTemplate template, int column, int row,
            int floor, int firstCenterZ, int pitch, boolean[] startedColumns) {
        boolean columnStart = !startedColumns[column];
        startedColumns[column] = true;
        return new Plot(id.toString(), new BlockPos(FIRST_COLUMN_CENTER + column * pitch,
                floor, firstCenterZ + row * pitch), template, column + 1, row + 1, styleOf(id), columnStart);
    }

    private static String styleOf(ResourceLocation id) {
        return id.getPath().split("/")[1];
    }

    private static String buildingFamily(ResourceLocation id) {
        String path = id.getPath();
        String name = path.substring(path.lastIndexOf('/') + 1 + styleOf(id).length() + 1).replaceFirst("_[0-9]+$", "");
        return switch (name) {
            case "armorer_house" -> "armorer";
            case "butchers_shop" -> "butcher_shop";
            case "cartographer_house" -> "cartographer";
            case "fisher_cottage" -> "fisher";
            case "fletcher_house" -> "fletcher";
            case "masons_house" -> "mason";
            case "shepherd_house", "shepherds_house" -> "shepherd";
            case "weapon_smith" -> "weaponsmith";
            default -> name;
        };
    }

    private static void addFamilyOutline(Map<Long, List<BlockPos>> outlines,
            int y, int west, int east, int north, int south) {
        for (int x = west; x <= east; x++) {
            addOutlineBlock(outlines, new BlockPos(x, y, north));
            addOutlineBlock(outlines, new BlockPos(x, y, south));
        }
        for (int z = north + 1; z < south; z++) {
            addOutlineBlock(outlines, new BlockPos(west, y, z));
            addOutlineBlock(outlines, new BlockPos(east, y, z));
        }
    }

    private static void addOutlineBlock(Map<Long, List<BlockPos>> outlines, BlockPos pos) {
        outlines.computeIfAbsent(ChunkPos.asLong(pos), ignored -> new ArrayList<>()).add(pos);
    }

    private static List<GallerySign> scanVillageCompatibility(ServerLevel level, int floor, int pitch) {
        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var signs = new ArrayList<GallerySign>();
        for (int column = 0; column < STYLES.size(); column++) {
            String style = STYLES.get(column);
            int centerX = FIRST_COLUMN_CENTER + column * pitch;
            int firstSignZ = FIRST_ROW_EDGE - 7;
            int signY = floor + 1;
            var structure = structures.get(ResourceLocation.withDefaultNamespace("village_" + style));
            var biomesByNamespace = new TreeMap<String, List<ResourceLocation>>();
            if (structure != null) {
                // Use the resolved biome set, including nested tags and additions from loaded packs.
                structure.biomes().stream().flatMap(holder -> holder.unwrapKey().stream())
                        .map(ResourceKey::location).sorted()
                        .forEach(id -> biomesByNamespace.computeIfAbsent(id.getNamespace(), ignored -> new ArrayList<>()).add(id));
            }

            int biomeCount = biomesByNamespace.values().stream().mapToInt(List::size).sum();
            String status = structure == null ? "Set unavailable" : biomeCount + " eligible biomes";
            signs.add(new GallerySign(new BlockPos(centerX, signY, FIRST_ROW_EDGE - 5),
                    List.of("Column " + (column + 1), titleCase(style) + " Village", status, "Biome signs")));
            var labels = new ArrayList<List<String>>();
            biomesByNamespace.forEach((namespace, biomes) -> {
                labels.add(List.of(biomeSourceName(namespace), "Biome source", biomes.size() + " eligible"));
                for (ResourceLocation biome : biomes) {
                    addBiomeIdLabels(labels, biome.toString());
                }
            });

            // Wrap within the width of this village column and grow north into the approach.
            for (int index = 0; index < labels.size(); index++) {
                int x = centerX - 13 + index % COMPATIBILITY_SIGN_COLUMNS * COMPATIBILITY_SIGN_SPACING;
                int z = firstSignZ - index / COMPATIBILITY_SIGN_COLUMNS * COMPATIBILITY_SIGN_SPACING;
                signs.add(new GallerySign(new BlockPos(x, signY, z), labels.get(index)));
            }
        }
        return List.copyOf(signs);
    }

    private static String biomeSourceName(String namespace) {
        return switch (namespace) {
            case "minecraft" -> "Minecraft";
            case "biomesoplenty" -> "Biomes O' Plenty";
            case "terralith" -> "Terralith";
            default -> namespace.substring(0, Math.min(namespace.length(), SIGN_LINE_LENGTH));
        };
    }

    private static void addBiomeIdLabels(List<List<String>> labels, String id) {
        var lines = new ArrayList<String>(4);
        // Keep the namespace intact when it fits and prefer wrapping after separators.
        int colon = id.indexOf(':');
        int start = 0;
        while (start < id.length()) {
            int end = Math.min(start + SIGN_LINE_LENGTH, id.length());
            if (colon >= start && colon < end) {
                end = colon + 1;
            } else if (end < id.length()) {
                int separator = Math.max(id.lastIndexOf('_', end - 1), id.lastIndexOf('/', end - 1));
                if (separator > start) {
                    end = separator + 1;
                }
            }
            lines.add(id.substring(start, end));
            if (lines.size() == 4 || end == id.length()) {
                labels.add(List.copyOf(lines));
                lines.clear();
            }
            start = end;
        }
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

    private static boolean placeIfLoaded(ServerLevel level, Plot plot, Layout layout, boolean grouped) {
        BlockPos center = plot.center();
        int margin = layout.outer() / 2 + 1;
        if (!hasLoadedChunks(level, center, margin)) {
            return false;
        }
        drawRing(level, center, layout.outer(), Blocks.WHITE_CONCRETE);
        drawRing(level, center, layout.large(), Blocks.BLUE_CONCRETE);
        drawRing(level, center, layout.small(), grouped ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.YELLOW_CONCRETE);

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
        if (!isChunkLoaded(level, plotSign) || (plot.columnStart() && !isChunkLoaded(level, columnSign))) {
            return false;
        }
        if (plot.columnStart()) {
            placeSign(level, columnSign, List.of("Column " + plot.column(), titleCase(plot.style()),
                    "Village Set", "Rows south"));
        }
        placeSign(level, plotSign, plotSignLines(plot));
        return true;
    }

    private static List<String> plotSignLines(Plot plot) {
        var lines = new ArrayList<String>();
        lines.add("C" + plot.column() + " / Row " + plot.row());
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
        private boolean grouped = true;

        private static Progress load(CompoundTag tag, HolderLookup.Provider registries) {
            var progress = new Progress();
            for (Tag entry : tag.getList("completed", Tag.TAG_STRING)) {
                progress.completed.add(entry.getAsString());
            }
            progress.grouped = tag.contains("Grouped", Tag.TAG_BYTE)
                    ? tag.getBoolean("Grouped")
                    : progress.completed.stream().noneMatch(key -> key.startsWith("minecraft:village/"));
            return progress;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var entries = new ListTag();
            completed.stream().sorted().map(StringTag::valueOf).forEach(entries::add);
            tag.put("completed", entries);
            tag.putBoolean("Grouped", grouped);
            return tag;
        }
    }
}
