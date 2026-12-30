package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.Subscription;
import io.github.muxue1230.mi.api.control.DataLabeled;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.multiblock.StructureApi;
import io.github.muxue1230.mi.api.plc.PlcEvent;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * mi-api 0.9.0 / Core 0.8.2 四项新接口端到端联测：
 * <ol>
 *   <li>仓储入出库事件自动转发至 PLC / 基础控制器（{@code mi_event} / {@code mi_event_value}）、
 *       {@code PlcApi.subscribe} 可关闭句柄、{@code StorageApi.removeListener}、模拟不发事件；</li>
 *   <li>扫描门命中过滤经 {@code PlcApi.postEvent} 推送自定义正整数事件码；</li>
 *   <li>{@code StructureApi.structureAt / membersAt / logicAt}（含未加载坐标安全查询，不加载区块）
 *       与 {@code onFluidSpill / spilledFluidAt}。</li>
 * </ol>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class Api090IntegrationGameTests {
    private static final String TEMPLATE = "empty";

    public Api090IntegrationGameTests() {}

    private static Block coreBlock(String path) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("mi", path));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 240)
    public void rack_and_port_events_drive_basic_controller_and_plc_subscribe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block controllerBlock = coreBlock("basic_controller");
        Block valveBlock = coreBlock("valve");
        helper.assertTrue(controllerBlock != Blocks.AIR, "Core 方块 mi:basic_controller 应存在");
        helper.assertTrue(valveBlock != Blocks.AIR, "Core 方块 mi:valve 应存在");

        // 布局收在 rel 2..4，避免越出 1x1x1 模板邻居格（6 格间距）
        BlockPos ctrlRel = new BlockPos(2, 1, 2);
        BlockPos rackRel = new BlockPos(3, 1, 2);
        BlockPos portRel = new BlockPos(4, 1, 2);
        BlockPos valveRel = new BlockPos(2, 1, 3);

        helper.setBlock(ctrlRel, controllerBlock.defaultBlockState());
        helper.setBlock(rackRel, MiStorageBlocks.RACK_CONTROLLER.get());
        helper.setBlock(portRel, MiStorageBlocks.ACCESS_PORT.get());
        helper.setBlock(valveRel, valveBlock.defaultBlockState());

        BlockPos ctrlAbs = helper.absolutePos(ctrlRel);
        BlockPos rackAbs = helper.absolutePos(rackRel);
        BlockPos portAbs = helper.absolutePos(portRel);
        BlockPos valveAbs = helper.absolutePos(valveRel);

        RackControllerBlockEntity rack = (RackControllerBlockEntity) level.getBlockEntity(rackAbs);
        AccessPortBlockEntity port = (AccessPortBlockEntity) level.getBlockEntity(portAbs);
        BlockEntity valveBe = level.getBlockEntity(valveAbs);
        BlockEntity ctrlBe = level.getBlockEntity(ctrlAbs);
        helper.assertTrue(rack != null && port != null && valveBe instanceof DataLabeled && ctrlBe != null,
                "基础控制器、货架、存取口与阀门应全部就绪");

        // 预建 1 托铁锭（1 件），让后续散件 topUp 补货 5 件生效
        PalletRegistry registry = PalletRegistry.get(level);
        UUID palletId = registry.create(Items.IRON_INGOT, 1, null);
        rack.storage().insertPallet(registry.get(palletId));
        rack.setLabel("rackev");
        ((DataLabeled) valveBe).setLabel("valveev");
        port.serverTick();
        helper.assertTrue(port.bound(), "存取口应绑定邻接货架");

        List<PlcEvent> plcEvents = new ArrayList<>();
        Subscription plcSub = MiApi.plc().subscribe(e -> {
            if (e.level() == level && e.source().equals(rackAbs)) {
                plcEvents.add(e);
            }
        });
        List<StorageEvent> storageEvents = new ArrayList<>();
        StorageEvent.Listener storageListener = e -> {
            if (e.level() == level && e.warehouse().equals(rackAbs)) {
                storageEvents.add(e);
            }
        };
        MiApi.storage().addListener(storageListener);

        Runnable cleanup = () -> {
            plcSub.close();
            MiApi.storage().removeListener(storageListener);
        };

        try {
            Method setProgram = ctrlBe.getClass().getMethod("setProgram", String.class);
            Method buildError = ctrlBe.getClass().getMethod("buildError");
            Method opening = valveBe.getClass().getMethod("opening");
            String program = "#!MI-PLC 2\n"
                    + "#@language basic\n"
                    + "#@name g090-events\n"
                    + "#@target basic\n"
                    + "IF rackev.mi_event = 1 AND rackev.mi_event_value = 5 THEN VALVE valveev 55\n"
                    + "IF rackev.mi_event = 2 AND rackev.mi_event_value = 2 THEN VALVE valveev 22\n";
            setProgram.invoke(ctrlBe, program);
            helper.assertTrue("".equals(buildError.invoke(ctrlBe)),
                    "事件规则应编译通过，buildError=" + buildError.invoke(ctrlBe));

            // 先让基础控制器扫描一次（建立事件读者游标）
            helper.runAfterDelay(25, () -> {
                try {
                    // 模拟补货与模拟取货：均不得触发任何事件（此时架上预置 1 件，模拟取 2 应返回 1）
                    helper.assertTrue(port.insert(new ItemStack(Items.IRON_INGOT, 5), true).isEmpty(), "模拟补货 5 应可收");
                    helper.assertValueEqual(1, port.extract(s -> s.is(Items.IRON_INGOT), 2, true).getCount(),
                            "模拟取货 2 应返回架上预置的 1 件");
                    helper.assertValueEqual(0, plcEvents.size(), "模拟操作不得产生 PlcEvent");
                    helper.assertValueEqual(0, storageEvents.size(), "模拟操作不得产生 StorageEvent");

                    // 真实经存取口补货 5 件 -> 自动转发为 STORE(1, 5)
                    helper.assertTrue(port.insert(new ItemStack(Items.IRON_INGOT, 5), false).isEmpty(), "真实补货 5 件");
                    helper.assertValueEqual(1, plcEvents.size(), "真实补货应产生 1 条 PlcEvent");
                    helper.assertValueEqual(PlcEvent.STORE, plcEvents.get(0).code(), "应为入库事件码 1");
                    helper.assertValueEqual(5, plcEvents.get(0).value(), "入库事件值应为 5");
                    helper.assertValueEqual(1, storageEvents.size(), "StorageEvent 监听器也应收到 1 条");

                    GametestWait.waitUntil(helper, () -> {
                        try {
                            return ((Integer) opening.invoke(valveBe)) == 55;
                        } catch (ReflectiveOperationException e) {
                            return false;
                        }
                    }, 80, () -> {
                        try {
                            // 真实经存取口取货 2 件 -> 自动转发为 RETRIEVE(2, 2)
                            helper.assertValueEqual(2, port.extract(s -> s.is(Items.IRON_INGOT), 2, false).getCount(),
                                    "真实取货 2 件");
                            helper.assertValueEqual(2, plcEvents.size(), "真实取货应产生第 2 条 PlcEvent");
                            helper.assertValueEqual(PlcEvent.RETRIEVE, plcEvents.get(1).code(), "应为出库事件码 2");
                            helper.assertValueEqual(2, plcEvents.get(1).value(), "出库事件值应为 2");

                            GametestWait.waitUntil(helper, () -> {
                                try {
                                    return ((Integer) opening.invoke(valveBe)) == 22;
                                } catch (ReflectiveOperationException e) {
                                    return false;
                                }
                            }, 80, () -> {
                                try {
                                    // 关闭订阅与注销监听（含幂等性校验）：后续操作不再收到通知
                                    plcSub.close();
                                    plcSub.close();
                                    helper.assertTrue(MiApi.storage().removeListener(storageListener),
                                            "removeListener 首次注销应返回 true");
                                    helper.assertFalse(MiApi.storage().removeListener(storageListener),
                                            "removeListener 重复注销应返回 false");

                                    int plcBefore = plcEvents.size();
                                    int storageBefore = storageEvents.size();
                                    helper.assertTrue(port.insert(new ItemStack(Items.IRON_INGOT, 1), false).isEmpty(),
                                            "关闭订阅后再补 1 件");
                                    helper.assertValueEqual(plcBefore, plcEvents.size(), "关闭 PlcApi.subscribe 后不再收事件");
                                    helper.assertValueEqual(storageBefore, storageEvents.size(),
                                            "removeListener 后不再收 StorageEvent");

                                    // 清理库存避免区域回收污染掉落队列
                                    rack.storage().drain();
                                    helper.succeed();
                                } finally {
                                    cleanup.run();
                                }
                            });
                        } catch (Throwable t) {
                            cleanup.run();
                            throw t;
                        }
                    });
                } catch (Throwable t) {
                    cleanup.run();
                    throw t;
                }
            });
        } catch (ReflectiveOperationException e) {
            cleanup.run();
            helper.fail("反射调用基础控制器失败: " + e);
        } catch (Throwable t) {
            cleanup.run();
            throw t;
        }
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void scan_gate_posts_plc_event_on_match(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos gateRel = new BlockPos(3, 1, 3);
        helper.setBlock(gateRel, MiStorageBlocks.SCAN_GATE.get());
        BlockPos gateAbs = helper.absolutePos(gateRel);
        ScanGateBlockEntity gate = (ScanGateBlockEntity) level.getBlockEntity(gateAbs);
        helper.assertTrue(gate != null, "扫描门方块实体应存在");
        gate.setFilter("label:vip");

        PalletRegistry registry = PalletRegistry.get(level);
        UUID missId = registry.create(Items.COPPER_INGOT, 10, null);
        var missRec = registry.get(missId);
        registry.update(missId, new io.github.muxue1230.mi.storage.data.PalletRecord(
                missRec.id(), missRec.item(), missRec.count(), "normal", missRec.batch(),
                missRec.container(), missRec.capacityStacks()));
        ItemStack missPallet = PalletItem.withPallet(registry.get(missId));

        UUID hitId = registry.create(Items.IRON_INGOT, 42, null);
        var hitRec = registry.get(hitId);
        registry.update(hitId, new io.github.muxue1230.mi.storage.data.PalletRecord(
                hitRec.id(), hitRec.item(), hitRec.count(), "vip-batch", hitRec.batch(),
                hitRec.container(), hitRec.capacityStacks()));
        ItemStack hitPallet = PalletItem.withPallet(registry.get(hitId));

        List<PlcEvent> events = new ArrayList<>();
        try (Subscription sub = MiApi.plc().subscribe(e -> {
            if (e.level() == level && e.source().equals(gateAbs)) {
                events.add(e);
            }
        })) {
            // 模拟不发事件
            helper.assertTrue(gate.insert(hitPallet, true).isEmpty(), "模拟放入应可收");
            helper.assertValueEqual(0, events.size(), "模拟放入不得推送 PlcEvent");

            // 不命中过滤不发事件
            helper.assertTrue(gate.insert(missPallet, false).isEmpty(), "放入未命中托盘");
            helper.assertValueEqual(0, events.size(), "未命中过滤不得推送 PlcEvent");
            helper.assertFalse(gate.extract(s -> true, 1, false).isEmpty(), "取出未命中托盘");

            // 命中过滤应经 postEvent 推送自定义正整数事件码与物品 id
            helper.assertTrue(gate.insert(hitPallet, false).isEmpty(), "放入命中托盘");
            helper.assertValueEqual(1, events.size(), "命中过滤应推送 1 条 PlcEvent");
            PlcEvent ev = events.get(0);
            helper.assertValueEqual(ScanGateBlockEntity.EVENT_SCAN_MATCH, ev.code(), "事件码应为 EVENT_SCAN_MATCH");
            helper.assertValueEqual(42, ev.value(), "事件值应为托盘件数 42");
            helper.assertValueEqual(BuiltInRegistries.ITEM.getId(Items.IRON_INGOT), ev.itemId(),
                    "itemId 应与 BuiltInRegistries.ITEM.getId 一致");

            // 清理台面避免残留掉落
            gate.extract(s -> true, 1, false);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void structure_query_and_fluid_spill_apis_work_with_core(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        StructureApi structures = MiApi.structures();
        helper.assertTrue(structures != null, "MiApi.structures() 应可用");

        // 1. 普通空气与未加载坐标：查询返回空且不触发区块加载
        BlockPos airAbs = helper.absolutePos(new BlockPos(3, 2, 3));
        helper.assertTrue(structures.structureAt(level, airAbs).isEmpty(), "空气格无结构归属");
        helper.assertTrue(structures.membersAt(level, airAbs).isEmpty(), "空气格无结构成员");
        helper.assertTrue(structures.logicAt(level, airAbs).isEmpty(), "空气格无结构逻辑");

        BlockPos farUnloaded = new BlockPos(300_000, 64, 300_000);
        helper.assertFalse(level.isLoaded(farUnloaded), "远端坐标初始未加载");
        helper.assertTrue(structures.structureAt(level, farUnloaded).isEmpty(), "未加载坐标返回空");
        helper.assertTrue(structures.membersAt(level, farUnloaded).isEmpty(), "未加载坐标成员集为空");
        helper.assertTrue(structures.logicAt(level, farUnloaded).isEmpty(), "未加载坐标逻辑为空");
        helper.assertFalse(level.isLoaded(farUnloaded), "结构查询不得加载未加载区块");

        // 2. onFluidSpill 订阅可注册并可幂等关闭；spilledFluidAt 对空气与自然水源返回空
        try (Subscription spillSub = structures.onFluidSpill((lvl, ctrl, portion) -> { })) {
            helper.assertTrue(spillSub != null, "onFluidSpill 应返回非空 Subscription");
            Optional<TemperedFluid> onAir = structures.spilledFluidAt(level, airAbs);
            helper.assertTrue(onAir.isEmpty(), "空气格 spilledFluidAt 应为空");

            BlockPos waterRel = new BlockPos(4, 2, 4);
            helper.setBlock(waterRel, Blocks.WATER.defaultBlockState());
            BlockPos waterAbs = helper.absolutePos(waterRel);
            helper.assertTrue(structures.spilledFluidAt(level, waterAbs).isEmpty(),
                    "普通水源 spilledFluidAt 应为空");
            helper.setBlock(waterRel, Blocks.AIR.defaultBlockState());
            spillSub.close(); // 幂等二次关闭（离开 try 还会再 close 一次）
        }
        helper.succeed();
    }
}
