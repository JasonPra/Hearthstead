package org.Azkerashh.hollowhold;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.Azkerashh.hollowhold.entity.HollowholdVillagers;

@Mod(Hollowhold.MODID)
public final class Hollowhold {
    public static final String MODID = "hollowhold";

    public Hollowhold(IEventBus modBus) {
        HollowholdVillagers.register(modBus);
        HollowholdContent.register(modBus);
    }
}
