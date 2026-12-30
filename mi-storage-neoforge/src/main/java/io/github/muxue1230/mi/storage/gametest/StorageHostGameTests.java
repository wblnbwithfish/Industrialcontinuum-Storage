package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.inventory.InventoryHandle;
import io.github.muxue1230.mi.api.inventory.InventoryView;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.data.WarehouseDirectory;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.block.CrateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.lanerack.LaneRackBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.miniload.MiniLoadBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.silo.BulkSiloBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.silo.SiloBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.yard.YardStakeBlockEntity;
import io.github.muxue1230.mi.storage.plc.LocCommitCommand;
import io.github.muxue1230.mi.storage.plc.LocCountCommand;
import io.github.muxue1230.mi.storage.plc.LocFindCommand;
import io.github.muxue1230.mi.storage.plc.LocPutCommand;
import io.github.muxue1230.mi.storage.plc.LocReleaseCommand;
import io.github.muxue1230.mi.storage.plc.LocReserveCommand;
import io.github.muxue1230.mi.storage.plc.LocSummaryCommand;
import io.github.muxue1230.mi.storage.plc.LocTakeCommand;
import io.github.muxue1230.mi.storage.port.StorageHost;
import io.github.muxue1230.mi.storage.port.StorageInventoryProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * 统一整库宿主 {@link StorageHost} 集成验收：Asrs / MiniLoad / LaneRack / Silo / BulkSilo
 * 接入 {@link StorageInventoryProvider}（整库 view/handle）、{@link WarehouseDirectory}
 * 标签解析与 {@code mi_storage:loc_*} 读写。
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class StorageHostGameTests {
    private static final String TEMPLATE = "empty";

    public StorageHostGameTests() {}

    private static CompoundTag labelArgs(String label) {
        CompoundTag args = new CompoundTag();
        args.putString("LABEL", label);
        return args;
    }

    /** 清掉可能残留的同名旧登记（GameTest 世界会跨运行持久化）。 */
    private static void clearLabel(WarehouseDirectory directory, String label) {
        directory.findAllByLabel(label).forEach(e -> directory.unregister(e.pos()));
    }

    private static boolean hasEntryAt(WarehouseDirectory directory, String label, BlockPos pos) {
        return directory.findAllByLabel(label).stream().anyMatch(e -> e.pos().equals(pos));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void storage_host_asrs_provider_and_loc_commands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WarehouseDirectory directory = WarehouseDirectory.get(level);
        clearLabel(directory, "host-asrs");
        List<StorageEvent> events = new ArrayList<>();
        StorageEvent.Listener listener = events::add;
        MiApi.storage().addListener(listener);
        try {
            BlockPos rel = new BlockPos(2, 1, 2);
            helper.setBlock(rel, MiStorageBlocks.ASRS_SINGLE.get());
            BlockPos abs = helper.absolutePos(rel);
            helper.assertTrue(level.getBlockEntity(abs) instanceof AsrsBlockEntity, "立体仓库方块实体应存在");
            AsrsBlockEntity host = (AsrsBlockEntity) level.getBlockEntity(abs);

            // StorageHost 基础查询 + 整库 view/handle
            helper.assertTrue(host.insert(new ItemStack(Items.IRON_INGOT, 100), false).isEmpty(), "入库铁 100");
            helper.assertTrue(host.insert(new ItemStack(Items.GOLD_INGOT, 40), false).isEmpty(), "入库金 40");
            helper.assertValueEqual(1000, host.slots(), "单深 1000 库位");
            helper.assertValueEqual(3, host.occupied(), "铁 100 拆 64+36 占 2 槽，金 40 占 1 槽");
            helper.assertValueEqual(997, host.free(), "空闲 997");
            helper.assertValueEqual(140L, host.totalCount(), "总量 140");
            helper.assertValueEqual(2, host.kinds(), "2 种物品");
            helper.assertValueEqual(100L, host.countItem(Items.IRON_INGOT), "铁 100");
            helper.assertTrue(Math.abs(host.readControl("TOTAL") - 140.0) < 1e-9, "ControlPoint TOTAL=140");
            helper.assertTrue(Math.abs(host.readControl("KINDS") - 2.0) < 1e-9, "ControlPoint KINDS=2");
            helper.assertTrue(Math.abs(host.readControl("COUNT:minecraft:iron_ingot") - 100.0) < 1e-9,
                    "ControlPoint COUNT 铁=100");

            InventoryView view = StorageInventoryProvider.INSTANCE.view(level, abs, null);
            helper.assertTrue(view != null, "Asrs 宿主应提供整库 view");
            helper.assertValueEqual(3, view.slots(), "视图只列占用库位");
            helper.assertTrue(view.get(0).is(Items.IRON_INGOT), "槽 0 铁");
            helper.assertValueEqual(64, view.get(0).getCount(), "槽 0 铁 64");
            helper.assertTrue(view.get(1).is(Items.GOLD_INGOT), "槽 1 金");
            helper.assertValueEqual(40, view.get(1).getCount(), "槽 1 金 40");
            helper.assertTrue(view.get(2).is(Items.IRON_INGOT), "槽 2 铁余量");
            helper.assertValueEqual(36, view.get(2).getCount(), "槽 2 铁 36");

            InventoryHandle handle = StorageInventoryProvider.INSTANCE.handle(level, abs, null);
            helper.assertTrue(handle != null, "Asrs 宿主应提供 handle");
            helper.assertTrue(handle.insert(new ItemStack(Items.SAND, 7), false).isEmpty(), "handle 入库沙 7");
            ItemStack taken = handle.extract(s -> s.is(Items.IRON_INGOT), 30, false);
            helper.assertValueEqual(30, taken.getCount(), "handle 取出铁 30");
            helper.assertValueEqual(70L, host.countItem(Items.IRON_INGOT), "铁剩 70");
            helper.assertValueEqual(4, host.occupied(), "金/铁 2 槽/沙 共 4 库位");

            // 标签登记 + LOC_* 按标签解析
            host.setLabel("host-asrs");
            helper.assertTrue(directory.findByLabel("host-asrs").filter(abs::equals).isPresent(),
                    "setLabel 应登记到库位数据库");

            CompoundTag out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocSummaryCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs),
                            labelArgs("host-asrs"), out), "loc_summary 应完成");
            helper.assertValueEqual(1, out.getInt("found"), "loc_summary 找到宿主");
            helper.assertValueEqual(1000, out.getInt("slots"), "slots=1000");
            helper.assertValueEqual(4, out.getInt("occupied"), "occupied=4");
            helper.assertValueEqual(996, out.getInt("free"), "free=996");
            helper.assertValueEqual(117L, out.getLong("total"), "total=70+40+7=117");
            helper.assertValueEqual(3, out.getInt("kinds"), "kinds=3");
            helper.assertValueEqual("host-asrs", out.getString("label"), "回传标签");

            CompoundTag countArgs = labelArgs("host-asrs");
            countArgs.putString("ITEM", "minecraft:iron_ingot");
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocCountCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), countArgs, out),
                    "loc_count 应完成");
            helper.assertValueEqual(1, out.getInt("found"), "loc_count 找到宿主");
            helper.assertValueEqual(70L, out.getLong("count"), "铁 70");
            helper.assertValueEqual(70L, out.getLong("available"), "可用 70");
            helper.assertValueEqual(4, out.getInt("slots"), "按占用库位计费");
            helper.assertValueEqual(117L, out.getLong("total"), "total=117");
            helper.assertValueEqual(3, out.getInt("kinds"), "kinds=3");

            CompoundTag findArgs = labelArgs("host-asrs");
            findArgs.putString("ITEM", "minecraft:gold_ingot");
            out = new CompoundTag();
            // 金落在巷道 0 第 0 列第 1 层（索引 = ((0*20+0)*25+1)*1 = 1）
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocFindCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs, 1_000_000),
                            findArgs, out), "loc_find 应完成");
            helper.assertValueEqual(1, out.getInt("found"), "找到金");
            helper.assertValueEqual(1, out.getInt("slot"), "金在槽 1（巷道 0 第 0 列第 1 层）");
            helper.assertValueEqual(40, out.getInt("count"), "金 40");
            helper.assertValueEqual(2, out.getInt("scanned"), "扫 0..1 共 2 格");

            // loc_put / loc_take：按标签写入/取出；事件由宿主推一次，不被句柄重复包装
            events.clear();
            CompoundTag putArgs = labelArgs("host-asrs");
            putArgs.putString("ITEM", "minecraft:dirt");
            putArgs.putInt("QTY", 10);
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocPutCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), putArgs, out),
                    "loc_put 应完成");
            helper.assertValueEqual(10, out.getInt("inserted"), "入库土 10");
            helper.assertValueEqual(1, out.getInt("ok"), "全部入库");
            helper.assertValueEqual(5, host.occupied(), "占 5 库位");
            long dirtEvents = events.stream()
                    .filter(e -> e.kind() == StorageEvent.Kind.STORE
                            && abs.equals(e.warehouse()) && e.stack().is(Items.DIRT))
                    .mapToLong(e -> e.stack().getCount())
                    .sum();
            helper.assertValueEqual(10L, dirtEvents, "STORE 事件只推一次（土合计 10）");

            CompoundTag takeArgs = labelArgs("host-asrs");
            takeArgs.putString("ITEM", "minecraft:iron_ingot");
            takeArgs.putInt("QTY", 70);
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocTakeCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), takeArgs, out),
                    "loc_take 应完成");
            helper.assertValueEqual(70, out.getInt("taken"), "取出铁 70");
            helper.assertValueEqual(1, out.getInt("ok"), "取满");
            helper.assertValueEqual(3, host.occupied(), "取空一库位后占 3");
            helper.assertValueEqual(0L, host.countItem(Items.IRON_INGOT), "铁已取空");
            helper.assertValueEqual(57L, host.totalCount(), "total=40+7+10=57");

            // 清空并拆除：目录注销
            while (!host.extract(s -> true, 64, false).isEmpty()) {}
            helper.assertTrue(level.destroyBlock(abs, false), "拆除立体仓库应成功");
            helper.assertFalse(hasEntryAt(directory, "host-asrs", abs), "拆除后目录应注销该坐标的标签登记");
        } finally {
            MiApi.storage().removeListener(listener);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void storage_host_miniload_provider_and_loc_commands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WarehouseDirectory directory = WarehouseDirectory.get(level);
        clearLabel(directory, "host-miniload");

        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.MINILOAD.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof MiniLoadBlockEntity, "料箱穿梭库方块实体应存在");
        MiniLoadBlockEntity host = (MiniLoadBlockEntity) level.getBlockEntity(abs);

        host.setLabel("host-miniload");
        helper.assertTrue(directory.findByLabel("host-miniload").filter(abs::equals).isPresent(),
                "setLabel 应登记到库位数据库");

        // loc_put 按标签入库 4 沙 → 落在槽 0
        CompoundTag putArgs = labelArgs("host-miniload");
        putArgs.putString("ITEM", "minecraft:sand");
        putArgs.putInt("QTY", 4);
        CompoundTag out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocPutCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), putArgs, out),
                "loc_put 应完成");
        helper.assertValueEqual(4, out.getInt("inserted"), "入库沙 4");
        helper.assertValueEqual(1, out.getInt("ok"), "全部入库");
        helper.assertValueEqual(600, host.slots(), "600 只料箱");
        helper.assertValueEqual(1, host.occupied(), "占 1 箱");
        helper.assertValueEqual(4L, host.totalCount(), "总量 4");
        helper.assertValueEqual(1, host.kinds(), "1 种物品");

        InventoryView view = StorageInventoryProvider.INSTANCE.view(level, abs, null);
        helper.assertTrue(view != null, "MiniLoad 宿主应提供整库 view");
        helper.assertValueEqual(1, view.slots(), "视图只列占用料箱");
        helper.assertTrue(view.get(0).is(Items.SAND), "槽 0 沙");
        helper.assertValueEqual(4, view.get(0).getCount(), "槽 0 沙 4");
        helper.assertTrue(host.snapshot().get(0).is(Items.SAND), "snapshot 槽 0 沙");
        helper.assertValueEqual(600, host.snapshot().size(), "snapshot 长度 = 库位总数");

        CompoundTag summaryArgs = labelArgs("host-miniload");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocSummaryCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs),
                        summaryArgs, out), "loc_summary 应完成");
        helper.assertValueEqual(1, out.getInt("found"), "找到宿主");
        helper.assertValueEqual(600, out.getInt("slots"), "slots=600");
        helper.assertValueEqual(1, out.getInt("occupied"), "occupied=1");
        helper.assertValueEqual(599, out.getInt("free"), "free=599");
        helper.assertValueEqual(4L, out.getLong("total"), "total=4");
        helper.assertValueEqual(1, out.getInt("kinds"), "kinds=1");

        CompoundTag countArgs = labelArgs("host-miniload");
        countArgs.putString("ITEM", "minecraft:sand");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocCountCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), countArgs, out),
                "loc_count 应完成");
        helper.assertValueEqual(4L, out.getLong("count"), "沙 4");
        helper.assertValueEqual(1, out.getInt("slots"), "按占用料箱计费");
        helper.assertValueEqual(4L, out.getLong("total"), "total=4");

        CompoundTag findArgs = labelArgs("host-miniload");
        findArgs.putString("ITEM", "minecraft:sand");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocFindCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), findArgs, out),
                "loc_find 应完成");
        helper.assertValueEqual(1, out.getInt("found"), "找到沙");
        helper.assertValueEqual(0, out.getInt("slot"), "沙在槽 0");
        helper.assertValueEqual(4, out.getInt("count"), "沙 4");
        helper.assertValueEqual(1, out.getInt("scanned"), "只扫 1 格");

        // loc_take + provider handle 取出守恒
        CompoundTag takeArgs = labelArgs("host-miniload");
        takeArgs.putString("ITEM", "minecraft:sand");
        takeArgs.putInt("QTY", 2);
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocTakeCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), takeArgs, out),
                "loc_take 应完成");
        helper.assertValueEqual(2, out.getInt("taken"), "取出沙 2");
        helper.assertValueEqual(1, out.getInt("ok"), "取满");
        helper.assertValueEqual(2L, host.totalCount(), "剩 2 沙");

        InventoryHandle handle = StorageInventoryProvider.INSTANCE.handle(level, abs, null);
        helper.assertTrue(handle != null, "MiniLoad 宿主应提供 handle");
        helper.assertValueEqual(2, handle.extract(s -> s.is(Items.SAND), 10, false).getCount(), "handle 取出余下 2 沙");
        helper.assertValueEqual(0, host.occupied(), "取空后无占用");

        helper.assertTrue(level.destroyBlock(abs, false), "拆除料箱穿梭库应成功");
        helper.assertFalse(hasEntryAt(directory, "host-miniload", abs), "拆除后目录应注销该坐标的标签登记");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void storage_host_lanerack_provider_and_loc_commands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WarehouseDirectory directory = WarehouseDirectory.get(level);
        clearLabel(directory, "host-lanerack");

        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.DRIVE_IN_RACK.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof LaneRackBlockEntity, "驶入式货架方块实体应存在");
        LaneRackBlockEntity host = (LaneRackBlockEntity) level.getBlockEntity(abs);
        host.setLabel("host-lanerack");

        // handle 入库：LIFO 巷道 0 依次压入铁 64、金 30 → 队首为金
        InventoryHandle handle = StorageInventoryProvider.INSTANCE.handle(level, abs, null);
        helper.assertTrue(handle != null, "LaneRack 宿主应提供 handle");
        helper.assertTrue(handle.insert(new ItemStack(Items.IRON_INGOT, 64), false).isEmpty(), "入库铁 64");
        helper.assertTrue(handle.insert(new ItemStack(Items.GOLD_INGOT, 30), false).isEmpty(), "入库金 30");
        helper.assertValueEqual(32, host.slots(), "4 巷道 × 深度 8 = 32 库位");
        helper.assertValueEqual(2, host.occupied(), "占 2 库位");
        helper.assertValueEqual(94L, host.totalCount(), "总量 94");

        // snapshot 按 巷道 × 深度 展开：槽 0 金 30，槽 1 铁 64
        List<ItemStack> snapshot = host.snapshot();
        helper.assertValueEqual(32, snapshot.size(), "snapshot 长度 = 库位总数");
        helper.assertTrue(snapshot.get(0).is(Items.GOLD_INGOT), "槽 0 金（队首）");
        helper.assertValueEqual(30, snapshot.get(0).getCount(), "槽 0 金 30");
        helper.assertTrue(snapshot.get(1).is(Items.IRON_INGOT), "槽 1 铁");
        helper.assertValueEqual(64, snapshot.get(1).getCount(), "槽 1 铁 64");

        InventoryView view = StorageInventoryProvider.INSTANCE.view(level, abs, null);
        helper.assertTrue(view != null, "LaneRack 宿主应提供整库 view");
        helper.assertValueEqual(2, view.slots(), "视图只列占用库位");
        helper.assertTrue(view.get(0).is(Items.GOLD_INGOT), "视图槽 0 金");

        CompoundTag summaryArgs = labelArgs("host-lanerack");
        CompoundTag out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocSummaryCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs),
                        summaryArgs, out), "loc_summary 应完成");
        helper.assertValueEqual(32, out.getInt("slots"), "slots=32");
        helper.assertValueEqual(2, out.getInt("occupied"), "occupied=2");
        helper.assertValueEqual(30, out.getInt("free"), "free=30");
        helper.assertValueEqual(94L, out.getLong("total"), "total=94");
        helper.assertValueEqual(2, out.getInt("kinds"), "kinds=2");

        CompoundTag countArgs = labelArgs("host-lanerack");
        countArgs.putString("ITEM", "minecraft:iron_ingot");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocCountCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), countArgs, out),
                "loc_count 应完成");
        helper.assertValueEqual(64L, out.getLong("count"), "铁 64");
        helper.assertValueEqual(2, out.getInt("slots"), "按占用库位计费");
        helper.assertValueEqual(94L, out.getLong("total"), "total=94");

        CompoundTag findArgs = labelArgs("host-lanerack");
        findArgs.putString("ITEM", "minecraft:iron_ingot");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocFindCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), findArgs, out),
                "loc_find 应完成");
        helper.assertValueEqual(1, out.getInt("found"), "找到铁");
        helper.assertValueEqual(1, out.getInt("slot"), "铁在槽 1");
        helper.assertValueEqual(64, out.getInt("count"), "铁 64");
        helper.assertValueEqual(2, out.getInt("scanned"), "扫 0/1 两格");

        // loc_take 取队首金；loc_put 再压入沙到队首
        CompoundTag takeArgs = labelArgs("host-lanerack");
        takeArgs.putString("ITEM", "minecraft:gold_ingot");
        takeArgs.putInt("QTY", 30);
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocTakeCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), takeArgs, out),
                "loc_take 应完成");
        helper.assertValueEqual(30, out.getInt("taken"), "取出金 30");
        helper.assertValueEqual(1, out.getInt("ok"), "取满");
        helper.assertValueEqual(1, host.occupied(), "剩 1 托");

        CompoundTag putArgs = labelArgs("host-lanerack");
        putArgs.putString("ITEM", "minecraft:sand");
        putArgs.putInt("QTY", 10);
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocPutCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), putArgs, out),
                "loc_put 应完成");
        helper.assertValueEqual(10, out.getInt("inserted"), "入库沙 10");
        helper.assertValueEqual(2, host.occupied(), "占 2 托");
        helper.assertValueEqual(74L, host.totalCount(), "total=64+10=74");
        helper.assertTrue(host.snapshot().get(0).is(Items.SAND), "LIFO 新托在队首槽 0");

        while (!host.extract(s -> true, 64, false).isEmpty()) {}
        helper.assertTrue(level.destroyBlock(abs, false), "拆除驶入式货架应成功");
        helper.assertFalse(hasEntryAt(directory, "host-lanerack", abs), "拆除后目录应注销该坐标的标签登记");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void storage_host_yard_provider_and_loc_commands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WarehouseDirectory directory = WarehouseDirectory.get(level);
        clearLabel(directory, "host-yard");
        List<StorageEvent> events = new ArrayList<>();
        StorageEvent.Listener listener = events::add;
        MiApi.storage().addListener(listener);
        try {
            // 相对高度 31：与 YardGameTests 的 1/11/21 错开，避免跨用例同高误配对
            BlockPos rel = new BlockPos(2, 31, 2);
            helper.setBlock(rel, MiStorageBlocks.YARD_STAKE.get());
            BlockPos abs = helper.absolutePos(rel);
            helper.assertTrue(level.getBlockEntity(abs) instanceof YardStakeBlockEntity, "堆场标桩方块实体应存在");
            YardStakeBlockEntity host = (YardStakeBlockEntity) level.getBlockEntity(abs);
            host.setLabel("host-yard");
            helper.assertTrue(hasEntryAt(directory, "host-yard", abs), "标桩 setLabel 应登记到库位数据库");

            // loc_put 按标签入库 100 沙（按 64 分批 → 两条 STORE 事件合计 100）
            events.clear();
            CompoundTag putArgs = labelArgs("host-yard");
            putArgs.putString("ITEM", "minecraft:sand");
            putArgs.putInt("QTY", 100);
            CompoundTag out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocPutCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), putArgs, out),
                    "堆场 loc_put 应完成");
            helper.assertValueEqual(100, out.getInt("inserted"), "入库沙 100");
            helper.assertValueEqual(1, out.getInt("ok"), "全部入库");
            helper.assertValueEqual(1, host.slots(), "堆场按 1 库位计");
            helper.assertValueEqual(1, host.occupied(), "有存量 occupied=1");
            helper.assertValueEqual(100L, host.totalCount(), "totalCount=100");
            helper.assertValueEqual(100L, host.countItem(Items.SAND), "countItem 沙 100");
            helper.assertValueEqual(1, host.kinds(), "kinds=1");
            long storeEvents = events.stream()
                    .filter(e -> e.kind() == StorageEvent.Kind.STORE
                            && abs.equals(e.warehouse()) && e.stack().is(Items.SAND))
                    .mapToLong(e -> e.stack().getCount())
                    .sum();
            helper.assertValueEqual(100L, storeEvents, "堆场入库推 STORE 事件（沙合计 100）");

            InventoryView view = StorageInventoryProvider.INSTANCE.view(level, abs, null);
            helper.assertTrue(view != null, "堆场宿主应提供整库 view");
            helper.assertValueEqual(1, view.slots(), "视图 1 槽");
            helper.assertTrue(view.get(0).is(Items.SAND), "视图槽 0 沙");
            helper.assertValueEqual(100, view.get(0).getCount(), "视图槽 0 沙 100");

            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocSummaryCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs),
                            labelArgs("host-yard"), out), "堆场 loc_summary 应完成");
            helper.assertValueEqual(1, out.getInt("found"), "找到堆场宿主");
            helper.assertValueEqual(1, out.getInt("slots"), "slots=1");
            helper.assertValueEqual(1, out.getInt("occupied"), "occupied=1");
            helper.assertValueEqual(0, out.getInt("free"), "free=0");
            helper.assertValueEqual(100L, out.getLong("total"), "total=100");
            helper.assertValueEqual(1, out.getInt("kinds"), "kinds=1");
            helper.assertValueEqual("host-yard", out.getString("label"), "回传标签");

            CompoundTag countArgs = labelArgs("host-yard");
            countArgs.putString("ITEM", "minecraft:sand");
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocCountCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), countArgs, out),
                    "堆场 loc_count 应完成");
            helper.assertValueEqual(100L, out.getLong("count"), "沙 100");
            helper.assertValueEqual(100L, out.getLong("available"), "可用 100");
            helper.assertValueEqual(1, out.getInt("slots"), "按占用库位计费");
            helper.assertValueEqual(100L, out.getLong("total"), "total=100");
            helper.assertValueEqual(1, out.getInt("kinds"), "kinds=1");

            CompoundTag findArgs = labelArgs("host-yard");
            findArgs.putString("ITEM", "minecraft:sand");
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocFindCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), findArgs, out),
                    "堆场 loc_find 应完成");
            helper.assertValueEqual(1, out.getInt("found"), "找到沙");
            helper.assertValueEqual(0, out.getInt("slot"), "槽 0");
            helper.assertValueEqual(100, out.getInt("count"), "沙 100");
            helper.assertValueEqual(1, out.getInt("scanned"), "扫 1 格");

            // loc_take 取 40：推 RETRIEVE 事件，余量经 provider handle 取出
            events.clear();
            CompoundTag takeArgs = labelArgs("host-yard");
            takeArgs.putString("ITEM", "minecraft:sand");
            takeArgs.putInt("QTY", 40);
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocTakeCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), takeArgs, out),
                    "堆场 loc_take 应完成");
            helper.assertValueEqual(40, out.getInt("taken"), "取出沙 40");
            helper.assertValueEqual(1, out.getInt("ok"), "取满");
            helper.assertValueEqual(60L, host.totalCount(), "剩 60 沙");
            long retrieveEvents = events.stream()
                    .filter(e -> e.kind() == StorageEvent.Kind.RETRIEVE
                            && abs.equals(e.warehouse()) && e.stack().is(Items.SAND))
                    .mapToLong(e -> e.stack().getCount())
                    .sum();
            helper.assertValueEqual(40L, retrieveEvents, "堆场出料推 RETRIEVE 事件（沙合计 40）");

            InventoryHandle handle = StorageInventoryProvider.INSTANCE.handle(level, abs, null);
            helper.assertTrue(handle != null, "堆场宿主应提供 handle");
            helper.assertValueEqual(60, handle.extract(s -> s.is(Items.SAND), 100, false).getCount(),
                    "handle 取出余下 60 沙");
            helper.assertValueEqual(0, host.occupied(), "取空后 occupied=0");

            helper.assertTrue(level.destroyBlock(abs, false), "拆除堆场标桩应成功");
            helper.assertFalse(hasEntryAt(directory, "host-yard", abs), "拆除后目录应注销该坐标的标签登记");
        } finally {
            MiApi.storage().removeListener(listener);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void crate_label_directory_and_loc_commands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WarehouseDirectory directory = WarehouseDirectory.get(level);
        clearLabel(directory, "host-crate");

        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.CRATE_IRON.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof CrateBlockEntity, "工业箱方块实体应存在");
        CrateBlockEntity crate = (CrateBlockEntity) level.getBlockEntity(abs);
        crate.setLabel("host-crate");
        helper.assertTrue(hasEntryAt(directory, "host-crate", abs), "工业箱 setLabel 应登记到库位数据库");
        WarehouseDirectory.Entry entry = directory.entry(abs);
        helper.assertTrue(entry != null && entry.slots() == crate.slots(), "目录记录容量 = 箱槽数");

        java.util.List<io.github.muxue1230.mi.api.storage.StorageEvent> events = new java.util.ArrayList<>();
        io.github.muxue1230.mi.api.storage.StorageEvent.Listener listener = events::add;
        io.github.muxue1230.mi.api.MiApi.storage().addListener(listener);
        try {
            events.clear();

            CompoundTag putArgs = labelArgs("host-crate");
            putArgs.putString("ITEM", "minecraft:iron_ingot");
            putArgs.putInt("QTY", 100);
            CompoundTag out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocPutCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), putArgs, out),
                    "工业箱按标签 loc_put 应完成");
            helper.assertValueEqual(100, out.getInt("inserted"), "入库铁 100");
            helper.assertValueEqual(1, out.getInt("ok"), "全部入库");
            long stores = events.stream()
                    .filter(e -> e.kind() == io.github.muxue1230.mi.api.storage.StorageEvent.Kind.STORE
                            && abs.equals(e.warehouse())
                            && e.stack().is(Items.IRON_INGOT))
                    .mapToLong(e -> e.stack().getCount()).sum();
            helper.assertValueEqual(100L, stores, "工业箱 loc_put 应推 STORE 合计 100（仓库坐标=工业箱）");
            int stored = 0;
            for (int i = 0; i < crate.getContainerSize(); i++) {
                stored += crate.getItem(i).getCount();
            }
            helper.assertValueEqual(100, stored, "箱内实际 100 铁");

            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocSummaryCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs),
                            labelArgs("host-crate"), out), "工业箱按标签 loc_summary 应完成");
            helper.assertValueEqual(1, out.getInt("found"), "找到工业箱");
            helper.assertValueEqual(54, out.getInt("slots"), "slots=工业箱容量 54");
            helper.assertValueEqual(2, out.getInt("occupied"), "占 2 槽");
            helper.assertValueEqual(52, out.getInt("free"), "free=54-2=52");
            helper.assertValueEqual(100L, out.getLong("total"), "total=100");
            helper.assertValueEqual(1, out.getInt("kinds"), "kinds=1");
            helper.assertValueEqual("host-crate", out.getString("label"), "回传标签");

            CompoundTag countArgs = labelArgs("host-crate");
            countArgs.putString("ITEM", "minecraft:iron_ingot");
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocCountCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), countArgs, out),
                    "工业箱按标签 loc_count 应完成");
            helper.assertValueEqual(1, out.getInt("found"), "找到工业箱");
            helper.assertValueEqual(100L, out.getLong("count"), "铁 100");
            helper.assertValueEqual(100L, out.getLong("available"), "可用 100");
            helper.assertValueEqual(2, out.getInt("slots"), "loc_count 的 slots=占用库位 2");
            helper.assertTrue(Math.abs(crate.readControl("SLOTS") - 54.0) < 1e-9, "工业箱 ControlPoint SLOTS=54");
            helper.assertTrue(Math.abs(crate.readControl("OCCUPIED") - 2.0) < 1e-9, "工业箱 ControlPoint OCCUPIED=2");
            helper.assertTrue(Math.abs(crate.readControl("FREE") - 52.0) < 1e-9, "工业箱 ControlPoint FREE=52");
            helper.assertTrue(Math.abs(crate.readControl("TOTAL") - 100.0) < 1e-9, "工业箱 ControlPoint TOTAL=100");
            helper.assertTrue(Math.abs(crate.readControl("KINDS") - 1.0) < 1e-9, "工业箱 ControlPoint KINDS=1");
            helper.assertTrue(Math.abs(crate.readControl("COUNT:minecraft:iron_ingot") - 100.0) < 1e-9,
                    "工业箱 ControlPoint COUNT 铁=100");

            CompoundTag findArgs = labelArgs("host-crate");
            findArgs.putString("ITEM", "minecraft:iron_ingot");
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocFindCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), findArgs, out),
                    "工业箱按标签 loc_find 应完成");
            helper.assertValueEqual(1, out.getInt("found"), "找到铁");
            helper.assertValueEqual(0, out.getInt("slot"), "槽 0");
            helper.assertValueEqual(64, out.getInt("count"), "槽 0 铁 64");
            helper.assertValueEqual(1, out.getInt("scanned"), "扫 1 槽");

            events.clear();
            CompoundTag takeArgs = labelArgs("host-crate");
            takeArgs.putString("ITEM", "minecraft:iron_ingot");
            takeArgs.putInt("QTY", 40);
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocTakeCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), takeArgs, out),
                    "工业箱按标签 loc_take 应完成");
            helper.assertValueEqual(40, out.getInt("taken"), "取出铁 40");
            helper.assertValueEqual(1, out.getInt("ok"), "取满");
            long retrieves = events.stream()
                    .filter(e -> e.kind() == io.github.muxue1230.mi.api.storage.StorageEvent.Kind.RETRIEVE
                            && abs.equals(e.warehouse())
                            && e.stack().is(Items.IRON_INGOT))
                    .mapToLong(e -> e.stack().getCount()).sum();
            helper.assertValueEqual(40L, retrieves, "工业箱 loc_take 应推 RETRIEVE 合计 40（仓库坐标=工业箱）");
            stored = 0;
            for (int i = 0; i < crate.getContainerSize(); i++) {
                stored += crate.getItem(i).getCount();
            }
            helper.assertValueEqual(60, stored, "箱内剩 60 铁");

            crate.clearContent();
            helper.assertTrue(level.destroyBlock(abs, false), "拆除工业箱应成功");
            helper.assertFalse(hasEntryAt(directory, "host-crate", abs), "拆除后目录应注销该坐标的标签登记");
        } finally {
            io.github.muxue1230.mi.api.MiApi.storage().removeListener(listener);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void storage_host_reserve_commit_flow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WarehouseDirectory directory = WarehouseDirectory.get(level);
        clearLabel(directory, "host-reserve");

        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.MINILOAD.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof MiniLoadBlockEntity, "料箱穿梭库方块实体应存在");
        MiniLoadBlockEntity host = (MiniLoadBlockEntity) level.getBlockEntity(abs);
        host.setLabel("host-reserve");
        helper.assertTrue(host.insert(new ItemStack(Items.SAND, 50), false).isEmpty(), "入库沙 50");

        CompoundTag countArgs = labelArgs("host-reserve");
        countArgs.putString("ITEM", "minecraft:sand");
        CompoundTag out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocCountCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), countArgs, out),
                "预留前 loc_count 应完成");
        helper.assertValueEqual(50L, out.getLong("available"), "无预留时可用 50");

        CompoundTag reserveArgs = labelArgs("host-reserve");
        reserveArgs.putString("ITEM", "minecraft:sand");
        reserveArgs.putInt("QTY", 20);
        reserveArgs.putInt("TTL", 60);
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocReserveCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), reserveArgs, out),
                "loc_reserve 应完成");
        helper.assertValueEqual(1, out.getInt("ok"), "预留成立");
        helper.assertValueEqual(20, out.getInt("count"), "预留 20");
        String reservationId = out.getString("uuid");
        helper.assertFalse(reservationId.isEmpty(), "应返回预留 uuid");

        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocCountCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), countArgs, out),
                "预留后 loc_count 应完成");
        helper.assertValueEqual(50L, out.getLong("count"), "总量仍 50");
        helper.assertValueEqual(30L, out.getLong("available"), "可用扣减为 30");

        CompoundTag commitArgs = new CompoundTag();
        commitArgs.putString("UUID", reservationId);
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocCommitCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), commitArgs, out),
                "loc_commit 应完成");
        helper.assertValueEqual(1, out.getInt("ok"), "提交成功");
        helper.assertValueEqual(20L, out.getLong("total"), "提交取走 20");
        helper.assertValueEqual("COMMITTED", out.getString("status"), "状态 COMMITTED");
        helper.assertValueEqual(30L, host.totalCount(), "宿主剩 30 沙");

        // 超过可用的预留不成立（ok=0）
        CompoundTag tooMany = labelArgs("host-reserve");
        tooMany.putString("ITEM", "minecraft:sand");
        tooMany.putInt("QTY", 50);
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocReserveCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), tooMany, out),
                "超额预留应正常返回");
        helper.assertValueEqual(0, out.getInt("ok"), "超额预留不成立");

        // 预留 10 后释放：可用恢复 30
        CompoundTag reserve10 = labelArgs("host-reserve");
        reserve10.putString("ITEM", "minecraft:sand");
        reserve10.putInt("QTY", 10);
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocReserveCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), reserve10, out),
                "loc_reserve 10 应完成");
        helper.assertValueEqual(1, out.getInt("ok"), "预留 10 成立");
        CompoundTag releaseArgs = new CompoundTag();
        releaseArgs.putString("UUID", out.getString("uuid"));
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocReleaseCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), releaseArgs, out),
                "loc_release 应完成");
        helper.assertValueEqual(1, out.getInt("ok"), "释放成功");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocCountCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), countArgs, out),
                "释放后 loc_count 应完成");
        helper.assertValueEqual(30L, out.getLong("available"), "释放后可用恢复 30");

        while (!host.extract(s -> true, 64, false).isEmpty()) {}
        helper.assertTrue(level.destroyBlock(abs, false), "拆除料箱穿梭库应成功");
        helper.assertFalse(hasEntryAt(directory, "host-reserve", abs), "拆除后目录应注销该坐标的标签登记");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void storage_host_rack_controller_unified(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WarehouseDirectory directory = WarehouseDirectory.get(level);
        clearLabel(directory, "host-rack");
        List<StorageEvent> events = new ArrayList<>();
        StorageEvent.Listener listener = events::add;
        MiApi.storage().addListener(listener);
        try {
            BlockPos rel = new BlockPos(2, 1, 2);
            helper.setBlock(rel, MiStorageBlocks.RACK_CONTROLLER.get());
            BlockPos abs = helper.absolutePos(rel);
            helper.assertTrue(level.getBlockEntity(abs) instanceof RackControllerBlockEntity, "货架控制器方块实体应存在");
            RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(abs);
            helper.assertTrue(host instanceof StorageHost, "货架控制器应实现统一整库宿主");
            host.setLabel("host-rack");
            helper.assertTrue(hasEntryAt(directory, "host-rack", abs), "货架控制器 setLabel 应登记到库位数据库");

            events.clear();
            helper.assertTrue(host.insert(new ItemStack(Items.IRON_INGOT, 32), false).isEmpty(), "入库铁 32");
            helper.assertValueEqual(1, host.occupied(), "occupied=1");
            helper.assertValueEqual(32L, host.totalCount(), "totalCount=32");
            helper.assertValueEqual(32L, host.countItem(Items.IRON_INGOT), "countItem 铁 32");
            long storeEvents = events.stream()
                    .filter(e -> e.kind() == StorageEvent.Kind.STORE
                            && abs.equals(e.warehouse()) && e.stack().is(Items.IRON_INGOT))
                    .mapToLong(e -> e.stack().getCount())
                    .sum();
            helper.assertValueEqual(32L, storeEvents, "入库推 STORE 事件 32");

            InventoryView view = StorageInventoryProvider.INSTANCE.view(level, abs, null);
            helper.assertTrue(view != null, "货架控制器应提供整库 view");
            helper.assertValueEqual(1, view.slots(), "视图 1 槽");
            helper.assertTrue(view.get(0).is(Items.IRON_INGOT), "视图槽 0 铁");

            CompoundTag putArgs = labelArgs("host-rack");
            putArgs.putString("ITEM", "minecraft:gold_ingot");
            putArgs.putInt("QTY", 16);
            CompoundTag out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocPutCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), putArgs, out),
                    "货架 loc_put 应完成");
            helper.assertValueEqual(16, out.getInt("inserted"), "入库金 16");
            helper.assertValueEqual(1, out.getInt("ok"), "全部入库");
            helper.assertValueEqual(2, host.occupied(), "occupied=2");
            helper.assertValueEqual(48L, host.totalCount(), "total=48");
            helper.assertValueEqual(2, host.kinds(), "kinds=2");

            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocSummaryCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs),
                            labelArgs("host-rack"), out), "货架 loc_summary 应完成");
            helper.assertValueEqual(1, out.getInt("found"), "found=1");
            helper.assertValueEqual(128, out.getInt("slots"), "slots=128");
            helper.assertValueEqual(2, out.getInt("occupied"), "occupied=2");
            helper.assertValueEqual(126, out.getInt("free"), "free=126");
            helper.assertValueEqual(48L, out.getLong("total"), "total=48");
            helper.assertValueEqual(2, out.getInt("kinds"), "kinds=2");
            helper.assertValueEqual("host-rack", out.getString("label"), "回传标签");

            CompoundTag findArgs = labelArgs("host-rack");
            findArgs.putString("ITEM", "minecraft:gold_ingot");
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE,
                    new LocFindCommand().execute(new LocCommandGameTests.StubPlcContext(level, abs), findArgs, out),
                    "货架 loc_find 应完成");
            helper.assertValueEqual(1, out.getInt("found"), "找到金");
            helper.assertValueEqual(1, out.getInt("slot"), "金在槽 1");
            helper.assertValueEqual(16, out.getInt("count"), "金 16");

            events.clear();
            InventoryHandle handle = StorageInventoryProvider.INSTANCE.handle(level, abs, null);
            helper.assertTrue(handle != null, "货架控制器应提供 handle");
            helper.assertValueEqual(32, handle.extract(s -> s.is(Items.IRON_INGOT), 64, false).getCount(),
                    "handle 取出铁 32");
            long retrieveEvents = events.stream()
                    .filter(e -> e.kind() == StorageEvent.Kind.RETRIEVE
                            && abs.equals(e.warehouse()) && e.stack().is(Items.IRON_INGOT))
                    .mapToLong(e -> e.stack().getCount())
                    .sum();
            helper.assertValueEqual(32L, retrieveEvents, "出库推 RETRIEVE 事件 32");
            helper.assertValueEqual(1, host.occupied(), "剩 1 托金");

            while (!host.extract(s -> true, 64, false).isEmpty()) {}
            helper.assertTrue(level.destroyBlock(abs, false), "拆除货架控制器应成功");
            helper.assertFalse(hasEntryAt(directory, "host-rack", abs), "拆除后目录应注销该坐标的标签登记");
        } finally {
            MiApi.storage().removeListener(listener);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void storage_host_silo_and_bulksilo_loc_commands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WarehouseDirectory directory = WarehouseDirectory.get(level);
        clearLabel(directory, "host-silo");
        clearLabel(directory, "host-bulksilo");

        // 料仓：1 个散料库位
        BlockPos siloRel = new BlockPos(2, 1, 2);
        helper.setBlock(siloRel, MiStorageBlocks.SILO.get());
        BlockPos siloAbs = helper.absolutePos(siloRel);
        helper.assertTrue(level.getBlockEntity(siloAbs) instanceof SiloBlockEntity, "料仓方块实体应存在");
        SiloBlockEntity silo = (SiloBlockEntity) level.getBlockEntity(siloAbs);
        silo.setLabel("host-silo");
        helper.assertTrue(directory.findByLabel("host-silo").filter(siloAbs::equals).isPresent(),
                "料仓 setLabel 应登记到库位数据库");

        CompoundTag out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocSummaryCommand().execute(new LocCommandGameTests.StubPlcContext(level, siloAbs),
                        labelArgs("host-silo"), out), "空料仓 loc_summary 应完成");
        helper.assertValueEqual(1, out.getInt("found"), "找到料仓宿主");
        helper.assertValueEqual(1, out.getInt("slots"), "散料仓按 1 库位计");
        helper.assertValueEqual(0, out.getInt("occupied"), "空仓 occupied=0");
        helper.assertValueEqual(1, out.getInt("free"), "空仓 free=1");
        helper.assertValueEqual(0L, out.getLong("total"), "空仓 total=0");
        helper.assertValueEqual(0, out.getInt("kinds"), "空仓 kinds=0");

        CompoundTag putArgs = labelArgs("host-silo");
        putArgs.putString("ITEM", "minecraft:sand");
        putArgs.putInt("QTY", 100);
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocPutCommand().execute(new LocCommandGameTests.StubPlcContext(level, siloAbs), putArgs, out),
                "料仓 loc_put 应完成");
        helper.assertValueEqual(100, out.getInt("inserted"), "入库沙 100");
        helper.assertValueEqual(1, out.getInt("ok"), "全部入库");
        helper.assertValueEqual(1, silo.occupied(), "有存量 occupied=1");
        helper.assertValueEqual(100L, silo.totalCount(), "totalCount=100");
        helper.assertValueEqual(100L, silo.countItem(Items.SAND), "countItem 沙 100");
        helper.assertValueEqual(0L, silo.countItem(Items.IRON_INGOT), "非仓内物料 countItem=0");
        helper.assertTrue(Math.abs(silo.readControl("TOTAL") - 100.0) < 1e-9, "料仓 ControlPoint TOTAL=100");
        helper.assertTrue(Math.abs(silo.readControl("KINDS") - 1.0) < 1e-9, "料仓 ControlPoint KINDS=1");
        helper.assertTrue(Math.abs(silo.readControl("COUNT:minecraft:sand") - 100.0) < 1e-9,
                "料仓 ControlPoint COUNT 沙=100");
        helper.assertTrue(Math.abs(silo.readControl("COUNT:minecraft:iron_ingot")) < 1e-9,
                "料仓 ControlPoint COUNT 铁=0");

        InventoryView view = StorageInventoryProvider.INSTANCE.view(level, siloAbs, null);
        helper.assertTrue(view != null, "料仓宿主应提供整库 view");
        helper.assertValueEqual(1, view.slots(), "视图 1 槽");
        helper.assertTrue(view.get(0).is(Items.SAND), "视图槽 0 沙");
        helper.assertValueEqual(100, view.get(0).getCount(), "视图槽 0 沙 100");

        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocSummaryCommand().execute(new LocCommandGameTests.StubPlcContext(level, siloAbs),
                        labelArgs("host-silo"), out), "有料料仓 loc_summary 应完成");
        helper.assertValueEqual(1, out.getInt("occupied"), "occupied=1");
        helper.assertValueEqual(0, out.getInt("free"), "free=0");
        helper.assertValueEqual(100L, out.getLong("total"), "total=100");
        helper.assertValueEqual(1, out.getInt("kinds"), "kinds=1");

        CompoundTag countArgs = labelArgs("host-silo");
        countArgs.putString("ITEM", "minecraft:sand");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocCountCommand().execute(new LocCommandGameTests.StubPlcContext(level, siloAbs), countArgs, out),
                "料仓 loc_count 应完成");
        helper.assertValueEqual(100L, out.getLong("count"), "沙 100");
        helper.assertValueEqual(100L, out.getLong("available"), "可用 100");
        helper.assertValueEqual(1, out.getInt("slots"), "按占用库位计费");
        helper.assertValueEqual(100L, out.getLong("total"), "total=100");
        helper.assertValueEqual(1, out.getInt("kinds"), "kinds=1");

        CompoundTag findArgs = labelArgs("host-silo");
        findArgs.putString("ITEM", "minecraft:sand");
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocFindCommand().execute(new LocCommandGameTests.StubPlcContext(level, siloAbs), findArgs, out),
                "料仓 loc_find 应完成");
        helper.assertValueEqual(1, out.getInt("found"), "找到沙");
        helper.assertValueEqual(0, out.getInt("slot"), "槽 0");
        helper.assertValueEqual(100, out.getInt("count"), "沙 100");
        helper.assertValueEqual(1, out.getInt("scanned"), "扫 1 格");

        // 非散料物品拒收
        CompoundTag rejectArgs = labelArgs("host-silo");
        rejectArgs.putString("ITEM", "minecraft:iron_ingot");
        rejectArgs.putInt("QTY", 5);
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocPutCommand().execute(new LocCommandGameTests.StubPlcContext(level, siloAbs), rejectArgs, out),
                "非散料 loc_put 应正常返回");
        helper.assertValueEqual(0, out.getInt("inserted"), "非散料入库 0");
        helper.assertValueEqual(0, out.getInt("ok"), "非散料 ok=0");
        helper.assertValueEqual(5, out.getInt("leftover"), "剩余 5");

        CompoundTag takeArgs = labelArgs("host-silo");
        takeArgs.putString("ITEM", "minecraft:sand");
        takeArgs.putInt("QTY", 40);
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocTakeCommand().execute(new LocCommandGameTests.StubPlcContext(level, siloAbs), takeArgs, out),
                "料仓 loc_take 应完成");
        helper.assertValueEqual(40, out.getInt("taken"), "取出沙 40");
        helper.assertValueEqual(1, out.getInt("ok"), "取满");
        helper.assertValueEqual(60L, silo.totalCount(), "剩 60 沙");
        while (!silo.extract(s -> true, 64, false).isEmpty()) {}
        helper.assertValueEqual(0, silo.occupied(), "取空后 occupied=0");

        // 大型筒仓（未成型，放在 y=5，避免跨出 1..5 水平边界）：同样登记标签、可被 LOC 查询，未成型拒收
        BlockPos bulkRel = new BlockPos(3, 5, 3);
        helper.setBlock(bulkRel, MiStorageBlocks.BULK_SILO.get());
        BlockPos bulkAbs = helper.absolutePos(bulkRel);
        helper.assertTrue(level.getBlockEntity(bulkAbs) instanceof BulkSiloBlockEntity, "大型筒仓方块实体应存在");
        BulkSiloBlockEntity bulk = (BulkSiloBlockEntity) level.getBlockEntity(bulkAbs);
        bulk.setLabel("host-bulksilo");
        helper.assertTrue(directory.findByLabel("host-bulksilo").filter(bulkAbs::equals).isPresent(),
                "大型筒仓 setLabel 应登记到库位数据库");

        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocSummaryCommand().execute(new LocCommandGameTests.StubPlcContext(level, bulkAbs),
                        labelArgs("host-bulksilo"), out), "大型筒仓 loc_summary 应完成");
        helper.assertValueEqual(1, out.getInt("found"), "找到大型筒仓宿主");
        helper.assertValueEqual(1, out.getInt("slots"), "按 1 库位计");
        helper.assertValueEqual(0, out.getInt("occupied"), "未成型 occupied=0");
        helper.assertValueEqual(0L, out.getLong("total"), "未成型 total=0");

        CompoundTag bulkPutArgs = labelArgs("host-bulksilo");
        bulkPutArgs.putString("ITEM", "minecraft:sand");
        bulkPutArgs.putInt("QTY", 10);
        out = new CompoundTag();
        helper.assertValueEqual(PlcCommand.Status.DONE,
                new LocPutCommand().execute(new LocCommandGameTests.StubPlcContext(level, bulkAbs), bulkPutArgs, out),
                "未成型大型筒仓 loc_put 应正常返回");
        helper.assertValueEqual(0, out.getInt("inserted"), "未成型拒收");
        helper.assertValueEqual(0, out.getInt("ok"), "未成型 ok=0");

        helper.assertTrue(level.destroyBlock(siloAbs, false), "拆除料仓应成功");
        helper.assertTrue(level.destroyBlock(bulkAbs, false), "拆除大型筒仓应成功");
        helper.assertFalse(hasEntryAt(directory, "host-silo", siloAbs), "料仓拆除后目录应注销该坐标的标签登记");
        helper.assertFalse(hasEntryAt(directory, "host-bulksilo", bulkAbs), "大型筒仓拆除后目录应注销该坐标的标签登记");
        helper.succeed();
    }

    // ---------------- 7. Asrs 部分入库也推事件 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void asrs_partial_insert_fires_store_event(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.ASRS_SINGLE.get());
        BlockPos abs = helper.absolutePos(rel);
        AsrsBlockEntity host = (AsrsBlockEntity) level.getBlockEntity(abs);
        int slots = host.slots();

        // 填满前 slots-1 个库位，仅剩 1 个库位
        for (int i = 0; i < slots - 1; i++) {
            ItemStack pre = host.insert(new ItemStack(Items.IRON_INGOT, 64), false);
            helper.assertTrue(pre.isEmpty(), "预填库位 " + i + " 应全部入库");
        }

        List<StorageEvent> events = new ArrayList<>();
        StorageEvent.Listener listener = events::add;
        MiApi.storage().addListener(listener);
        try {
            events.clear();

            ItemStack leftover = host.insert(new ItemStack(Items.IRON_INGOT, 100), false);
            helper.assertValueEqual(36, leftover.getCount(), "仅剩 1 库位，应只收 64 剩 36");
            helper.assertValueEqual((long) slots * 64L, host.totalCount(), "总量守恒（填满全部库位）");
            long stored = events.stream()
                    .filter(e -> e.kind() == StorageEvent.Kind.STORE && abs.equals(e.warehouse())
                            && e.stack().is(Items.IRON_INGOT))
                    .mapToLong(e -> e.stack().getCount())
                    .sum();
            helper.assertValueEqual(64L, stored, "部分入库应按实际接受量推 STORE 64");

            while (!host.extract(s -> true, 64, false).isEmpty()) {}
        } finally {
            MiApi.storage().removeListener(listener);
        }
        helper.succeed();
    }

    // ---------------- 8. 大额散料存取事件按单堆上限拆分 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void silo_large_event_stack_is_split_to_max_stack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.SILO.get());
        BlockPos abs = helper.absolutePos(rel);
        SiloBlockEntity silo = (SiloBlockEntity) level.getBlockEntity(abs);

        List<StorageEvent> events = new ArrayList<>();
        StorageEvent.Listener listener = events::add;
        MiApi.storage().addListener(listener);
        try {
            events.clear();

            // 一次入库 200 沙（超过单堆 64）：事件拆成 64+64+64+8，合计守恒
            helper.assertTrue(silo.insert(new ItemStack(Items.SAND, 200), false).isEmpty(), "200 沙应全部入库");
            List<StorageEvent> stores = events.stream()
                    .filter(e -> e.kind() == StorageEvent.Kind.STORE && abs.equals(e.warehouse())
                            && e.stack().is(Items.SAND))
                    .toList();
            helper.assertValueEqual(200L, stores.stream().mapToLong(e -> e.stack().getCount()).sum(),
                    "STORE 事件总量应为 200");
            helper.assertTrue(stores.stream().allMatch(e -> e.stack().getCount() <= 64), "每条 STORE 事件不超过单堆 64");
            helper.assertValueEqual(4, stores.size(), "200 沙应拆成 4 条事件（64/64/64/8）");

            events.clear();
            ItemStack taken = silo.extract(s -> s.is(Items.SAND), 150, false);
            helper.assertValueEqual(150, taken.getCount(), "一次取出 150 沙");
            List<StorageEvent> retrieves = events.stream()
                    .filter(e -> e.kind() == StorageEvent.Kind.RETRIEVE && abs.equals(e.warehouse())
                            && e.stack().is(Items.SAND))
                    .toList();
            helper.assertValueEqual(150L, retrieves.stream().mapToLong(e -> e.stack().getCount()).sum(),
                    "RETRIEVE 事件总量应为 150");
            helper.assertTrue(retrieves.stream().allMatch(e -> e.stack().getCount() <= 64),
                    "每条 RETRIEVE 事件不超过单堆 64");

            // 清空避免拆除污染全局掉落队列
            while (!silo.extract(s -> true, 64, false).isEmpty()) {}
        } finally {
            MiApi.storage().removeListener(listener);
        }
        helper.succeed();
    }
}
