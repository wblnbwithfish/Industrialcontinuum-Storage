package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.control.DataLabeled;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.MiStorageConfig;
import io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.block.CrateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.gas.GasHolderBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.miniload.MiniLoadBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.silo.BulkSiloBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.silo.SiloBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.tank.AtmTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.yard.YardStakeBlockEntity;
import io.github.muxue1230.mi.storage.port.RackInventoryHandle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.Map;

/**
 * 数据网络接入验收：剩余机器（工业箱 / 码垛机 / 分拣器 / 辊筒 / 存取口）补
 * {@link DataPointProvider}，称重台 / 扫描门补 {@link DataLabeled}，标签与数据点可读写。
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class DataNetworkGameTests {
    private static final String TEMPLATE = "empty";

    public DataNetworkGameTests() {}

    /** 测试用数据点收集器。 */
    private static final class Sink implements DataPointSink {
        final Map<String, Object> values = new HashMap<>();

        @Override public void put(String key, long value) { values.put(key, value); }
        @Override public void put(String key, double value) { values.put(key, value); }
        @Override public void put(String key, boolean value) { values.put(key, value); }
        @Override public void put(String key, String value) { values.put(key, value); }

        long asLong(String key) {
            return ((Number) values.get(key)).longValue();
        }

        double asDouble(String key) {
            return ((Number) values.get(key)).doubleValue();
        }

        boolean asBool(String key) {
            return (Boolean) values.get(key);
        }

        String asString(String key) {
            return (String) values.get(key);
        }
    }

    private static Sink read(GameTestHelper helper, BlockEntity be) {
        helper.assertTrue(be instanceof DataPointProvider, "方块实体应实现 DataPointProvider");
        Sink sink = new Sink();
        ((DataPointProvider) be).writeDataPoints(sink);
        return sink;
    }

    private static void label(GameTestHelper helper, BlockEntity be, String text) {
        helper.assertTrue(be instanceof DataLabeled, "方块实体应实现 DataLabeled");
        ((DataLabeled) be).setLabel(text);
        helper.assertValueEqual(text, ((DataLabeled) be).label(), "标签应可写可读");
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void machines_expose_labels_and_data_points(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 工业箱：DataPointProvider
        BlockPos crateRel = new BlockPos(2, 1, 2);
        helper.setBlock(crateRel, MiStorageBlocks.CRATE_IRON.get());
        BlockPos crateAbs = helper.absolutePos(crateRel);
        helper.assertTrue(level.getBlockEntity(crateAbs) instanceof CrateBlockEntity, "工业箱方块实体应存在");
        CrateBlockEntity crate = (CrateBlockEntity) level.getBlockEntity(crateAbs);
        label(helper, crate, "crate-dn");
        crate.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        crate.setItem(1, new ItemStack(Items.IRON_INGOT, 36));
        crate.setItem(2, new ItemStack(Items.GOLD_INGOT, 16));
        Sink crateSink = read(helper, crate);
        helper.assertValueEqual(54L, crateSink.asLong("slots"), "铁箱 54 槽");
        helper.assertValueEqual(3L, crateSink.asLong("occupied"), "占用 3 槽");
        helper.assertValueEqual(51L, crateSink.asLong("free"), "空闲 51 槽");
        helper.assertValueEqual(116L, crateSink.asLong("total"), "总数 116");
        helper.assertValueEqual(2L, crateSink.asLong("kinds"), "2 种物品");
        crate.clearContent();
        helper.assertTrue(level.destroyBlock(crateAbs, false), "拆除工业箱应成功");

        // 码垛机：DataLabeled + DataPointProvider
        BlockPos palRel = new BlockPos(4, 1, 2);
        helper.setBlock(palRel, MiStorageBlocks.PALLETIZER.get());
        BlockPos palAbs = helper.absolutePos(palRel);
        helper.assertTrue(level.getBlockEntity(palAbs) instanceof PalletMachineBlockEntity, "码垛机方块实体应存在");
        PalletMachineBlockEntity machine = (PalletMachineBlockEntity) level.getBlockEntity(palAbs);
        label(helper, machine, "pal-dn");
        machine.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        Sink palSink = read(helper, machine);
        helper.assertValueEqual("PALLETIZER", palSink.asString("mode"), "模式 PALLETIZER");
        helper.assertValueEqual(64L, palSink.asLong("loose"), "散件 64");
        helper.assertFalse(palSink.asBool("pallet"), "托盘槽空");
        ItemStack pallet = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(),
                PalletRegistry.get(level).create(Items.IRON_INGOT, 1024, null));
        machine.setItem(PalletMachineBlockEntity.PALLET_SLOT, pallet);
        palSink = read(helper, machine);
        helper.assertTrue(palSink.asBool("pallet"), "托盘槽占用");
        machine.clearContent();
        helper.assertTrue(level.destroyBlock(palAbs, false), "拆除码垛机应成功");

        // 分拣器：DataLabeled + DataPointProvider
        BlockPos sorterRel = new BlockPos(2, 1, 4);
        helper.setBlock(sorterRel, MiStorageBlocks.SORTER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
        BlockPos sorterAbs = helper.absolutePos(sorterRel);
        helper.assertTrue(level.getBlockEntity(sorterAbs) instanceof SorterBlockEntity, "分拣器方块实体应存在");
        SorterBlockEntity sorter = (SorterBlockEntity) level.getBlockEntity(sorterAbs);
        label(helper, sorter, "sort-dn");
        Sink sorterSink = read(helper, sorter);
        helper.assertFalse(sorterSink.asBool("loaded"), "分拣器初始为空");
        ItemStack unit = pallet.copy();
        helper.assertTrue(sorter.insert(unit.copy(), false).isEmpty(), "分拣器接收整托");
        sorterSink = read(helper, sorter);
        helper.assertTrue(sorterSink.asBool("loaded"), "分拣器有托");
        helper.assertTrue(Math.abs(sorterSink.asDouble("progress")) < 1e-9, "初始进度 0");
        helper.assertTrue(Math.abs(sorter.readControl("LOADED") - 1.0) < 1e-9, "ControlPoint LOADED=1");
        helper.assertTrue(Math.abs(sorter.readControl("OCCUPIED") - 1.0) < 1e-9, "ControlPoint OCCUPIED=1");
        helper.assertTrue(Math.abs(sorter.readControl("PROGRESS")) < 1e-9, "ControlPoint PROGRESS=0");
        helper.assertFalse(sorter.extract(s -> true, 1, false).isEmpty(), "取出分拣器整托");
        helper.assertTrue(Math.abs(sorter.readControl("LOADED")) < 1e-9, "取出后 ControlPoint LOADED=0");
        helper.assertTrue(level.destroyBlock(sorterAbs, false), "拆除分拣器应成功");

        // 辊筒：DataLabeled + DataPointProvider
        BlockPos rollerRel = new BlockPos(4, 1, 4);
        helper.setBlock(rollerRel, MiStorageBlocks.ROLLER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
        BlockPos rollerAbs = helper.absolutePos(rollerRel);
        helper.assertTrue(level.getBlockEntity(rollerAbs) instanceof RollerBlockEntity, "辊筒方块实体应存在");
        RollerBlockEntity roller = (RollerBlockEntity) level.getBlockEntity(rollerAbs);
        label(helper, roller, "roll-dn");
        helper.assertTrue(roller.insert(unit.copy(), false).isEmpty(), "辊筒接收整托");
        Sink rollerSink = read(helper, roller);
        helper.assertTrue(rollerSink.asBool("loaded"), "辊筒有托");
        helper.assertTrue(Math.abs(MiStorageConfig.rollerBlocksPerTick() - rollerSink.asDouble("speed")) < 1e-9,
                "速度读数");
        helper.assertTrue(Math.abs(roller.readControl("SPEED") - rollerSink.asDouble("speed")) < 1e-9,
                "速度数据点与 ControlPoint 一致");
        helper.assertTrue(Math.abs(roller.readControl("LOADED") - 1.0) < 1e-9, "ControlPoint LOADED=1");
        helper.assertTrue(Math.abs(roller.readControl("SPEED") - MiStorageConfig.rollerBlocksPerTick()) < 1e-9,
                "ControlPoint SPEED");
        helper.assertFalse(roller.extract(s -> true, 1, false).isEmpty(), "取出辊筒整托");
        helper.assertTrue(level.destroyBlock(rollerAbs, false), "拆除辊筒应成功");

        // 存取口：DataLabeled + DataPointProvider（放在 y=5，避免跨出 1..5 水平边界）
        BlockPos portRel = new BlockPos(2, 5, 2);
        helper.setBlock(portRel, MiStorageBlocks.ACCESS_PORT.get());
        BlockPos portAbs = helper.absolutePos(portRel);
        helper.assertTrue(level.getBlockEntity(portAbs) instanceof AccessPortBlockEntity, "存取口方块实体应存在");
        AccessPortBlockEntity port = (AccessPortBlockEntity) level.getBlockEntity(portAbs);
        label(helper, port, "port-dn");
        Sink portSink = read(helper, port);
        helper.assertFalse(portSink.asBool("bound"), "未接线 bound=false");
        helper.assertTrue(Math.abs(portSink.asDouble("items_rate") - port.itemsRateLimit().perTick()) < 1e-9,
                "items_rate 数据点");
        helper.assertTrue(Math.abs(portSink.asDouble("pallets_rate") - port.palletsRateLimit().perTick()) < 1e-9,
                "pallets_rate 数据点");
        helper.assertTrue(Math.abs(port.readControl("BOUND")) < 1e-9, "ControlPoint BOUND=0");
        helper.assertTrue(Math.abs(port.readControl("ITEMS_RATE") - port.itemsRateLimit().perTick()) < 1e-9,
                "ControlPoint ITEMS_RATE");
        helper.assertTrue(Math.abs(port.readControl("PALLETS_RATE") - port.palletsRateLimit().perTick()) < 1e-9,
                "ControlPoint PALLETS_RATE");
        port.setHandle(new RackInventoryHandle(new RackStorage(4, PalletRegistry.get(level))));
        portSink = read(helper, port);
        helper.assertTrue(portSink.asBool("bound"), "接线后 bound=true");
        helper.assertTrue(Math.abs(port.readControl("BOUND") - 1.0) < 1e-9, "接线后 ControlPoint BOUND=1");
        port.clearHandle();
        helper.assertTrue(level.destroyBlock(portAbs, false), "拆除存取口应成功");

        // 称重台 / 扫描门：补 DataLabeled（放在 y=5，避免跨出 1..5 水平边界）
        BlockPos weighRel = new BlockPos(4, 5, 2);
        helper.setBlock(weighRel, MiStorageBlocks.WEIGH_SCALE.get());
        BlockPos weighAbs = helper.absolutePos(weighRel);
        helper.assertTrue(level.getBlockEntity(weighAbs) instanceof WeighScaleBlockEntity, "称重台方块实体应存在");
        WeighScaleBlockEntity weigh = (WeighScaleBlockEntity) level.getBlockEntity(weighAbs);
        label(helper, weigh, "weigh-dn");
        helper.assertTrue(weigh.insert(unit.copy(), false).isEmpty(), "称重台接收整托");
        Sink weighSink = read(helper, weigh);
        helper.assertValueEqual(1024L, weighSink.asLong("count"), "称重台数据点 count=1024");
        helper.assertValueEqual(1024L, weighSink.asLong("weight"), "称重台数据点 weight=1024");
        helper.assertValueEqual(15L, weighSink.asLong("redstone"), "满托数据点 redstone=15");
        helper.assertTrue(weighSink.asBool("loaded"), "称重台数据点 loaded=true");
        helper.assertTrue(Math.abs(weigh.readControl("COUNT") - 1024.0) < 1e-9, "ControlPoint COUNT=1024");
        helper.assertTrue(Math.abs(weigh.readControl("WEIGHT") - 1024.0) < 1e-9, "ControlPoint WEIGHT=1024");
        helper.assertTrue(Math.abs(weigh.readControl("REDSTONE") - 15.0) < 1e-9, "满托 ControlPoint REDSTONE=15");
        helper.assertTrue(Math.abs(weigh.readControl("OCCUPIED") - 1.0) < 1e-9, "ControlPoint OCCUPIED=1");
        helper.assertFalse(weigh.extract(s -> true, 1, false).isEmpty(), "取出称重台整托");
        helper.assertTrue(level.destroyBlock(weighAbs, false), "拆除称重台应成功");

        BlockPos scanRel = new BlockPos(2, 5, 4);
        helper.setBlock(scanRel, MiStorageBlocks.SCAN_GATE.get());
        BlockPos scanAbs = helper.absolutePos(scanRel);
        helper.assertTrue(level.getBlockEntity(scanAbs) instanceof ScanGateBlockEntity, "扫描门方块实体应存在");
        ScanGateBlockEntity scan = (ScanGateBlockEntity) level.getBlockEntity(scanAbs);
        label(helper, scan, "scan-dn");
        scan.setFilter("item:minecraft:iron_ingot");
        helper.assertTrue(scan.insert(unit.copy(), false).isEmpty(), "扫描门接收整托");
        Sink scanSink = read(helper, scan);
        helper.assertValueEqual("minecraft:iron_ingot", scanSink.asString("item"),
                "扫描门数据点 item=物品 id");
        helper.assertTrue(scanSink.asBool("loaded"), "扫描门数据点 loaded=true");
        helper.assertTrue(scanSink.asBool("matched"), "扫描门数据点 matched=true");
        helper.assertValueEqual(4L, scanSink.asLong("pulse"), "扫描门数据点 pulse=4");
        helper.assertValueEqual(15L, scanSink.asLong("redstone"), "扫描门数据点 redstone=15");
        helper.assertTrue(Math.abs(scan.readControl("OCCUPIED") - 1.0) < 1e-9, "ControlPoint OCCUPIED=1");
        helper.assertTrue(Math.abs(scan.readControl("MATCHED") - 1.0) < 1e-9, "命中过滤 MATCHED=1");
        helper.assertTrue(Math.abs(scan.readControl("PULSE") - 4.0) < 1e-9, "边沿脉冲 PULSE=4");
        helper.assertTrue(Math.abs(scan.readControl("REDSTONE") - 15.0) < 1e-9, "脉冲 REDSTONE=15");
        helper.assertFalse(scan.extract(s -> true, 1, false).isEmpty(), "取出扫描门整托");
        helper.assertTrue(level.destroyBlock(scanAbs, false), "拆除扫描门应成功");

        helper.succeed();
    }

    /** 储罐 / 散料 / 立体库数据点补齐：与 ControlPoint 同名读键保持一致（未成型也安全可读）。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void tanks_and_bulk_hosts_expose_control_parity_data_points(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 常压储罐：temperature / overflow
        BlockPos atmRel = new BlockPos(1, 1, 1);
        helper.setBlock(atmRel, MiStorageBlocks.ATM_TANK.get());
        BlockPos atmAbs = helper.absolutePos(atmRel);
        helper.assertTrue(level.getBlockEntity(atmAbs) instanceof AtmTankBlockEntity, "常压罐方块实体应存在");
        AtmTankBlockEntity atm = (AtmTankBlockEntity) level.getBlockEntity(atmAbs);
        Sink atmSink = read(helper, atm);
        helper.assertTrue(Math.abs(atmSink.asDouble("temperature") - atm.readControl("TEMPERATURE")) < 1e-9,
                "常压罐 data temperature 与 ControlPoint 一致");
        helper.assertValueEqual(0L, atmSink.asLong("overflow"), "常压罐初始 overflow=0");
        helper.assertTrue(level.destroyBlock(atmAbs, false), "拆除常压罐");

        // 气柜：temperature
        BlockPos gasRel = new BlockPos(3, 1, 1);
        helper.setBlock(gasRel, MiStorageBlocks.GAS_HOLDER.get());
        BlockPos gasAbs = helper.absolutePos(gasRel);
        helper.assertTrue(level.getBlockEntity(gasAbs) instanceof GasHolderBlockEntity, "气柜方块实体应存在");
        GasHolderBlockEntity gas = (GasHolderBlockEntity) level.getBlockEntity(gasAbs);
        Sink gasSink = read(helper, gas);
        helper.assertTrue(Math.abs(gasSink.asDouble("temperature") - gas.readControl("TEMPERATURE")) < 1e-9,
                "气柜 data temperature 与 ControlPoint 一致");
        helper.assertTrue(level.destroyBlock(gasAbs, false), "拆除气柜");

        // 低温储罐：temperature / boil_rate
        BlockPos cryoRel = new BlockPos(1, 1, 3);
        helper.setBlock(cryoRel, MiStorageBlocks.CRYO_TANK.get());
        BlockPos cryoAbs = helper.absolutePos(cryoRel);
        helper.assertTrue(level.getBlockEntity(cryoAbs) instanceof CryoTankBlockEntity, "低温罐方块实体应存在");
        CryoTankBlockEntity cryo = (CryoTankBlockEntity) level.getBlockEntity(cryoAbs);
        Sink cryoSink = read(helper, cryo);
        helper.assertTrue(Math.abs(cryoSink.asDouble("temperature") - cryo.readControl("TEMPERATURE")) < 1e-9,
                "低温罐 data temperature 与 ControlPoint 一致");
        helper.assertTrue(Math.abs(cryoSink.asDouble("boil_rate") - cryo.readControl("BOIL_RATE")) < 1e-9,
                "低温罐 data boil_rate 与 ControlPoint 一致");
        helper.assertTrue(level.destroyBlock(cryoAbs, false), "拆除低温罐");

        // 球罐：temperature / max_pressure_bar / safety_valve_bar / overflowed
        BlockPos sphereRel = new BlockPos(3, 1, 3);
        helper.setBlock(sphereRel, MiStorageBlocks.SPHERE_TANK.get());
        BlockPos sphereAbs = helper.absolutePos(sphereRel);
        helper.assertTrue(level.getBlockEntity(sphereAbs) instanceof SphereTankBlockEntity, "球罐方块实体应存在");
        SphereTankBlockEntity sphere = (SphereTankBlockEntity) level.getBlockEntity(sphereAbs);
        Sink sphereSink = read(helper, sphere);
        helper.assertTrue(Math.abs(sphereSink.asDouble("temperature") - sphere.readControl("TEMPERATURE")) < 1e-9,
                "球罐 data temperature 与 ControlPoint 一致");
        helper.assertTrue(Math.abs(sphereSink.asDouble("max_pressure_bar")
                - sphere.readControl("MAX_PRESSURE_BAR")) < 1e-9, "球罐 data max_pressure_bar");
        helper.assertTrue(Math.abs(sphereSink.asDouble("safety_valve_bar")
                - sphere.readControl("SAFETY_VALVE_BAR")) < 1e-9, "球罐 data safety_valve_bar");
        helper.assertValueEqual(0L, sphereSink.asLong("overflowed"), "球罐初始 overflowed=0");
        helper.assertTrue(level.destroyBlock(sphereAbs, false), "拆除球罐");

        // 料仓：capacity
        BlockPos siloRel = new BlockPos(5, 1, 1);
        helper.setBlock(siloRel, MiStorageBlocks.SILO.get());
        BlockPos siloAbs = helper.absolutePos(siloRel);
        helper.assertTrue(level.getBlockEntity(siloAbs) instanceof SiloBlockEntity, "料仓方块实体应存在");
        SiloBlockEntity silo = (SiloBlockEntity) level.getBlockEntity(siloAbs);
        Sink siloSink = read(helper, silo);
        helper.assertTrue(Math.abs(siloSink.asDouble("capacity") - silo.readControl("CAPACITY")) < 1e-9,
                "料仓 data capacity 与 ControlPoint 一致");
        helper.assertValueEqual(0L, siloSink.asLong("items"), "料仓初始 items=0");
        helper.assertTrue(level.destroyBlock(siloAbs, false), "拆除料仓");

        // 大型筒仓：volume（未成型为 0）
        BlockPos towerRel = new BlockPos(5, 1, 3);
        helper.setBlock(towerRel, MiStorageBlocks.BULK_SILO.get());
        BlockPos towerAbs = helper.absolutePos(towerRel);
        helper.assertTrue(level.getBlockEntity(towerAbs) instanceof BulkSiloBlockEntity, "大型筒仓方块实体应存在");
        BulkSiloBlockEntity tower = (BulkSiloBlockEntity) level.getBlockEntity(towerAbs);
        Sink towerSink = read(helper, tower);
        helper.assertTrue(Math.abs(towerSink.asDouble("volume") - tower.readControl("VOLUME")) < 1e-9,
                "筒仓 data volume 与 ControlPoint 一致");
        helper.assertTrue(Math.abs(towerSink.asDouble("capacity") - tower.readControl("CAPACITY")) < 1e-9,
                "筒仓 data capacity 与 ControlPoint 一致");
        helper.assertTrue(level.destroyBlock(towerAbs, false), "拆除大型筒仓");

        // 散料堆场标桩：capacity / area
        BlockPos yardRel = new BlockPos(1, 1, 5);
        helper.setBlock(yardRel, MiStorageBlocks.YARD_STAKE.get());
        BlockPos yardAbs = helper.absolutePos(yardRel);
        helper.assertTrue(level.getBlockEntity(yardAbs) instanceof YardStakeBlockEntity, "堆场标桩方块实体应存在");
        YardStakeBlockEntity yard = (YardStakeBlockEntity) level.getBlockEntity(yardAbs);
        Sink yardSink = read(helper, yard);
        helper.assertTrue(Math.abs(yardSink.asDouble("capacity") - yard.readControl("CAPACITY")) < 1e-9,
                "堆场 data capacity 与 ControlPoint 一致");
        helper.assertTrue(Math.abs(yardSink.asDouble("area") - yard.readControl("AREA")) < 1e-9,
                "堆场 data area 与 ControlPoint 一致");
        helper.assertTrue(level.destroyBlock(yardAbs, false), "拆除堆场标桩");

        // 料箱穿梭库：aisles / bays / levels
        BlockPos miniRel = new BlockPos(3, 1, 5);
        helper.setBlock(miniRel, MiStorageBlocks.MINILOAD.get());
        BlockPos miniAbs = helper.absolutePos(miniRel);
        helper.assertTrue(level.getBlockEntity(miniAbs) instanceof MiniLoadBlockEntity, "料箱库方块实体应存在");
        MiniLoadBlockEntity mini = (MiniLoadBlockEntity) level.getBlockEntity(miniAbs);
        Sink miniSink = read(helper, mini);
        helper.assertTrue(Math.abs(miniSink.asDouble("aisles") - mini.readControl("AISLES")) < 1e-9,
                "料箱库 data aisles 与 ControlPoint 一致");
        helper.assertTrue(Math.abs(miniSink.asDouble("bays") - mini.readControl("BAYS")) < 1e-9,
                "料箱库 data bays 与 ControlPoint 一致");
        helper.assertTrue(Math.abs(miniSink.asDouble("levels") - mini.readControl("LEVELS")) < 1e-9,
                "料箱库 data levels 与 ControlPoint 一致");
        helper.assertTrue(level.destroyBlock(miniAbs, false), "拆除料箱库");

        // 立体仓库：lanes / bays / levels
        BlockPos asrsRel = new BlockPos(5, 1, 5);
        helper.setBlock(asrsRel, MiStorageBlocks.ASRS_SINGLE.get());
        BlockPos asrsAbs = helper.absolutePos(asrsRel);
        helper.assertTrue(level.getBlockEntity(asrsAbs) instanceof AsrsBlockEntity, "立体仓库方块实体应存在");
        AsrsBlockEntity asrs = (AsrsBlockEntity) level.getBlockEntity(asrsAbs);
        Sink asrsSink = read(helper, asrs);
        helper.assertTrue(Math.abs(asrsSink.asDouble("lanes") - asrs.readControl("LANES")) < 1e-9,
                "立体仓库 data lanes 与 ControlPoint 一致");
        helper.assertTrue(Math.abs(asrsSink.asDouble("bays") - asrs.readControl("BAYS")) < 1e-9,
                "立体仓库 data bays 与 ControlPoint 一致");
        helper.assertTrue(Math.abs(asrsSink.asDouble("levels") - asrs.readControl("LEVELS")) < 1e-9,
                "立体仓库 data levels 与 ControlPoint 一致");
        helper.assertTrue(level.destroyBlock(asrsAbs, false), "拆除立体仓库");

        helper.succeed();
    }
}
