package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.port.PortRateLimit;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.lanerack.LaneRackBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.miniload.MiniLoadBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * 存取口邻接拉取接线（D-1）。
 *
 * <p>断言走**真实接线**：摆方块、让服务端 tick 自己扫邻接，不调用
 * {@code setHandle} 之类的注入口 —— 注入口是留给 C1 推送接线的。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class AccessPortGameTests {

    private static final String TEMPLATE = "empty";

    // GameTest 用反射实例化测试类，构造器必须是 public（private 会报
    // "cannot access a member ... with modifiers private"）。
    public AccessPortGameTests() {}

    private static ItemStack iron(int count) {
        return new ItemStack(Items.IRON_INGOT, count);
    }

    /** 在相对坐标 (x,y,z) 摆一个存取口并取回它的方块实体。 */
    private static AccessPortBlockEntity placePort(GameTestHelper helper, int x, int y, int z) {
        helper.setBlock(new BlockPos(x, y, z), MiStorageBlocks.ACCESS_PORT.get());
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(new BlockPos(x, y, z));
        if (level.getBlockEntity(abs) instanceof AccessPortBlockEntity port) {
            return port;
        }
        helper.fail("存取口的方块实体没创建出来");
        return null;
    }

    // ---------------- 1. port_binds_adjacent_host ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void port_binds_adjacent_host(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // interim 宿主：货架控制器（实现 RackHost）
        helper.setBlock(new BlockPos(2, 1, 1), MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos hostPos = helper.absolutePos(new BlockPos(2, 1, 1));
        helper.assertTrue(level.getBlockEntity(hostPos) instanceof RackControllerBlockEntity,
                "货架控制器方块实体应已创建");
        RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(hostPos);

        // 邻接端口：放在宿主旁边
        AccessPortBlockEntity port = placePort(helper, 2, 1, 2);

        // 孤立端口：四周没有宿主（放在 y=5，避免跨出 1..5 水平边界）
        AccessPortBlockEntity lonely = placePort(helper, 2, 5, 2);

        // 接线在服务端 tick 里完成，等几个 tick
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(port.bound(), "邻接宿主的端口应已绑定");
            helper.assertFalse(lonely.bound(), "四周无宿主的端口不应绑定");

            // 绑定的端口能真的把整托写进货架
            PalletRegistry registry = PalletRegistry.get(level);
            java.util.UUID pid = registry.create(Items.IRON_INGOT, 16, null);
            ItemStack unit = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid);
            int occupiedBefore = host.storage().index().occupied();
            ItemStack leftover = port.insert(unit, false);
            helper.assertTrue(leftover.isEmpty(), "绑定后应能接收整托单元");
            helper.assertValueEqual(occupiedBefore + 1, host.storage().index().occupied(),
                    "整托上架应占用一个库位");
            helper.assertValueEqual(16L, host.storage().summary().count(Items.IRON_INGOT),
                    "summary 应记托盘内容 16（不是 1 个托盘物品）");

            // 散件在没有同种托盘时应被拒（散件不得凭空造托）
            ItemStack looseLeft = port.insert(iron(8), false);
            helper.assertTrue(looseLeft.isEmpty(), "已有同种托盘时散件应被接受（填托）");
            helper.assertValueEqual(24L, host.storage().summary().count(Items.IRON_INGOT), "16 + 8 = 24");

            // 孤立的端口整份拒绝
            ItemStack rejected = lonely.insert(iron(16), false);
            helper.assertValueEqual(16, rejected.getCount(), "未绑定端口应整份拒绝");
            host.storage().drain();
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void port_pallet_simulate_does_not_mutate_registry_container(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        helper.setBlock(new BlockPos(2, 1, 1), MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos hostPos = helper.absolutePos(new BlockPos(2, 1, 1));
        helper.assertTrue(level.getBlockEntity(hostPos) instanceof RackControllerBlockEntity,
                "货架控制器方块实体应已创建");
        RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(hostPos);
        AccessPortBlockEntity port = placePort(helper, 2, 1, 2);

        helper.runAfterDelay(5, () -> {
            helper.assertTrue(port.bound(), "邻接宿主的端口应已绑定");
            PalletRegistry registry = PalletRegistry.get(level);
            java.util.UUID pid = registry.create(Items.GOLD_INGOT, 864, null);
            ItemStack cageUnit = PalletItem.withPallet(MiStorageBlocks.CAGE_ITEM.get(), pid);

            ItemStack simulated = port.insert(cageUnit.copy(), true);
            helper.assertTrue(simulated.isEmpty(), "模拟整笼入库应报可接收");
            helper.assertTrue(registry.get(pid).container() == null,
                    "模拟入库不得把物料笼身份写进登记簿");
            helper.assertValueEqual(0, host.storage().index().occupied(), "模拟不应占库位");

            ItemStack leftover = port.insert(cageUnit.copy(), false);
            helper.assertTrue(leftover.isEmpty(), "真实整笼入库应被接收");
            var stored = registry.get(pid);
            helper.assertTrue(stored.container() == MiStorageBlocks.CAGE_ITEM.get() && stored.capacityStacks() == 27,
                    "真实入库应按整笼补齐容器与 27 堆容量");
            helper.assertValueEqual(864L, host.storage().summary().count(Items.GOLD_INGOT), "summary 应记 864");

            // 同一 UUID 不得重复上架，且拒绝时不得空耗整托令牌（调大限速后另一托仍能同 tick 上架）
            port.setRateLimit(PortRateLimit.perTick(64), PortRateLimit.perTick(64));
            ItemStack duplicate = port.insert(cageUnit.copy(), false);
            helper.assertValueEqual(1, duplicate.getCount(), "同一 UUID 重复上架应整份退回");
            helper.assertValueEqual(1, host.storage().index().occupied(), "重复 UUID 不占新库位");
            java.util.UUID other = registry.create(Items.IRON_INGOT, 32, null);
            helper.assertTrue(port.insert(PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), other), false).isEmpty(),
                    "拒绝重复 UUID 不应空耗整托令牌");
            helper.assertValueEqual(2, host.storage().index().occupied(), "另一托可正常上架");

            var extracted = host.storage().extractPallet(0);
            helper.assertTrue(extracted != null, "可整笼取出");
            ItemStack materialized = PalletItem.withPallet(extracted);
            helper.assertTrue(materialized.is(MiStorageBlocks.CAGE_ITEM.get()), "物化应仍是物料笼");
            helper.assertValueEqual(pid, PalletItem.palletId(materialized), "取出保留同一 UUID");
            host.storage().drain();
            helper.succeed();
        });
    }

    // ---------------- 2. port_unbound_rejects ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void port_unbound_rejects(GameTestHelper helper) {
        // 四周什么都没有
        AccessPortBlockEntity port = placePort(helper, 3, 1, 3);

        helper.runAfterDelay(5, () -> {
            helper.assertFalse(port.bound(), "孤立端口不应绑定到任何宿主");

            ItemStack in = iron(50);
            ItemStack leftover = port.insert(in, false);
            helper.assertValueEqual(50, leftover.getCount(), "未绑定：insert 必须整份拒绝（不是限速吃 40）");
            helper.assertTrue(port.extract(stack -> true, 64, false).isEmpty(),
                    "未绑定：extract 应返回空");
            helper.assertValueEqual(0, port.count(stack -> true), "未绑定：count 应为 0");

            // 限速配置在未绑定时不应被消耗 —— 绑定与否是唯一门槛
            helper.assertValueEqual(64L, PortRateLimit.perTick(io.github.muxue1230.mi.storage.neoforge.MiStorageConfig.portsItemsPerTick()).perTick(),
                    "端口限速应为 ports.itemsPerTick 默认值 64");
            helper.succeed();
        });
    }

    // ---------------- 3. port_binds_storage_host ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void port_binds_storage_host(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 非货架的统一整库宿主：料箱穿梭库
        helper.setBlock(new BlockPos(2, 1, 1), MiStorageBlocks.MINILOAD.get());
        BlockPos hostPos = helper.absolutePos(new BlockPos(2, 1, 1));
        helper.assertTrue(level.getBlockEntity(hostPos) instanceof MiniLoadBlockEntity,
                "料箱穿梭库方块实体应已创建");
        MiniLoadBlockEntity host = (MiniLoadBlockEntity) level.getBlockEntity(hostPos);
        AccessPortBlockEntity port = placePort(helper, 2, 1, 2);

        helper.runAfterDelay(5, () -> {
            helper.assertTrue(port.bound(), "邻接统一整库宿主的端口应已绑定");

            // 整托经端口进入料箱穿梭库，pallet_id 保持
            PalletRegistry registry = PalletRegistry.get(level);
            java.util.UUID pid = registry.create(Items.IRON_INGOT, 16, null);
            ItemStack unit = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid);
            ItemStack leftover = port.insert(unit.copy(), false);
            helper.assertTrue(leftover.isEmpty(), "非货架宿主应能接收整托单元");
            helper.assertValueEqual(1, host.count(s -> s.is(MiStorageBlocks.PALLET_ITEM.get())),
                    "宿主应有 1 个托盘物品");
            ItemStack takenUnit = port.extract(s -> s.is(MiStorageBlocks.PALLET_ITEM.get()), 1, false);
            helper.assertValueEqual(1, takenUnit.getCount(), "应能经端口取回整托");
            helper.assertValueEqual(pid, PalletItem.palletId(takenUnit), "取回的整托应保留 pallet_id");

            // 散件入库 / 计数 / 部分取出
            ItemStack looseLeft = port.insert(iron(32), false);
            helper.assertTrue(looseLeft.isEmpty(), "散件应被接受");
            helper.assertValueEqual(32, port.count(s -> s.is(Items.IRON_INGOT)), "端口计数应为 32");
            ItemStack taken = port.extract(s -> s.is(Items.IRON_INGOT), 16, false);
            helper.assertValueEqual(16, taken.getCount(), "端口应取出 16");
            helper.assertValueEqual(16, host.count(s -> s.is(Items.IRON_INGOT)), "宿主剩 16");

            while (!host.extract(s -> true, 64, false).isEmpty()) {}
            // 非 64 堆叠物品跨料箱拼堆：端口单次取出不得超过物品单堆上限
            helper.assertTrue(host.insert(new ItemStack(Items.ENDER_PEARL, 64), false).isEmpty(),
                    "料箱库入库 64 末影珍珠");
            ItemStack previewPearl = port.extract(s -> s.is(Items.ENDER_PEARL), 64, true);
            helper.assertValueEqual(16, previewPearl.getCount(), "模拟取末影珍珠也按单堆 16 截断");
            helper.assertValueEqual(64, host.count(s -> s.is(Items.ENDER_PEARL)), "模拟不改库存");
            ItemStack takenPearl = port.extract(s -> s.is(Items.ENDER_PEARL), 64, false);
            helper.assertValueEqual(16, takenPearl.getCount(), "端口单次取末影珍珠最多 16");
            helper.assertValueEqual(48, host.count(s -> s.is(Items.ENDER_PEARL)), "宿主剩 48 末影珍珠");
            while (!host.extract(s -> true, 64, false).isEmpty()) {}
            helper.assertTrue(level.destroyBlock(hostPos, false), "拆除料箱穿梭库应成功");
            helper.succeed();
        });
    }

    // ---------------- 4. port_rack_operations_fire_storage_events ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void port_rack_operations_fire_storage_events(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        helper.setBlock(new BlockPos(2, 1, 1), MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos hostPos = helper.absolutePos(new BlockPos(2, 1, 1));
        RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(hostPos);
        RackStorage storage = host.storage();
        AccessPortBlockEntity port = placePort(helper, 2, 1, 2);

        helper.runAfterDelay(5, () -> {
            helper.assertTrue(port.bound(), "存取口应已绑定邻接货架");
            List<StorageEvent> events = new ArrayList<>();
            StorageEvent.Listener listener = events::add;
            MiApi.storage().addListener(listener);
            try {
                // 整托经端口上架：补推 STORE（仓库坐标为货架控制器坐标）
                PalletRegistry registry = PalletRegistry.get(level);
                java.util.UUID pid = registry.create(Items.IRON_INGOT, 16, null);
                ItemStack unit = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid);
                events.clear();
                helper.assertTrue(port.insert(unit.copy(), false).isEmpty(), "整托应入库");
                long palletStores = events.stream()
                        .filter(e -> e.kind() == StorageEvent.Kind.STORE && hostPos.equals(e.warehouse())
                                && e.stack().is(MiStorageBlocks.PALLET_ITEM.get()))
                        .count();
                helper.assertValueEqual(1L, palletStores, "整托上架应推 1 次 STORE（仓库坐标=宿主）");

                // 散件填托：STORE 数量 = 实际填入量
                events.clear();
                helper.assertTrue(port.insert(iron(8), false).isEmpty(), "散件应填入已有同种托盘");
                long looseStores = events.stream()
                        .filter(e -> e.kind() == StorageEvent.Kind.STORE && hostPos.equals(e.warehouse())
                                && e.stack().is(Items.IRON_INGOT))
                        .mapToLong(e -> e.stack().getCount())
                        .sum();
                helper.assertValueEqual(8L, looseStores, "散件入库应推 STORE 8");
                helper.assertTrue(Math.abs(host.readControl("TOTAL") - 24.0) < 1e-9, "货架 ControlPoint TOTAL=24");
                helper.assertTrue(Math.abs(host.readControl("KINDS") - 1.0) < 1e-9, "货架 ControlPoint KINDS=1");
                helper.assertTrue(Math.abs(host.readControl("COUNT:minecraft:iron_ingot") - 24.0) < 1e-9,
                        "货架 ControlPoint COUNT 铁=24（汇总表 O(1)）");

                // 端口出库：补推 RETRIEVE
                events.clear();
                ItemStack taken = port.extract(s -> s.is(Items.IRON_INGOT), 8, false);
                helper.assertValueEqual(8, taken.getCount(), "端口应取出 8 铁");
                long retrieves = events.stream()
                        .filter(e -> e.kind() == StorageEvent.Kind.RETRIEVE && hostPos.equals(e.warehouse())
                                && e.stack().is(Items.IRON_INGOT))
                        .mapToLong(e -> e.stack().getCount())
                        .sum();
                helper.assertValueEqual(8L, retrieves, "端口出库应推 RETRIEVE 8");

                while (!storage.extract(s -> true, 64, false).isEmpty()) {}
            } finally {
                MiApi.storage().removeListener(listener);
            }
            helper.succeed();
        });
    }

    // ---------------- 5. port_rejected_insert_does_not_burn_tokens ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void port_rejected_insert_does_not_burn_tokens(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        helper.setBlock(new BlockPos(2, 1, 1), MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos hostPos = helper.absolutePos(new BlockPos(2, 1, 1));
        RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(hostPos);
        AccessPortBlockEntity port = placePort(helper, 2, 1, 2);

        // 通用整库宿主：驶入式货架（32 库位，便于填满；放在 y=5，避免跨出 1..5 水平边界）
        helper.setBlock(new BlockPos(2, 5, 1), MiStorageBlocks.DRIVE_IN_RACK.get());
        BlockPos lanePos = helper.absolutePos(new BlockPos(2, 5, 1));
        LaneRackBlockEntity lane = (LaneRackBlockEntity) level.getBlockEntity(lanePos);
        AccessPortBlockEntity lanePort = placePort(helper, 2, 5, 2);

        helper.runAfterDelay(5, () -> {
            helper.assertTrue(port.bound(), "存取口应绑定货架");
            helper.assertTrue(lanePort.bound(), "存取口应绑定驶入式货架");
            // perTick(1) 桶满 20：被拒入库不应扣令牌，否则后续真正入库会被限速挡住
            port.setRateLimit(PortRateLimit.perTick(1), PortRateLimit.perTick(1));
            lanePort.setRateLimit(PortRateLimit.perTick(1), PortRateLimit.perTick(1));
            net.neoforged.neoforge.items.IItemHandler portHandler = level.getCapability(
                    net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
                    helper.absolutePos(new BlockPos(2, 1, 2)), Direction.UP);
            helper.assertTrue(portHandler != null, "存取口应暴露 ItemHandler 能力");
            helper.assertValueEqual(1, portHandler.getSlotLimit(0), "槽位上限应跟随注入的吞吐速率");

            // 1) 货架没有可填的同种托盘：散件被拒，不应消耗令牌
            for (int i = 0; i < 25; i++) {
                helper.assertValueEqual(1, port.insert(iron(1), false).getCount(), "无同种托盘应拒收散件");
            }
            PalletRegistry registry = PalletRegistry.get(level);
            java.util.UUID pid = registry.create(Items.IRON_INGOT, 16, null);
            ItemStack unit = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid);
            helper.assertTrue(port.insert(unit.copy(), false).isEmpty(), "整托应上架");
            helper.assertTrue(port.insert(iron(16), false).isEmpty(), "拒收不耗令牌：散件仍可填托 16");
            helper.assertValueEqual(32L, host.storage().summary().count(Items.IRON_INGOT), "16 + 16 = 32");
            helper.assertValueEqual(1, portHandler.extractItem(0, 1000, true).getCount(),
                    "能力单次取出不超过槽位上限 1（模拟）");

            // 2) 未知 pallet_id：整托被拒，不应消耗整托令牌
            ItemStack unknown = PalletItem.withPallet(
                    MiStorageBlocks.PALLET_ITEM.get(), java.util.UUID.randomUUID());
            for (int i = 0; i < 25; i++) {
                helper.assertValueEqual(1, port.insert(unknown.copy(), false).getCount(), "未知整托应拒收");
            }
            java.util.UUID pid2 = registry.create(Items.GOLD_INGOT, 16, null);
            ItemStack unit2 = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid2);
            helper.assertTrue(port.insert(unit2.copy(), false).isEmpty(),
                    "拒收不耗整托令牌：有效整托仍可上架");

            // 3) 通用宿主已满：散件被拒，不应消耗令牌；腾出一库位后可继续入库
            for (int i = 0; i < 32; i++) {
                helper.assertTrue(lane.insert(new ItemStack(Items.SAND, 1), false).isEmpty(), "填满驶入式货架");
            }
            helper.assertValueEqual(0, lane.free(), "驶入式货架应已满");
            for (int i = 0; i < 25; i++) {
                helper.assertValueEqual(1, lanePort.insert(iron(1), false).getCount(), "满库应拒收散件");
            }
            helper.assertFalse(lanePort.extract(s -> s.is(Items.SAND), 1, false).isEmpty(), "腾出一库位");
            helper.assertValueEqual(31, lanePort.count(s -> s.is(Items.SAND)),
                    "端口计数应覆盖驶入式货架全部巷道 31（不能只算一个库位）");
            helper.assertTrue(lanePort.insert(iron(16), false).isEmpty(), "拒收不耗令牌：腾位后应可入库 16");
            helper.assertValueEqual(16, lanePort.count(s -> s.is(Items.IRON_INGOT)), "驶入式货架应存入 16 铁");

            // 4) 通用宿主整托节流按「托」计：一次传入 2 个同 UUID 整托只收 1 托，余 1 托退回
            helper.assertFalse(lanePort.extract(s -> s.is(Items.IRON_INGOT), 16, false).isEmpty(),
                    "腾出一库位给整托");
            java.util.UUID pid3 = registry.create(Items.COPPER_INGOT, 16, null);
            ItemStack pair = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid3);
            pair.setCount(2);
            ItemStack pairLeft = lanePort.insert(pair, false);
            helper.assertValueEqual(1, pairLeft.getCount(), "通用宿主整托节流：2 托同塞只收 1 托，余 1 托退回");
            helper.assertValueEqual(1, lanePort.count(s -> s.is(MiStorageBlocks.PALLET_ITEM.get())),
                    "驶入式货架应只新增 1 托");

            // 清理，避免影响后续用例
            while (!host.storage().extract(s -> true, 64, false).isEmpty()) {}
            while (!lane.extract(s -> true, 64, false).isEmpty()) {}
            helper.succeed();
        });
    }
}
