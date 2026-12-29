package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.inventory.InventoryHandle;
import io.github.muxue1230.mi.api.inventory.InventoryView;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import io.github.muxue1230.mi.storage.port.StorageInventoryProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 整库提供者（StorageInventoryProvider）：真实货架宿主的 view 快照与 handle 取放/守恒。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class InventoryProviderGameTests {

    private static final String TEMPLATE = "empty";

    public InventoryProviderGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void inventory_provider_view_and_handle_on_rack_host(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 非宿主方块：返回 null，交给低优先级来源（不能返回 EMPTY 把整库钉死）
        BlockPos plainRel = new BlockPos(4, 1, 2);
        helper.setBlock(plainRel, Blocks.STONE.defaultBlockState());
        BlockPos plainAbs = helper.absolutePos(plainRel);
        helper.assertTrue(StorageInventoryProvider.INSTANCE.view(level, plainAbs, null) == null,
                "非宿主 view 应返回 null");
        helper.assertTrue(StorageInventoryProvider.INSTANCE.handle(level, plainAbs, null) == null,
                "非宿主 handle 应返回 null");

        // 真实货架控制器宿主
        BlockPos hostRel = new BlockPos(2, 1, 2);
        helper.setBlock(hostRel, MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos hostAbs = helper.absolutePos(hostRel);
        helper.assertTrue(level.getBlockEntity(hostAbs) instanceof RackControllerBlockEntity,
                "货架控制器方块实体应存在");
        RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(hostAbs);
        RackStorage storage = host.storage();

        // handle 入库：1500 铁 → 两托（1024 + 476），200 金 → 一托
        InventoryHandle handle = StorageInventoryProvider.INSTANCE.handle(level, hostAbs, Direction.UP);
        helper.assertTrue(handle != null, "宿主应提供 handle");
        helper.assertTrue(handle.insert(new ItemStack(Items.IRON_INGOT, 1500), false).isEmpty(),
                "1500 铁应全部入库");
        helper.assertTrue(handle.insert(new ItemStack(Items.GOLD_INGOT, 200), false).isEmpty(),
                "200 金应全部入库");
        helper.assertValueEqual(3, storage.index().occupied(), "应占用 3 个库位");

        // view：只列占用库位，get 返回副本
        InventoryView view = StorageInventoryProvider.INSTANCE.view(level, hostAbs, null);
        helper.assertTrue(view != null, "宿主应提供 view");
        helper.assertValueEqual(3, view.slots(), "占用库位数 = 视图槽数");
        helper.assertTrue(view.get(0).is(Items.IRON_INGOT), "第 0 库位是铁");
        helper.assertValueEqual(1024, view.get(0).getCount(), "第一托满 1024");
        helper.assertValueEqual(476, view.get(1).getCount(), "第二托 1500 - 1024 = 476");
        helper.assertTrue(view.get(2).is(Items.GOLD_INGOT), "第三库位是金");
        helper.assertValueEqual(200, view.get(2).getCount(), "金托 200");
        helper.assertTrue(view.get(3).isEmpty(), "越界 get 应返回空");

        ItemStack copy = view.get(0);
        copy.shrink(1000);
        helper.assertValueEqual(1024, view.get(0).getCount(), "get 返回副本，改副本不影响视图");

        // handle 出料：跨托累计 1100 铁（1024 + 76），汇总表 / 索引 / 登记簿同步
        ItemStack out = handle.extract(s -> s.is(Items.IRON_INGOT), 1100, false);
        helper.assertValueEqual(1100, out.getCount(), "跨托累计应取出 1100 铁");
        helper.assertTrue(out.is(Items.IRON_INGOT), "取出物应为铁");
        helper.assertValueEqual(400L, storage.summary().count(Items.IRON_INGOT), "铁剩 400");
        helper.assertValueEqual(200L, storage.summary().count(Items.GOLD_INGOT), "金不受影响");
        helper.assertValueEqual(2, storage.index().occupied(), "取空一托后占用库位减为 2");
        helper.assertValueEqual(600L, storage.totalCount(), "库内总量 400 + 200 = 600");

        InventoryView after = StorageInventoryProvider.INSTANCE.view(level, hostAbs, null);
        helper.assertValueEqual(2, after.slots(), "取空后视图槽数减为 2");
        helper.assertTrue(after.get(0).is(Items.IRON_INGOT), "第 0 库位仍是铁（剩 400）");
        helper.assertValueEqual(400, after.get(0).getCount(), "铁余 400");
        helper.assertTrue(after.get(1).is(Items.GOLD_INGOT), "第 1 库位是金");
        helper.succeed();
    }
}
