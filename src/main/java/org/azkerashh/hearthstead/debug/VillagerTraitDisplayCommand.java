// HEARTHSTEAD_REGRESSION_DEBUG — removal map in README.md under Regression debug world.
package org.azkerashh.hearthstead.debug;

import java.util.Locale;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display.TextDisplay;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.azkerashh.hearthstead.Hearthstead;
import org.azkerashh.hearthstead.entity.HearthsteadVillager;
import org.azkerashh.hearthstead.entity.VillagerFamilyTree;
import org.azkerashh.hearthstead.entity.VillagerGenetics;

@EventBusSubscriber(modid = Hearthstead.MODID)
public final class VillagerTraitDisplayCommand {
    private static final String DISPLAY_TAG = "hearthstead_trait_debug";
    private static final int RANGE = 24;

    private VillagerTraitDisplayCommand() {
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("villagertraits")
                .requires(source -> RegressionDebugWorld.isDebugWorld(source.getLevel()))
                .executes(context -> toggle(context.getSource())));
    }

    @SubscribeEvent
    public static void removeLabelsOnReload(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getEntity() instanceof TextDisplay
                && event.getEntity().getTags().contains(DISPLAY_TAG)) {
            event.setCanceled(true);
        }
    }

    private static int toggle(CommandSourceStack source) {
        var level = source.getLevel();
        AABB area = new AABB(source.getPosition(), source.getPosition()).inflate(RANGE);
        var labels = level.getEntitiesOfClass(TextDisplay.class, area, display -> display.getTags().contains(DISPLAY_TAG));
        if (!labels.isEmpty()) {
            labels.forEach(TextDisplay::discard);
            source.sendSuccess(() -> Component.literal("Hidden nearby villager traits."), false);
            return labels.size();
        }

        var tree = VillagerFamilyTree.get(level);
        int count = 0;
        for (var villager : level.getEntitiesOfClass(HearthsteadVillager.class, area)) {
            var genetics = tree.find(villager.getUUID()).orElse(null);
            if (genetics != null && placeLabel(level, villager, describe(level, tree, villager, genetics))) {
                count++;
            }
        }
        int displayed = count;
        source.sendSuccess(() -> Component.literal("Showing traits for " + displayed + " nearby villagers."), false);
        return count;
    }

    private static boolean placeLabel(ServerLevel level, HearthsteadVillager villager, Component text) {
        TextDisplay display = EntityType.TEXT_DISPLAY.create(level);
        if (display == null) {
            return false;
        }
        // Text displays use vanilla render settings and are discarded if read from a save.
        var data = new CompoundTag();
        data.putString("text", Component.Serializer.toJson(text, level.registryAccess()));
        data.putString("billboard", "center");
        data.putString("alignment", "center");
        data.putInt("line_width", 125);
        data.putInt("background", 0xA0181410);
        data.putBoolean("shadow", true);
        display.load(data);
        display.addTag(DISPLAY_TAG);
        display.setPos(villager.getX(), villager.getBoundingBox().maxY + 0.22, villager.getZ());
        return level.addFreshEntity(display);
    }

    private static Component describe(ServerLevel level, VillagerFamilyTree tree,
            HearthsteadVillager villager, VillagerGenetics genetics) {
        var appearance = villager.appearance();
        var text = new StringBuilder(identity(level, villager.getUUID()))
                .append("\n").append(villager.region().name().toLowerCase(Locale.ROOT))
                .append("\nVisible ").append(traits(appearance.skin(), appearance.eyes(), appearance.hair()));
        if (genetics.parentOne() == null && genetics.parentTwo() == null) {
            text.append("\nFounder alleles")
                    .append("\nA ").append(traits(genetics.first().skin(), genetics.first().eyes(), genetics.first().hair()))
                    .append("\nB ").append(traits(genetics.second().skin(), genetics.second().eyes(), genetics.second().hair()));
        } else {
            appendParent(text, level, tree, genetics.parentOne(), genetics.first());
            appendParent(text, level, tree, genetics.parentTwo(), genetics.second());
        }
        return Component.literal(text.toString());
    }

    private static void appendParent(StringBuilder text, ServerLevel level, VillagerFamilyTree tree,
            UUID parent, VillagerGenetics.Traits contribution) {
        text.append("\nFrom ").append(identity(level, parent))
                .append("\n").append(traits(contribution.skin(), contribution.eyes(), contribution.hair()));
        if (parent != null) {
            tree.find(parent).filter(node -> node.parentOne() != null || node.parentTwo() != null).ifPresent(node ->
                    text.append("\nGrandparents ").append(id(node.parentOne())).append(" / ").append(id(node.parentTwo())));
        }
    }

    private static String identity(ServerLevel level, UUID individual) {
        var entity = individual == null ? null : level.getEntity(individual);
        return entity == null ? id(individual) : entity.getName().getString() + " #" + id(individual);
    }

    private static String id(UUID individual) {
        return individual == null ? "unknown" : individual.toString().substring(0, 8);
    }

    private static String traits(int skin, int eyes, int hair) {
        return "Skin " + (skin + 1) + " · Eyes " + (eyes + 1) + " · Hair " + (hair + 1);
    }
}
