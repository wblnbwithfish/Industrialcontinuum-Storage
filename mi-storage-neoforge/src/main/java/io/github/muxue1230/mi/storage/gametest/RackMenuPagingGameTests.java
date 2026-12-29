package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.menu.RackMenu;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** 货架 GUI 的分页与冻结（C2-b）。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class RackMenuPagingGameTests {

    private static final String TEMPLATE = "empty";

    public RackMenuPagingGameTests() {}

    private static RackControllerBlockEntity placeHost(GameTestHelper helper) {
        helper.setBlock(BlockPos.ZERO, MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
        if (helper.getLevel().getBlockEntity(pos) instanceof RackControllerBlockEntity host) {
            return host;
        }
        helper.fail("货架控制器方块实体未创建");
        return null;
    }

    // ---------------- 1. rack_menu_paging ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void rack_menu_paging(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RackControllerBlockEntity host = placeHost(helper);
        RackStorage storage = host.storage();
        PalletRegistry registry = PalletRegistry.get(level);
        Player player = FakePlayerFactory.getMinecraft(level);

        // 填 60 托（interim 容量 128，够）
        for (int i = 0; i < 60; i++) {
            UUID id = registry.create(Items.IRON_INGOT, 8 + i, null);
            helper.assertTrue(storage.insertPallet(registry.get(id)) >= 0, "第 " + i + " 托应能放入");
        }
        helper.assertValueEqual(60, storage.index().occupied(), "应占用 60 个库位");

        RackMenu menu = new RackMenu(0, player.getInventory(), host);
        helper.assertValueEqual(0, menu.page(), "初始应在第 1 页");
        helper.assertValueEqual(2, menu.pageCount(), "60 托 / 54 每页 = 2 页");
        helper.assertValueEqual(0, menu.locAt(0), "第 1 页第 0 槽 = 库位 0");

        // next → 第 2 页，窗口移到库位 54
        helper.assertTrue(menu.clickMenuButton(player, RackMenu.BUTTON_NEXT), "next 应被接受");
        helper.assertValueEqual(1, menu.page(), "应翻到第 2 页");
        helper.assertValueEqual(54, menu.locAt(0), "第 2 页第 0 槽 = 库位 54");

        // 从第 2 页取出一个 → 三表反向
        long totalBefore = storage.totalCount();
        int occupiedBefore = storage.index().occupied();
        int targetLoc = menu.locAt(0);
        UUID targetId = storage.index().get(targetLoc);
        PalletRecord target = registry.get(targetId);
        helper.assertTrue(target != null, "库位 54 上应有一托");
        int targetCount = target.count();
        long summaryBefore = storage.summary().count(Items.IRON_INGOT);

        menu.clicked(RackMenu.GRID_START, 0, ClickType.PICKUP, player);
        helper.assertValueEqual(occupiedBefore - 1, storage.index().occupied(), "取出后占用应减 1");
        helper.assertValueEqual(summaryBefore - targetCount, storage.summary().count(Items.IRON_INGOT),
                "汇总表应减去该托的数量");
        helper.assertValueEqual(totalBefore - targetCount, storage.totalCount(), "总量应减少该托数量");

        // prev → 回第 1 页
        helper.assertTrue(menu.clickMenuButton(player, RackMenu.BUTTON_PREV), "prev 应被接受");
        helper.assertValueEqual(0, menu.page(), "应回到第 1 页");

        // 越界钳制
        menu.setPage(99);
        helper.assertValueEqual(menu.pageCount() - 1, menu.page(), "页码上限应被钳制");
        menu.setPage(-5);
        helper.assertValueEqual(0, menu.page(), "页码下限应被钳制");
        helper.succeed();
    }

    // ---------------- 2. rack_menu_frozen_refjects ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void rack_menu_frozen_refjects(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RackControllerBlockEntity host = placeHost(helper);
        RackStorage storage = host.storage();
        PalletRegistry registry = PalletRegistry.get(level);
        Player player = FakePlayerFactory.getMinecraft(level);

        // 先放一托进去，冻结后视图还要能读到它
        UUID id = registry.create(Items.COPPER_INGOT, 32, null);
        storage.insertPallet(registry.get(id));

        RackMenu menu = new RackMenu(0, player.getInventory(), host);
        menu.setFrozen(true);
        helper.assertTrue(menu.isFrozen(), "应处于冻结态");

        // 插入被拒：手上物品不被消耗、库存不变
        UUID extra = registry.create(Items.IRON_INGOT, 16, null);
        ItemStack pallet = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), extra);
        menu.setCarriedForTest(pallet.copy());
        menu.clicked(RackMenu.INSERT_SLOT, 0, ClickType.PICKUP, player);
        helper.assertValueEqual(1, storage.index().occupied(), "冻结时插入必须被拒");
        helper.assertValueEqual(1, menu.getCarried().getCount(), "冻结时手上物品不应被消耗");

        // 取出被拒
        menu.clicked(RackMenu.GRID_START, 0, ClickType.PICKUP, player);
        helper.assertValueEqual(1, storage.index().occupied(), "冻结时取出必须被拒");
        helper.assertValueEqual(32L, storage.totalCount(), "冻结时库存不应变动");

        // 翻页也被拒
        helper.assertFalse(menu.clickMenuButton(player, RackMenu.BUTTON_NEXT), "冻结时翻页应被拒");

        // view 仍可读
        helper.assertValueEqual(1, menu.occupiedLocs().size(), "冻结时占用列表仍应可读");
        helper.assertValueEqual(0, menu.locAt(0), "冻结时仍应能定位到该库位");

        // 解冻后恢复
        menu.setFrozen(false);
        menu.clicked(RackMenu.GRID_START, 0, ClickType.PICKUP, player);
        helper.assertValueEqual(0, storage.index().occupied(), "解冻后取出应成功");
        helper.succeed();
    }
}
