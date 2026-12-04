package org.Azkerashh.hollowhold.client.villager;

import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/** Shaded material atlases retain their highlights while skin, hair and eyes vary independently. */
public final class VillagerTextures {
    private static final Map<String, ResourceLocation> CACHE = new LinkedHashMap<>(32, .75f, true);

    private static final int[] EYES = {0x506d7b, 0x5c7550, 0x614332, 0x96825d, 0x717575, 0x382e29};

    public static ResourceLocation texture(
            VillagerModel.Role role, VillagerAppearance appearance) {
        var name = role.name().toLowerCase(Locale.ROOT) + "/" + appearance.packed();
        var existing = CACHE.get(name);
        if (existing != null) {
            return existing;
        }
        var resource =
                ResourceLocation.fromNamespaceAndPath(
                        "hollowhold",
                        "textures/entity/villager/"
                                + role.name().toLowerCase(Locale.ROOT)
                                + ".png");
        var manager = Minecraft.getInstance().getTextureManager();
        try (var stream = Minecraft.getInstance().getResourceManager().open(resource);
                var maskStream =
                        Minecraft.getInstance()
                                .getResourceManager()
                                .open(
                                        ResourceLocation.parse(
                                                "hollowhold:textures/entity/villager/material_mask.png"));
                var mask = NativeImage.read(maskStream)) {
            var image = NativeImage.read(stream);
            for (int y = 0; y < 128; y++) {
                for (int x = 0; x < 128; x++) {
                    int m = mask.getPixelRGBA(x, y);
                    int color =
                            (m & 255) > 0
                                    ? VillagerPalette.skin(appearance)
                                    : ((m >> 8) & 255) > 0
                                            ? VillagerPalette.hair(appearance)
                                            : -1;
                    if (color != -1) {
                        image.setPixelRGBA(x, y, shade(color, image.getPixelRGBA(x, y) & 255));
                    }
                }
            }
            for (int x : new int[] {10, 13}) {
                image.setPixelRGBA(x, 11, shade(EYES[appearance.eyes()], 255));
                image.setPixelRGBA(x, 10, shade(VillagerPalette.hair(appearance), 190));
            }
            image.setPixelRGBA(11, 14, shade(VillagerPalette.skin(appearance), 160));
            image.setPixelRGBA(12, 14, shade(VillagerPalette.skin(appearance), 160));
            if (appearance.female()) {
                image.setPixelRGBA(9, 11, shade(VillagerPalette.hair(appearance), 160));
                image.setPixelRGBA(14, 11, shade(VillagerPalette.hair(appearance), 160));
            }
            var id =
                    ResourceLocation.fromNamespaceAndPath(
                            "hollowhold", "dynamic/villager/" + name);
            var texture = new DynamicTexture(image);
            texture.setFilter(false, false);
            manager.register(id, texture);
            CACHE.put(name, id);
            if (CACHE.size() > 128) {
                var it = CACHE.entrySet().iterator();
                var oldest = it.next();
                manager.release(oldest.getValue());
                it.remove();
            }
            return id;
        } catch (java.io.IOException failure) {
            throw new IllegalStateException(
                    "Cannot load villager clothing " + resource, failure);
        }
    }

    private static int shade(int rgb, int light) {
        int r = (rgb >> 16 & 255) * light / 255,
                g = (rgb >> 8 & 255) * light / 255,
                b = (rgb & 255) * light / 255;
        return 0xff000000 | b << 16 | g << 8 | r;
    }

    public static void clear() {
        var manager = Minecraft.getInstance().getTextureManager();
        CACHE.values().forEach(manager::release);
        CACHE.clear();
    }

    private VillagerTextures() {}
}
