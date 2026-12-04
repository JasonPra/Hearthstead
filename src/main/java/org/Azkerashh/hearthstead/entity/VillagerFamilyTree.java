package org.Azkerashh.hearthstead.entity;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Keeps ancestry available after parents die, unload, or move to another dimension. */
public final class VillagerFamilyTree extends SavedData {
    private static final Factory<VillagerFamilyTree> FACTORY =
            new Factory<>(VillagerFamilyTree::new, VillagerFamilyTree::load);
    private final Map<UUID, VillagerGenetics> individuals = new HashMap<>();

    public static VillagerFamilyTree get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, "hearthstead_villager_family_tree");
    }

    public Optional<VillagerGenetics> find(UUID individual) {
        return Optional.ofNullable(individuals.get(individual));
    }

    void record(UUID individual, VillagerGenetics genetics) {
        if (!genetics.equals(individuals.put(individual, genetics))) {
            setDirty();
        }
    }

    private static VillagerFamilyTree load(CompoundTag tag, HolderLookup.Provider registries) {
        var tree = new VillagerFamilyTree();
        CompoundTag nodes = tag.getCompound("Individuals");
        for (String id : nodes.getAllKeys()) {
            tree.individuals.put(UUID.fromString(id), VillagerGenetics.load(nodes.getCompound(id)));
        }
        return tree;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var nodes = new CompoundTag();
        individuals.forEach((id, genetics) -> nodes.put(id.toString(), genetics.save()));
        tag.put("Individuals", nodes);
        return tag;
    }
}
