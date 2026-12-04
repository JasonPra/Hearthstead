package org.Azkerashh.hearthstead.entity;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

/** A family-tree node with two inherited values per trait and links to its parents. */
public record VillagerGenetics(Traits first, Traits second, @Nullable UUID parentOne, @Nullable UUID parentTwo) {
    public record Traits(int skin, int eyes, int hair) {
        public Traits {
            skin = Math.floorMod(skin, VillagerAppearance.SKINS);
            eyes = Math.floorMod(eyes, VillagerAppearance.EYES);
            hair = Math.floorMod(hair, VillagerAppearance.HAIR);
        }

        private CompoundTag save() {
            var tag = new CompoundTag();
            tag.putInt("Skin", skin);
            tag.putInt("Eyes", eyes);
            tag.putInt("Hair", hair);
            return tag;
        }

        private static Traits load(CompoundTag tag) {
            return new Traits(tag.getInt("Skin"), tag.getInt("Eyes"), tag.getInt("Hair"));
        }
    }

    public static VillagerGenetics founder(float temperature, UUID individual) {
        var random = randomFor(individual);
        return new VillagerGenetics(founderTraits(temperature, random), founderTraits(temperature, random), null, null);
    }

    public static VillagerGenetics inherit(UUID individual, UUID parentOne, VillagerGenetics firstParent,
            UUID parentTwo, VillagerGenetics secondParent) {
        var random = randomFor(individual);
        return new VillagerGenetics(firstParent.passTraits(random), secondParent.passTraits(random), parentOne, parentTwo);
    }

    public VillagerAppearance appearance(UUID individual, boolean female) {
        var random = RandomSource.create(individual.getMostSignificantBits() ^ Long.rotateLeft(individual.getLeastSignificantBits(), 23));
        // An additive shade and independently expressed eye and hair alleles keep siblings varied.
        int skin = (first.skin() + second.skin() + random.nextInt(2)) / 2;
        return new VillagerAppearance(female, skin, random.nextBoolean() ? first.eyes() : second.eyes(),
                random.nextBoolean() ? first.hair() : second.hair());
    }

    private Traits passTraits(RandomSource random) {
        return new Traits(random.nextBoolean() ? first.skin() : second.skin(),
                random.nextBoolean() ? first.eyes() : second.eyes(),
                random.nextBoolean() ? first.hair() : second.hair());
    }

    private static Traits founderTraits(float temperature, RandomSource random) {
        // Temperature gradually changes the odds. Every shade remains possible in every climate.
        float warmth = Mth.clamp((temperature - 0.65F) / 1.2F, -1, 1);
        int skin = random.nextInt(VillagerAppearance.SKINS);
        if (random.nextFloat() < Math.abs(warmth) * 0.85F) {
            int other = random.nextInt(VillagerAppearance.SKINS);
            skin = warmth > 0 ? Math.max(skin, other) : Math.min(skin, other);
        }
        int eyes = random.nextInt(VillagerAppearance.EYES);
        if (random.nextFloat() < Math.abs(warmth) * 0.28F) {
            eyes = warmth > 0 ? (random.nextBoolean() ? 2 : 5) : random.nextInt(2);
        }
        return new Traits(skin, eyes, random.nextInt(VillagerAppearance.HAIR));
    }

    private static RandomSource randomFor(UUID individual) {
        return RandomSource.create(individual.getMostSignificantBits() ^ individual.getLeastSignificantBits());
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.put("First", first.save());
        tag.put("Second", second.save());
        if (parentOne != null) {
            tag.putUUID("ParentOne", parentOne);
        }
        if (parentTwo != null) {
            tag.putUUID("ParentTwo", parentTwo);
        }
        return tag;
    }

    public static VillagerGenetics load(CompoundTag tag) {
        return new VillagerGenetics(Traits.load(tag.getCompound("First")), Traits.load(tag.getCompound("Second")),
                tag.hasUUID("ParentOne") ? tag.getUUID("ParentOne") : null,
                tag.hasUUID("ParentTwo") ? tag.getUUID("ParentTwo") : null);
    }
}
