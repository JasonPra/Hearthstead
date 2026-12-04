package org.azkerashh.hearthstead.entity;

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

}
