package org.Azkerashh.hearthstead.client.villager;

import org.Azkerashh.hearthstead.entity.VillagerAppearance;

/** Cosmetic palettes keep hair visibly separate from the selected complexion. */
public final class VillagerPalette {
    private static final int[] SKIN = {0xf0d1b0, 0xdab08c, 0xc18d65, 0x9e694b, 0x774a35, 0x503326};
    private static final int[] HAIR = {0x171619, 0x623e26, 0xb89753, 0x7b2d19, 0x919494};

    public static int skin(VillagerAppearance appearance) {
        return SKIN[appearance.skin()];
    }

    public static int hair(VillagerAppearance appearance) {
        int skin = skin(appearance), hair = HAIR[appearance.hair()];
        if (distanceSquared(skin, hair) < 60 * 60) { hair = HAIR[0]; }
        return hair;
    }

    public static int distanceSquared(int a, int b) {
        int r = (a >> 16 & 255) - (b >> 16 & 255),
                g = (a >> 8 & 255) - (b >> 8 & 255),
                blue = (a & 255) - (b & 255);
        return r * r + g * g + blue * blue;
    }

    private VillagerPalette() {}
}
