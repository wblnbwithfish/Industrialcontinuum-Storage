package io.github.wblnn.mistorage.gametest;

import io.github.wblnn.mistorage.data.PalletRecord;
import io.github.wblnn.mistorage.data.PalletRegistry;
import io.github.wblnn.mistorage.data.RackStorage;
import io.github.wblnn.mistorage.neoforge.MiStorageBlocks;
import io.github.wblnn.mistorage.neoforge.menu.RackMenu;
import io.github.wblnn.mistorage.neoforge.pallet.PalletItem;
import io.github.wblnn.mistorage.neoforge.rack.RackControllerBlockEntity;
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

    /** 摆控制器并返回宿主方块实体。 */
    private static RackControllerBlockEntity placeHost(GameTestHelper helper) {
        helper.setBlock(BlockPos.ZERO, MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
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

        RackMenu menu = new RackMenu(0, player.getInventory(), host);
        menu.setCarriedForTest(pallet.copy());
        menu.clicked(RackMenu.INSERT_SLOT, 0, ClickType.PICKUP, player);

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

        RackMenu menu = new RackMenu(0, player.getInventory(), host);
        helper.assertValueEqual(0, menu.locAt(0), "第 0 个网格槽应指向第 0 个占用库位");

        menu.clicked(RackMenu.GRID_START, 0, ClickType.PICKUP, player);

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
        helper.succeed();
    }
}
