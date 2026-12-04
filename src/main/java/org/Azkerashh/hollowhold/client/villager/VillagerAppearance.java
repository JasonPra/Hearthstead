package org.Azkerashh.hollowhold.client.villager;

/** Cosmetic variation is persisted independently of profession, grade and combat statistics. */
public record VillagerAppearance(boolean female, int skin, int eyes, int hair) {
    public static final int SKINS = 6, EYES = 6, HAIR = 5;

    public VillagerAppearance {
        skin = Math.floorMod(skin, SKINS);
        eyes = Math.floorMod(eyes, EYES);
        hair = Math.floorMod(hair, HAIR);
    }

    public int packed() {
        return (female ? 1 : 0) | skin << 1 | eyes << 4 | hair << 7;
    }

    public static VillagerAppearance unpack(int packed) {
        return new VillagerAppearance(
                (packed & 1) != 0, (packed >> 1) & 7, (packed >> 4) & 7, (packed >> 7) & 7);
    }

    public static VillagerAppearance seeded(int seed) {
        var random =
                new java.util.Random(
                        (Integer.toUnsignedLong(seed) ^ 0x9E3779B97F4A7C15L) * 0xBF58476D1CE4E5B9L);
        return new VillagerAppearance(
                random.nextBoolean(),
                random.nextInt(SKINS),
                random.nextInt(EYES),
                random.nextInt(HAIR));
    }
}
