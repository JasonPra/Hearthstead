package org.Azkerashh.hearthstead.entity;

import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;

public enum VillagerRegion {
    STANDARD,
    DESERT,
    TROPICAL,
    WINTER;

    public static VillagerRegion fromBiome(Holder<Biome> biome) {
        float temperature = biome.value().getBaseTemperature();
        if (temperature < 0.25F) {
            return WINTER;
        }
        if (temperature >= 0.85F && !biome.value().hasPrecipitation()) {
            return DESERT;
        }
        return biome.is(BiomeTags.IS_JUNGLE) || temperature >= 0.95F ? TROPICAL : STANDARD;
    }

    static VillagerRegion fromName(String name) {
        for (VillagerRegion region : values()) {
            if (region.name().equals(name)) {
                return region;
            }
        }
        return STANDARD;
    }
}
