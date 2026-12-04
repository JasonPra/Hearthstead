// HEARTHSTEAD_REGRESSION_DEBUG — removal map in README.md under Regression debug world.
package org.azkerashh.hearthstead.debug;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.azkerashh.hearthstead.Hearthstead;
import org.azkerashh.hearthstead.block.VillageWorkstations;

@GameTestHolder(Hearthstead.MODID)
@PrefixGameTestTemplate(false)
public final class VillageWorkstationGameTests {
    private VillageWorkstationGameTests() {
    }

    @GameTest(template = "debug_genetics")
    public static void opensWorkstationMenus(GameTestHelper test) {
        var player = makeMenuPlayer(test);
        assertMenu(test, player, VillageWorkstations.DRAFTING_TABLE.get(), MenuType.CARTOGRAPHY_TABLE);
        assertMenu(test, player, VillageWorkstations.FORESTER_WORKBENCH.get(), MenuType.CRAFTING);
        assertMenu(test, player, VillageWorkstations.MINERS_BENCH.get(), MenuType.SMITHING);
        assertMenu(test, player, VillageWorkstations.COURIER_DISPATCH_DESK.get(), MenuType.CARTOGRAPHY_TABLE);
        test.succeed();
    }

    @GameTest(template = "debug_genetics")
    public static void opensAndPreservesStorage(GameTestHelper test) {
        var player = makeMenuPlayer(test);
        for (var block : new Block[] {VillageWorkstations.JAIL_EVIDENCE_CHEST.get(),
                VillageWorkstations.MERCHANT_STOCK_CHEST.get(), VillageWorkstations.GUARD_POST.get()}) {
            var pos = assertMenu(test, player, block, MenuType.GENERIC_9x3);
            BaseContainerBlockEntity storage = test.getBlockEntity(pos);
            storage.setItem(0, new ItemStack(Items.EMERALD, 3));
            var level = test.getLevel();
            var registries = level.registryAccess();
            var saved = storage.saveWithFullMetadata(registries);
            var restored = BlockEntity.loadStatic(test.absolutePos(pos), storage.getBlockState(), saved, registries);
            test.assertTrue(restored instanceof BaseContainerBlockEntity, "Storage must deserialize for " + block);
            test.assertValueEqual(((BaseContainerBlockEntity) restored).getItem(0).getCount(), 3, "saved stack count");
        }
        test.succeed();
    }

    private static ServerPlayer makeMenuPlayer(GameTestHelper test) {
        var level = test.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), "workstation-test");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        // The menu code needs a server player, but this test has no client for mod login packets.
        new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), player, cookie) {
            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {
            }
        };
        return player;
    }

    private static BlockPos assertMenu(GameTestHelper test, ServerPlayer player, Block block, MenuType<?> expected) {
        var pos = new BlockPos(2, 2, 2);
        test.setBlock(pos, block);
        var absolute = test.absolutePos(pos);
        player.setPos(Vec3.atBottomCenterOf(absolute.above()));
        test.useBlock(pos, player);
        var menu = player.containerMenu;
        test.assertTrue(menu != player.inventoryMenu && menu.getType() == expected, "Unexpected menu for " + block);
        test.assertTrue(menu.stillValid(player), "Menu should stay open next to " + block);
        player.closeContainer();
        return pos;
    }
}
