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

/**
 * 货架 GUI 的整托存取闭环（C2-a）。
 *
 * <p>直接调 {@code menu.clicked(...)} 模拟点击，不走客户端 UI —— 这样在 headless
 * gametest 里也能验证「菜单契约 + 三表同步」，视觉部分留给 runClient 人工验收。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class RackMenuGameTests {

    private static final String TEMPLATE = "empty";

    // GameTest 反射实例化测试类，构造器必须 public
    public RackMenuGameTests() {}

    /** 摆控制器并返回宿主方块实体（放在 1..5 范围内避免邻居格溢出）。 */
    private static RackControllerBlockEntity placeHost(GameTestHelper helper) {
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos pos = helper.absolutePos(rel);
        if (helper.getLevel().getBlockEntity(pos) instanceof RackControllerBlockEntity host) {
            return host;
        }
        helper.fail("货架控制器方块实体未创建");
        return null;
    }

    // ---------------- 1. rack_menu_insert_pallet ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void rack_menu_insert_pallet(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RackControllerBlockEntity host = placeHost(helper);
        RackStorage storage = host.storage();
        PalletRegistry registry = PalletRegistry.get(level);
        Player player = FakePlayerFactory.getMinecraft(level);

        // 登记簿里先有一托铁（64 个），再做成「带 UUID 组件的满托物品」拿到手上
        UUID id = registry.create(Items.IRON_INGOT, 64, null);
        ItemStack pallet = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
        helper.assertValueEqual(0, storage.index().occupied(), "初始货架应为空");

        java.util.List<io.github.muxue1230.mi.api.storage.StorageEvent> events = new java.util.ArrayList<>();
        io.github.muxue1230.mi.api.storage.StorageEvent.Listener listener = events::add;
        io.github.muxue1230.mi.api.MiApi.storage().addListener(listener);
        try {
            events.clear();

            RackMenu menu = new RackMenu(0, player.getInventory(), host);
            menu.setCarriedForTest(pallet.copy());
            menu.clicked(RackMenu.INSERT_SLOT, 0, ClickType.PICKUP, player);
            long stores = events.stream()
                    .filter(e -> e.kind() == io.github.muxue1230.mi.api.storage.StorageEvent.Kind.STORE
                            && host.getBlockPos().equals(e.warehouse())
                            && id.equals(PalletItem.palletId(e.stack())))
                    .count();
            helper.assertValueEqual(1L, stores, "GUI 插入整托应推 STORE 事件（仓库坐标=控制器）");

            // 三表同步
            helper.assertValueEqual(1, storage.index().occupied(), "插入后应占用 1 个库位");
            helper.assertValueEqual(64L, storage.summary().count(Items.IRON_INGOT), "汇总表应增加 64");
            helper.assertValueEqual(64L, storage.totalCount(), "总量应为 64");
            PalletRecord stored = registry.get(id);
            helper.assertTrue(stored != null, "登记簿里应还留着这一托的记录");
            helper.assertValueEqual(64, stored.count(), "登记簿数量应为 64");
            int loc = storage.index().get(0) == null ? -1 : 0;
            helper.assertTrue(loc >= 0 && id.equals(storage.index().get(loc)), "库位应指向该托");

            // 物品被消耗
            helper.assertTrue(menu.getCarried().isEmpty(), "插入成功后手上那 1 个托盘物品应被消耗");
            storage.drain();
            player.getInventory().clearContent();
        } finally {
            io.github.muxue1230.mi.api.MiApi.storage().removeListener(listener);
        }
        helper.succeed();
    }

    // ---------------- 2. rack_menu_extract_pallet ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void rack_menu_extract_pallet(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RackControllerBlockEntity host = placeHost(helper);
        RackStorage storage = host.storage();
        PalletRegistry registry = PalletRegistry.get(level);
        Player player = FakePlayerFactory.getMinecraft(level);

        // FakePlayer 是共享实例：先清空背包，避免上个用例残留的托盘干扰断言
        player.getInventory().clearContent();
        UUID id = registry.create(Items.COPPER_INGOT, 32, null);
        PalletRecord record = registry.get(id);
        int placed = storage.insertPallet(record);
        helper.assertTrue(placed >= 0, "整托应能放进空货架");
        helper.assertValueEqual(32L, storage.summary().count(Items.COPPER_INGOT), "汇总表应有 32");

        java.util.List<io.github.muxue1230.mi.api.storage.StorageEvent> events = new java.util.ArrayList<>();
        io.github.muxue1230.mi.api.storage.StorageEvent.Listener listener = events::add;
        io.github.muxue1230.mi.api.MiApi.storage().addListener(listener);
        try {
            events.clear();

            RackMenu menu = new RackMenu(0, player.getInventory(), host);
            helper.assertValueEqual(0, menu.locAt(0), "第 0 个网格槽应指向第 0 个占用库位");

            menu.clicked(RackMenu.GRID_START, 0, ClickType.PICKUP, player);
            long retrieves = events.stream()
                    .filter(e -> e.kind() == io.github.muxue1230.mi.api.storage.StorageEvent.Kind.RETRIEVE
                            && host.getBlockPos().equals(e.warehouse())
                            && id.equals(PalletItem.palletId(e.stack())))
                    .count();
            helper.assertValueEqual(1L, retrieves, "GUI 取出整托应推 RETRIEVE 事件（仓库坐标=控制器）");

            // 三表反向
            helper.assertValueEqual(0, storage.index().occupied(), "取出后库位应释放");
            helper.assertValueEqual(0L, storage.summary().count(Items.COPPER_INGOT), "汇总表应清零");
            helper.assertValueEqual(0L, storage.totalCount(), "总量应为 0");

            // 玩家拿到带 UUID 组件的满托物品
            boolean found = false;
            UUID got = null;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack stack = player.getInventory().getItem(i);
                UUID stackId = PalletItem.palletId(stack);
                if (stackId != null) {
                    found = true;
                    got = stackId;
                    break;
                }
            }
            helper.assertTrue(found, "玩家背包里应出现满托物品");
            helper.assertValueEqual(id, got, "返还的托盘物品应带原来的 pallet_id 组件");
            player.getInventory().clearContent();
        } finally {
            io.github.muxue1230.mi.api.MiApi.storage().removeListener(listener);
        }
        helper.succeed();
    }

    // ---------------- 3. rack_menu_grid_shows_container_item ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void rack_menu_grid_shows_container_item(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RackControllerBlockEntity host = placeHost(helper);
        RackStorage storage = host.storage();
        PalletRegistry registry = PalletRegistry.get(level);
        Player player = FakePlayerFactory.getMinecraft(level);
        player.getInventory().clearContent();

        UUID id = registry.create(Items.IRON_INGOT, 864, null,
                MiStorageBlocks.CAGE_ITEM.get(), 27);
        ItemStack cage = PalletItem.withPallet(registry.get(id));
        helper.assertTrue(cage.is(MiStorageBlocks.CAGE_ITEM.get()), "整笼物品应为物料笼");
        RackMenu menu = new RackMenu(0, player.getInventory(), host);
        menu.setCarriedForTest(cage.copy());
        menu.clicked(RackMenu.INSERT_SLOT, 0, ClickType.PICKUP, player);
        helper.assertValueEqual(1, storage.index().occupied(), "物料笼整托应入库");

        ItemStack shown = menu.getSlot(RackMenu.GRID_START).getItem();
        helper.assertTrue(shown.is(MiStorageBlocks.CAGE_ITEM.get()),
                "占用网格应按登记簿容器显示物料笼，而不是托盘");
        helper.assertValueEqual(id, PalletItem.palletId(shown), "网格槽应带同一 pallet_id");
        storage.drain();
        player.getInventory().clearContent();
        helper.succeed();
    }

    // ---------------- 3b. rack_menu_paging_maps_grid_and_clamps ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void rack_menu_paging_maps_grid_and_clamps(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RackControllerBlockEntity host = placeHost(helper);
        PalletRegistry registry = PalletRegistry.get(level);
        Player player = FakePlayerFactory.getMinecraft(level);
        player.getInventory().clearContent();
        for (int i = 0; i < 60; i++) {
            UUID id = registry.create(Items.IRON_INGOT, 64, null);
            helper.assertTrue(host.insertPallet(registry.get(id)) >= 0, "第 " + i + " 托应入库");
        }
        RackMenu menu = new RackMenu(0, player.getInventory(), host);
        int gridSlots = RackMenu.GRID_SLOTS;
        helper.assertValueEqual((60 + gridSlots - 1) / gridSlots, menu.pageCount(), "60 托应分 2 页");
        helper.assertValueEqual(0, menu.page(), "初始第 0 页");
        helper.assertValueEqual(0, menu.locAt(0), "第 0 页首格对应库位 0");

        helper.assertTrue(menu.clickMenuButton(player, RackMenu.BUTTON_NEXT), "下一页按钮应生效");
        helper.assertValueEqual(1, menu.page(), "应翻到第 1 页");
        helper.assertValueEqual(gridSlots, menu.locAt(0), "第 1 页首格对应库位 GRID_SLOTS");
        helper.assertValueEqual(59, menu.locAt(60 - gridSlots - 1), "第 1 页末个占用格对应库位 59");
        helper.assertValueEqual(-1, menu.locAt(60 - gridSlots), "第 1 页越界格返回 -1");
        helper.assertTrue(menu.clickMenuButton(player, RackMenu.BUTTON_NEXT), "末页再点下一页仍返回 true");
        helper.assertValueEqual(1, menu.page(), "末页再点下一页应夹在末页");

        helper.assertTrue(menu.clickMenuButton(player, RackMenu.BUTTON_PREV), "上一页按钮应生效");
        helper.assertValueEqual(0, menu.page(), "应翻回第 0 页");
        helper.assertTrue(menu.clickMenuButton(player, RackMenu.BUTTON_PREV), "首页再点上一页仍返回 true");
        helper.assertValueEqual(0, menu.page(), "首页再点上一页应夹在 0");
        host.storage().drain();
        player.getInventory().clearContent();
        helper.succeed();
    }

    // ---------------- 4. rack_menu_extract_rejected_when_inventory_full ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void rack_menu_extract_rejected_when_inventory_full(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RackControllerBlockEntity host = placeHost(helper);
        RackStorage storage = host.storage();
        PalletRegistry registry = PalletRegistry.get(level);
        Player player = FakePlayerFactory.getMinecraft(level);
        player.getInventory().clearContent();

        UUID id = registry.create(Items.COPPER_INGOT, 32, null);
        int placed = storage.insertPallet(registry.get(id));
        helper.assertTrue(placed >= 0, "整托应能放进空货架");

        // 塞满玩家主背包 36 格（盔甲/副手槽保持空，验证不会把托盘塞进装备槽）
        for (int i = 0; i < net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE; i++) {
            player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        }
        helper.assertTrue(player.getInventory().getItem(36).isEmpty(), "盔甲槽应保持空");
        java.util.List<io.github.muxue1230.mi.api.storage.StorageEvent> events = new java.util.ArrayList<>();
        io.github.muxue1230.mi.api.storage.StorageEvent.Listener listener = events::add;
        io.github.muxue1230.mi.api.MiApi.storage().addListener(listener);
        try {
            events.clear();

            RackMenu menu = new RackMenu(0, player.getInventory(), host);
            menu.clicked(RackMenu.GRID_START, 0, ClickType.PICKUP, player);

            helper.assertValueEqual(1, storage.index().occupied(), "背包满时取货应被拒，库位仍占用");
            helper.assertValueEqual(32L, storage.summary().count(Items.COPPER_INGOT), "库存不应减少");
            helper.assertValueEqual(0L, events.stream()
                            .filter(e -> e.kind() == io.github.muxue1230.mi.api.storage.StorageEvent.Kind.RETRIEVE
                                    && host.getBlockPos().equals(e.warehouse()))
                            .count(),
                    "被拒的取货不应推 RETRIEVE 事件");
            storage.drain();
            player.getInventory().clearContent();
        } finally {
            io.github.muxue1230.mi.api.MiApi.storage().removeListener(listener);
        }
        helper.succeed();
    }
}
