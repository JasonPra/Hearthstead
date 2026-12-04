package org.Azkerashh.hearthstead;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.Azkerashh.hearthstead.entity.HearthsteadVillagers;

@Mod(Hearthstead.MODID)
public final class Hearthstead {
    public static final String MODID = "hearthstead";

    public Hearthstead(IEventBus modBus) {
        HearthsteadVillagers.register(modBus);
        HearthsteadContent.register(modBus);
    }
}
