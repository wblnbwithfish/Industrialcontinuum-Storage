package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.logic.Asrs;
import io.github.muxue1230.mi.storage.logic.SphereGeometry;
import io.github.muxue1230.mi.storage.logic.SphereTank;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.MiStorageEntities;
import io.github.muxue1230.mi.storage.neoforge.agv.AgvEntity;
import io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.forklift.ForkliftEntity;
import io.github.muxue1230.mi.storage.neoforge.gas.GasHolderBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.tank.AtmTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * M2 验收：方块实体与实体的客户端同步（UpdateTag 轻量化、磁盘存档不污染、清空复位、规则不擦除）。
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class ClientSyncGameTests {
    private static final String TEMPLATE = "empty";
    private static final ResourceLocation IRON_ID = ResourceLocation.withDefaultNamespace("iron_ingot");
    private static final ResourceLocation WATER_ID = ResourceLocation.withDefaultNamespace("water");

    public ClientSyncGameTests() {}

    private static void assertNoDisplayKeys(GameTestHelper helper, CompoundTag diskTag, String name) {
        helper.assertFalse(diskTag.contains("DisplayItem"), name + " 磁盘存档不应含 DisplayItem");
        helper.assertFalse(diskTag.contains("DisplayFill"), name + " 磁盘存档不应含 DisplayFill");
        helper.assertFalse(diskTag.contains("DisplayFluid"), name + " 磁盘存档不应含 DisplayFluid");
        helper.assertFalse(diskTag.contains("DisplayCooling"), name + " 磁盘存档不应含 DisplayCooling");
        helper.assertFalse(diskTag.contains("DisplayFormed"), name + " 磁盘存档不应含 DisplayFormed");
        helper.assertFalse(diskTag.contains("DisplayRuptured"), name + " 磁盘存档不应含 DisplayRuptured");
        helper.assertFalse(diskTag.contains("DisplayQueue"), name + " 磁盘存档不应含 DisplayQueue");
        helper.assertFalse(diskTag.contains("DisplayWorn"), name + " 磁盘存档不应含 DisplayWorn");
        helper.assertFalse(diskTag.contains("DisplayStep"), name + " 磁盘存档不应含 DisplayStep");
        helper.assertFalse(diskTag.contains("DisplayRepairable"), name + " 磁盘存档不应含 DisplayRepairable");
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void unit_load_and_conveyor_update_tags_sync_and_reset(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        HolderLookup.Provider registries = level.registryAccess();
        PalletRegistry registry = PalletRegistry.get(level);
        UUID palletId = registry.create(Items.IRON_INGOT, 512, null);
        ItemStack unitStack = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), palletId);

        BlockPos palletRel = new BlockPos(1, 1, 1);
        BlockPos rollerRel = new BlockPos(2, 1, 1);
        BlockPos sorterRel = new BlockPos(3, 1, 1);
        BlockPos weighRel = new BlockPos(4, 1, 1);
        BlockPos scanRel = new BlockPos(5, 1, 1);

        try {
            // 1. PalletBlockEntity
            helper.setBlock(palletRel, MiStorageBlocks.PALLET.get());
            BlockPos palletAbs = helper.absolutePos(palletRel);
            BlockState palletState = level.getBlockState(palletAbs);
            PalletBlockEntity pallet = (PalletBlockEntity) level.getBlockEntity(palletAbs);
            pallet.setPalletId(palletId);

            CompoundTag palletUpdate = pallet.getUpdateTag(registries);
            helper.assertValueEqual(IRON_ID.toString(), palletUpdate.getString("DisplayItem"),
                    "Pallet updateTag 应含 DisplayItem");
            helper.assertTrue(palletUpdate.getFloat("DisplayFill") > 0.0F,
                    "Pallet updateTag 应含正 DisplayFill");
            assertNoDisplayKeys(helper, pallet.saveWithoutMetadata(registries), "PalletBlockEntity");

            PalletBlockEntity clientPallet = new PalletBlockEntity(
                    MiStorageBlockEntities.PALLET.get(), palletAbs, palletState);
            clientPallet.onDataPacket(null, ClientboundBlockEntityDataPacket.create(pallet), registries);
            helper.assertValueEqual(palletId, clientPallet.palletId(), "Pallet onDataPacket 同步 palletId");
            helper.assertValueEqual(IRON_ID, clientPallet.displayItemId(), "Pallet 客户端同步物品 id");
            helper.assertTrue(clientPallet.displayFill() > 0.0F, "Pallet 客户端同步填充度");

            pallet.setPalletId(null);
            CompoundTag palletCleared = pallet.getUpdateTag(registries);
            helper.assertFalse(palletCleared.contains("DisplayItem"), "清空后 Pallet updateTag 应省略 DisplayItem");
            helper.assertValueEqual(0.0F, palletCleared.getFloat("DisplayFill"), "清空后 Pallet DisplayFill=0");
            clientPallet.onDataPacket(null, ClientboundBlockEntityDataPacket.create(pallet), registries);
            helper.assertTrue(clientPallet.palletId() == null, "清空后 Pallet palletId 应复位为 null");
            helper.assertTrue(clientPallet.displayItemId() == null, "清空后 Pallet displayItemId 应复位为 null");
            helper.assertValueEqual(0.0F, clientPallet.displayFill(), "清空后 Pallet displayFill 应复位为 0");

            // 2. RollerBlockEntity
            helper.setBlock(rollerRel, MiStorageBlocks.ROLLER.get());
            BlockPos rollerAbs = helper.absolutePos(rollerRel);
            RollerBlockEntity roller = (RollerBlockEntity) level.getBlockEntity(rollerAbs);
            roller.setLabel("r1");
            helper.assertTrue(roller.insert(unitStack.copy(), false).isEmpty(), "辊筒放入整托");

            CompoundTag rollerUpdate = roller.getUpdateTag(registries);
            helper.assertValueEqual(IRON_ID.toString(), rollerUpdate.getString("DisplayItem"), "Roller DisplayItem");
            helper.assertTrue(rollerUpdate.getFloat("DisplayFill") > 0.0F, "Roller DisplayFill > 0");
            assertNoDisplayKeys(helper, roller.saveWithoutMetadata(registries), "RollerBlockEntity");

            RollerBlockEntity clientRoller = new RollerBlockEntity(rollerAbs, level.getBlockState(rollerAbs));
            clientRoller.onDataPacket(null, roller.getUpdatePacket(), registries);
            helper.assertTrue(clientRoller.unit() != null, "Roller onDataPacket 同步 unit");
            helper.assertValueEqual("r1", clientRoller.label(), "Roller onDataPacket 同步 label");
            helper.assertValueEqual(IRON_ID, clientRoller.displayItemId(), "Roller 客户端同步物品 id");
            helper.assertTrue(clientRoller.displayFill() > 0.0F, "Roller 客户端同步填充度");

            helper.assertFalse(roller.extract(s -> true, 1, false).isEmpty(), "辊筒取出整托");
            roller.setLabel("");
            CompoundTag rollerCleared = roller.getUpdateTag(registries);
            helper.assertFalse(rollerCleared.contains("DisplayItem"), "清空后 Roller updateTag 应省略 DisplayItem");
            clientRoller.onDataPacket(null, ClientboundBlockEntityDataPacket.create(roller), registries);
            helper.assertTrue(clientRoller.unit() == null, "清空后 Roller unit 应复位为 null");
            helper.assertValueEqual("", clientRoller.label(), "清空标签后 Roller label 应复位为空串");
            helper.assertTrue(clientRoller.displayItemId() == null, "清空后 Roller displayItemId 应复位为 null");
            helper.assertValueEqual(0.0F, clientRoller.displayFill(), "清空后 Roller displayFill 应复位为 0");

            // 3. SorterBlockEntity（规则不得被部分 updateTag 擦除，清空 label 须同步）
            helper.setBlock(sorterRel, MiStorageBlocks.SORTER.get());
            BlockPos sorterAbs = helper.absolutePos(sorterRel);
            SorterBlockEntity sorter = (SorterBlockEntity) level.getBlockEntity(sorterAbs);
            sorter.setRule(0, "label:vip");
            sorter.setLabel("s1");
            helper.assertTrue(sorter.insert(unitStack.copy(), false).isEmpty(), "分拣器放入整托");

            CompoundTag sorterUpdate = sorter.getUpdateTag(registries);
            helper.assertValueEqual(IRON_ID.toString(), sorterUpdate.getString("DisplayItem"), "Sorter DisplayItem");
            helper.assertTrue(sorterUpdate.getFloat("DisplayFill") > 0.0F, "Sorter DisplayFill > 0");
            assertNoDisplayKeys(helper, sorter.saveWithoutMetadata(registries), "SorterBlockEntity");

            SorterBlockEntity clientSorter = new SorterBlockEntity(sorterAbs, level.getBlockState(sorterAbs));
            clientSorter.onDataPacket(null, sorter.getUpdatePacket(), registries);
            helper.assertTrue(clientSorter.unit() != null, "Sorter onDataPacket 同步 unit");
            helper.assertValueEqual("s1", clientSorter.label(), "Sorter onDataPacket 同步 label");
            helper.assertValueEqual("label:vip", clientSorter.rule(0), "Sorter onDataPacket 同步规则");
            helper.assertValueEqual(IRON_ID, clientSorter.displayItemId(), "Sorter 客户端同步物品 id");
            helper.assertTrue(clientSorter.displayFill() > 0.0F, "Sorter 客户端同步填充度");

            helper.assertFalse(sorter.extract(s -> true, 1, false).isEmpty(), "分拣器取出整托");
            sorter.setLabel("");
            CompoundTag sorterCleared = sorter.getUpdateTag(registries);
            helper.assertFalse(sorterCleared.contains("DisplayItem"), "清空后 Sorter updateTag 应省略 DisplayItem");
            clientSorter.onDataPacket(null, ClientboundBlockEntityDataPacket.create(sorter), registries);
            helper.assertTrue(clientSorter.unit() == null, "清空后 Sorter unit 应复位为 null");
            helper.assertValueEqual("", clientSorter.label(), "清空标签后 Sorter label 应复位为空串");
            helper.assertValueEqual("label:vip", clientSorter.rule(0), "清空标签后 Sorter 规则保留");
            helper.assertTrue(clientSorter.displayItemId() == null, "清空后 Sorter displayItemId 应复位为 null");
            helper.assertValueEqual(0.0F, clientSorter.displayFill(), "清空后 Sorter displayFill 应复位为 0");

            sorter.handleUpdateTag(new CompoundTag(), registries);
            helper.assertValueEqual("label:vip", sorter.rule(0), "部分 updateTag 不得擦除 Sorter 持久化规则");

            // 4. WeighScaleBlockEntity
            helper.setBlock(weighRel, MiStorageBlocks.WEIGH_SCALE.get());
            BlockPos weighAbs = helper.absolutePos(weighRel);
            WeighScaleBlockEntity weigh = (WeighScaleBlockEntity) level.getBlockEntity(weighAbs);
            weigh.setLabel("w1");
            helper.assertTrue(weigh.insert(unitStack.copy(), false).isEmpty(), "称重台放入整托");

            CompoundTag weighUpdate = weigh.getUpdateTag(registries);
            helper.assertValueEqual(IRON_ID.toString(), weighUpdate.getString("DisplayItem"), "Weigh DisplayItem");
            helper.assertTrue(weighUpdate.getFloat("DisplayFill") > 0.0F, "Weigh DisplayFill > 0");
            assertNoDisplayKeys(helper, weigh.saveWithoutMetadata(registries), "WeighScaleBlockEntity");

            WeighScaleBlockEntity clientWeigh = new WeighScaleBlockEntity(weighAbs, level.getBlockState(weighAbs));
            clientWeigh.onDataPacket(null, weigh.getUpdatePacket(), registries);
            helper.assertTrue(clientWeigh.unit() != null, "Weigh onDataPacket 同步 unit");
            helper.assertValueEqual("w1", clientWeigh.label(), "Weigh onDataPacket 同步 label");
            helper.assertValueEqual(IRON_ID, clientWeigh.displayItemId(), "Weigh 客户端同步物品 id");
            helper.assertTrue(clientWeigh.displayFill() > 0.0F, "Weigh 客户端同步填充度");

            helper.assertFalse(weigh.extract(s -> true, 1, false).isEmpty(), "称重台取出整托");
            weigh.setLabel("");
            CompoundTag weighCleared = weigh.getUpdateTag(registries);
            helper.assertFalse(weighCleared.contains("DisplayItem"), "清空后 Weigh updateTag 应省略 DisplayItem");
            clientWeigh.onDataPacket(null, ClientboundBlockEntityDataPacket.create(weigh), registries);
            helper.assertTrue(clientWeigh.unit() == null, "清空后 Weigh unit 应复位为 null");
            helper.assertValueEqual("", clientWeigh.label(), "清空标签后 Weigh label 应复位为空串");
            helper.assertTrue(clientWeigh.displayItemId() == null, "清空后 Weigh displayItemId 应复位为 null");
            helper.assertValueEqual(0.0F, clientWeigh.displayFill(), "清空后 Weigh displayFill 应复位为 0");

            // 5. ScanGateBlockEntity（过滤规则不得被部分 updateTag 擦除，清空 label 须同步）
            helper.setBlock(scanRel, MiStorageBlocks.SCAN_GATE.get());
            BlockPos scanAbs = helper.absolutePos(scanRel);
            ScanGateBlockEntity scan = (ScanGateBlockEntity) level.getBlockEntity(scanAbs);
            scan.setFilter("item:minecraft:iron_ingot");
            scan.setLabel("g1");
            helper.assertTrue(scan.insert(unitStack.copy(), false).isEmpty(), "扫描门放入整托");

            CompoundTag scanUpdate = scan.getUpdateTag(registries);
            helper.assertValueEqual(IRON_ID.toString(), scanUpdate.getString("DisplayItem"), "Scan DisplayItem");
            helper.assertTrue(scanUpdate.getFloat("DisplayFill") > 0.0F, "Scan DisplayFill > 0");
            assertNoDisplayKeys(helper, scan.saveWithoutMetadata(registries), "ScanGateBlockEntity");

            ScanGateBlockEntity clientScan = new ScanGateBlockEntity(scanAbs, level.getBlockState(scanAbs));
            clientScan.onDataPacket(null, scan.getUpdatePacket(), registries);
            helper.assertTrue(clientScan.unit() != null, "Scan onDataPacket 同步 unit");
            helper.assertValueEqual("g1", clientScan.label(), "Scan onDataPacket 同步 label");
            helper.assertValueEqual("item:minecraft:iron_ingot", clientScan.filter(), "Scan onDataPacket 同步过滤规则");
            helper.assertValueEqual(IRON_ID, clientScan.displayItemId(), "Scan 客户端同步物品 id");
            helper.assertTrue(clientScan.displayFill() > 0.0F, "Scan 客户端同步填充度");

            helper.assertFalse(scan.extract(s -> true, 1, false).isEmpty(), "扫描门取出整托");
            scan.setLabel("");
            CompoundTag scanCleared = scan.getUpdateTag(registries);
            helper.assertFalse(scanCleared.contains("DisplayItem"), "清空后 Scan updateTag 应省略 DisplayItem");
            clientScan.onDataPacket(null, ClientboundBlockEntityDataPacket.create(scan), registries);
            helper.assertTrue(clientScan.unit() == null, "清空后 Scan unit 应复位为 null");
            helper.assertValueEqual("", clientScan.label(), "清空标签后 Scan label 应复位为空串");
            helper.assertValueEqual("item:minecraft:iron_ingot", clientScan.filter(), "清空标签后 Scan 过滤规则保留");
            helper.assertTrue(clientScan.displayItemId() == null, "清空后 Scan displayItemId 应复位为 null");
            helper.assertValueEqual(0.0F, clientScan.displayFill(), "清空后 Scan displayFill 应复位为 0");

            scan.handleUpdateTag(new CompoundTag(), registries);
            helper.assertValueEqual("item:minecraft:iron_ingot", scan.filter(),
                    "部分 updateTag 不得擦除 ScanGate 持久化过滤规则");
        } finally {
            registry.remove(palletId);
            helper.setBlock(palletRel, Blocks.AIR.defaultBlockState());
            helper.setBlock(rollerRel, Blocks.AIR.defaultBlockState());
            helper.setBlock(sorterRel, Blocks.AIR.defaultBlockState());
            helper.setBlock(weighRel, Blocks.AIR.defaultBlockState());
            helper.setBlock(scanRel, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 160)
    public void tanks_and_asrs_minimal_update_tags_do_not_wipe_disk_state(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        HolderLookup.Provider registries = level.registryAccess();

        BlockPos atmRel = new BlockPos(1, 1, 3);
        BlockPos gasRel = new BlockPos(2, 1, 3);
        BlockPos cryoRel = new BlockPos(3, 1, 3);
        BlockPos asrsRel = new BlockPos(4, 1, 3);
        BlockPos unformedSphereRel = new BlockPos(5, 1, 3);
        BlockPos formedSphereRel = new BlockPos(3, 60, 3);

        AtmTankBlockEntity atm = null;
        GasHolderBlockEntity gas = null;
        CryoTankBlockEntity cryo = null;
        AsrsBlockEntity asrs = null;
        SphereTankBlockEntity formedSphere = null;

        TemperedFluid water = new TemperedFluid(Fluids.WATER, 5000, Temperature.AMBIENT,
                Units.bar(1.0), TemperedFluid.DEFAULT_PURITY);

        try {
            // 1. AtmTankBlockEntity
            helper.setBlock(atmRel, MiStorageBlocks.ATM_TANK.get());
            BlockPos atmAbs = helper.absolutePos(atmRel);
            atm = (AtmTankBlockEntity) level.getBlockEntity(atmAbs);
            helper.assertTrue(atm.receive(water, false) > 0, "常压罐注水");

            CompoundTag atmUpdate = atm.getUpdateTag(registries);
            helper.assertValueEqual(WATER_ID.toString(), atmUpdate.getString("DisplayFluid"), "Atm DisplayFluid");
            helper.assertTrue(atmUpdate.getFloat("DisplayFill") > 0.0F, "Atm DisplayFill > 0");
            helper.assertFalse(atmUpdate.contains("tank"), "Atm updateTag 不应含磁盘字段 tank");
            assertNoDisplayKeys(helper, atm.saveWithoutMetadata(registries), "AtmTankBlockEntity");

            atm.onDataPacket(null, atm.getUpdatePacket(), registries);
            helper.assertValueEqual(5000L, atm.tank().amount(), "onDataPacket 不得擦除常压罐存量");
            helper.assertValueEqual(WATER_ID, atm.displayFluidId(), "Atm displayFluidId 已同步");
            helper.assertTrue(atm.displayFill() > 0.0F, "Atm displayFill 已同步");

            atm.tank().drain(atm.tank().amount(), false);
            CompoundTag atmEmpty = atm.getUpdateTag(registries);
            helper.assertFalse(atmEmpty.contains("DisplayFluid"), "清空后 Atm updateTag 应省略 DisplayFluid");
            helper.assertValueEqual(0.0F, atmEmpty.getFloat("DisplayFill"), "清空后 Atm DisplayFill=0");
            atm.onDataPacket(null, atm.getUpdatePacket(), registries);
            helper.assertTrue(atm.displayFluidId() == null, "清空后 Atm displayFluidId 复位");
            helper.assertValueEqual(0.0F, atm.displayFill(), "清空后 Atm displayFill 复位");

            // 2. GasHolderBlockEntity
            helper.setBlock(gasRel, MiStorageBlocks.GAS_HOLDER.get());
            BlockPos gasAbs = helper.absolutePos(gasRel);
            gas = (GasHolderBlockEntity) level.getBlockEntity(gasAbs);
            helper.assertTrue(gas.receive(water, false) > 0, "气柜注水");

            CompoundTag gasUpdate = gas.getUpdateTag(registries);
            helper.assertValueEqual(WATER_ID.toString(), gasUpdate.getString("DisplayFluid"), "Gas DisplayFluid");
            helper.assertTrue(gasUpdate.getFloat("DisplayFill") > 0.0F, "Gas DisplayFill > 0");
            helper.assertFalse(gasUpdate.contains("holder"), "Gas updateTag 不应含磁盘字段 holder");
            assertNoDisplayKeys(helper, gas.saveWithoutMetadata(registries), "GasHolderBlockEntity");

            gas.onDataPacket(null, gas.getUpdatePacket(), registries);
            helper.assertValueEqual(5000L, gas.holder().amount(), "onDataPacket 不得擦除气柜存量");
            helper.assertValueEqual(WATER_ID, gas.displayFluidId(), "Gas displayFluidId 已同步");

            gas.take(gas.holder().amount());
            CompoundTag gasEmpty = gas.getUpdateTag(registries);
            helper.assertFalse(gasEmpty.contains("DisplayFluid"), "清空后 Gas updateTag 应省略 DisplayFluid");
            gas.onDataPacket(null, gas.getUpdatePacket(), registries);
            helper.assertTrue(gas.displayFluidId() == null, "清空后 Gas displayFluidId 复位");
            helper.assertValueEqual(0.0F, gas.displayFill(), "清空后 Gas displayFill 复位");

            // 3. CryoTankBlockEntity
            helper.setBlock(cryoRel, MiStorageBlocks.CRYO_TANK.get());
            BlockPos cryoAbs = helper.absolutePos(cryoRel);
            cryo = (CryoTankBlockEntity) level.getBlockEntity(cryoAbs);
            helper.assertTrue(cryo.receive(water, false) > 0, "低温罐注水");

            CompoundTag cryoUpdate = cryo.getUpdateTag(registries);
            helper.assertValueEqual(WATER_ID.toString(), cryoUpdate.getString("DisplayFluid"), "Cryo DisplayFluid");
            helper.assertTrue(cryoUpdate.getFloat("DisplayFill") > 0.0F, "Cryo DisplayFill > 0");
            helper.assertFalse(cryoUpdate.contains("DisplayCooling"), "未保冷时 Cryo updateTag 应省略 DisplayCooling");
            helper.assertFalse(cryoUpdate.contains("tank"), "Cryo updateTag 不应含磁盘字段 tank");
            helper.assertFalse(cryoUpdate.contains("energy"), "Cryo updateTag 不应含能量字段 energy");
            assertNoDisplayKeys(helper, cryo.saveWithoutMetadata(registries), "CryoTankBlockEntity");

            cryo.onDataPacket(null, cryo.getUpdatePacket(), registries);
            helper.assertValueEqual(5000L, cryo.tank().amount(), "onDataPacket 不得擦除低温罐存量");
            helper.assertValueEqual(WATER_ID, cryo.displayFluidId(), "Cryo displayFluidId 已同步");
            helper.assertFalse(cryo.displayCooling(), "未保冷时 Cryo displayCooling=false");

            // 主动保冷激活后同步 DisplayCooling=true（且不写入磁盘、不把 energy 写入 updateTag）
            helper.assertValueEqual(200, cryo.receiveEnergy(200, false), "低温罐充入 200 FE");
            CryoTankBlockEntity.serverTick(level, cryoAbs, level.getBlockState(cryoAbs), cryo);
            helper.assertTrue(cryo.tank().activeCooling(), "有电且有液 tick 后 activeCooling=true");
            CompoundTag cryoCoolingUpdate = cryo.getUpdateTag(registries);
            helper.assertTrue(cryoCoolingUpdate.getBoolean("DisplayCooling"), "Cryo updateTag 应含 DisplayCooling=true");
            helper.assertFalse(cryoCoolingUpdate.contains("energy"), "Cryo updateTag 不应含 energy");
            helper.assertFalse(cryoCoolingUpdate.contains("tank"), "Cryo updateTag 不应含 tank");
            assertNoDisplayKeys(helper, cryo.saveWithoutMetadata(registries), "CryoTankBlockEntity(cooling)");

            cryo.onDataPacket(null, cryo.getUpdatePacket(), registries);
            helper.assertTrue(cryo.displayCooling(), "Cryo displayCooling 已同步为 true");
            helper.assertValueEqual(5000L, cryo.tank().amount(), "onDataPacket 不得擦除低温罐存量");

            cryo.tank().drain(cryo.tank().amount(), false);
            CompoundTag cryoEmpty = cryo.getUpdateTag(registries);
            helper.assertFalse(cryoEmpty.contains("DisplayFluid"), "清空后 Cryo updateTag 应省略 DisplayFluid");
            helper.assertFalse(cryoEmpty.contains("DisplayCooling"), "清空后 Cryo updateTag 应省略 DisplayCooling");
            cryo.onDataPacket(null, cryo.getUpdatePacket(), registries);
            helper.assertTrue(cryo.displayFluidId() == null, "清空后 Cryo displayFluidId 复位");
            helper.assertValueEqual(0.0F, cryo.displayFill(), "清空后 Cryo displayFill 复位");
            helper.assertFalse(cryo.displayCooling(), "清空后 Cryo displayCooling 复位为 false");

            // 4. SphereTankBlockEntity（未成型 + 已成型 + 超压损毁 + 修复）
            helper.setBlock(unformedSphereRel, MiStorageBlocks.SPHERE_TANK.get());
            SphereTankBlockEntity unformedSphere =
                    (SphereTankBlockEntity) level.getBlockEntity(helper.absolutePos(unformedSphereRel));
            CompoundTag unformedUpdate = unformedSphere.getUpdateTag(registries);
            helper.assertFalse(unformedUpdate.getBoolean("DisplayFormed"), "未成型球罐 DisplayFormed=false");
            helper.assertFalse(unformedUpdate.getBoolean("DisplayRuptured"), "未成型球罐 DisplayRuptured=false");
            helper.assertFalse(unformedUpdate.contains("DisplayFluid"), "未成型球罐应省略 DisplayFluid");
            helper.assertFalse(unformedUpdate.contains("tank"), "Sphere updateTag 不应含磁盘字段 tank");

            helper.setBlock(formedSphereRel, MiStorageBlocks.SPHERE_TANK.get());
            for (int[] offset : SphereGeometry.shellOffsets(9)) {
                helper.setBlock(formedSphereRel.offset(offset[0], offset[1], offset[2]),
                        MiStorageBlocks.SPHERE_SHELL.get());
            }
            formedSphere = (SphereTankBlockEntity) level.getBlockEntity(helper.absolutePos(formedSphereRel));
            helper.assertTrue(formedSphere.formed(), "外径 9 球罐应成型");
            helper.assertTrue(formedSphere.receive(water, false) > 0, "已成型球罐注水");

            CompoundTag sphereUpdate = formedSphere.getUpdateTag(registries);
            helper.assertTrue(sphereUpdate.getBoolean("DisplayFormed"), "已成型球罐 DisplayFormed=true");
            helper.assertFalse(sphereUpdate.getBoolean("DisplayRuptured"), "正常球罐 DisplayRuptured=false");
            helper.assertValueEqual(WATER_ID.toString(), sphereUpdate.getString("DisplayFluid"), "Sphere DisplayFluid");
            helper.assertTrue(sphereUpdate.getFloat("DisplayFill") > 0.0F, "Sphere DisplayFill > 0");
            helper.assertFalse(sphereUpdate.contains("tank"), "Sphere updateTag 不应含磁盘字段 tank");
            assertNoDisplayKeys(helper, formedSphere.saveWithoutMetadata(registries), "SphereTankBlockEntity");

            formedSphere.onDataPacket(null, formedSphere.getUpdatePacket(), registries);
            helper.assertValueEqual(5000L, formedSphere.amount(), "onDataPacket 不得擦除球罐存量");
            helper.assertTrue(formedSphere.formed(), "onDataPacket 不得擦除球罐成型状态");
            helper.assertTrue(formedSphere.displayFormed(), "Sphere displayFormed 已同步");
            helper.assertValueEqual(WATER_ID, formedSphere.displayFluidId(), "Sphere displayFluidId 已同步");

            TemperedFluid overpressure = new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT,
                    Units.bar(SphereTank.MAX_PRESSURE_BAR + 0.1), TemperedFluid.DEFAULT_PURITY);
            helper.assertValueEqual(0L, formedSphere.receive(overpressure, false), "超压触发损毁");
            helper.assertTrue(formedSphere.ruptured(), "球罐应进入损毁态");
            CompoundTag rupturedUpdate = formedSphere.getUpdateTag(registries);
            helper.assertTrue(rupturedUpdate.getBoolean("DisplayRuptured"), "损毁球罐 DisplayRuptured=true");
            helper.assertFalse(rupturedUpdate.contains("DisplayFluid"), "损毁清空后应省略 DisplayFluid");
            helper.assertValueEqual(0.0F, rupturedUpdate.getFloat("DisplayFill"), "损毁清空后 DisplayFill=0");
            formedSphere.onDataPacket(null, formedSphere.getUpdatePacket(), registries);
            helper.assertTrue(formedSphere.displayRuptured(), "Sphere displayRuptured 已同步");
            helper.assertTrue(formedSphere.displayFluidId() == null, "损毁清空后 Sphere displayFluidId 复位");
            helper.assertValueEqual(0.0F, formedSphere.displayFill(), "损毁清空后 Sphere displayFill 复位");

            helper.assertTrue(formedSphere.repair(), "修复损毁球罐");
            formedSphere.onDataPacket(null, formedSphere.getUpdatePacket(), registries);
            helper.assertTrue(formedSphere.displayFormed(), "修复后 Sphere displayFormed=true");
            helper.assertFalse(formedSphere.displayRuptured(), "修复后 Sphere displayRuptured=false");
            helper.assertTrue(formedSphere.displayFluidId() == null, "修复后 Sphere displayFluidId=null");
            helper.assertValueEqual(0.0F, formedSphere.displayFill(), "修复后 Sphere displayFill=0");

            // 5. AsrsBlockEntity
            helper.setBlock(asrsRel, MiStorageBlocks.ASRS_SINGLE.get());
            asrs = (AsrsBlockEntity) level.getBlockEntity(helper.absolutePos(asrsRel));
            CompoundTag asrsFreshUpdate = asrs.getUpdateTag(registries);
            helper.assertFalse(asrsFreshUpdate.contains("DisplayRepairable"),
                    "无磨损 ASRS updateTag 应省略 DisplayRepairable");
            helper.assertFalse(asrsFreshUpdate.getBoolean("DisplayWorn"), "无磨损 ASRS DisplayWorn=false");

            helper.assertTrue(asrs.insert(new ItemStack(Items.IRON_INGOT, 64), false).isEmpty(), "ASRS 入库 64 铁");
            helper.assertTrue(asrs.queueStore(new ItemStack(Items.COPPER_INGOT, 16)), "ASRS 入队 1 条任务");

            CompoundTag asrsUpdate = asrs.getUpdateTag(registries);
            helper.assertTrue(asrsUpdate.getFloat("DisplayFill") > 0.0F, "ASRS DisplayFill > 0");
            helper.assertValueEqual(1, asrsUpdate.getInt("DisplayQueue"), "ASRS DisplayQueue=1");
            helper.assertFalse(asrsUpdate.getBoolean("DisplayWorn"), "ASRS DisplayWorn=false");
            helper.assertTrue(asrsUpdate.getBoolean("DisplayRepairable"), "有磨损时 ASRS DisplayRepairable=true");
            helper.assertTrue(asrsUpdate.contains("DisplayStep"), "ASRS updateTag 应含 DisplayStep");
            helper.assertFalse(asrsUpdate.contains("slots"), "ASRS updateTag 不应含磁盘字段 slots");
            helper.assertFalse(asrsUpdate.contains("queue"), "ASRS updateTag 不应含磁盘字段 queue");
            helper.assertFalse(asrsUpdate.contains("output"), "ASRS updateTag 不应含磁盘字段 output");
            helper.assertFalse(asrsUpdate.contains("wear"), "ASRS updateTag 不应含磁盘字段 wear");
            assertNoDisplayKeys(helper, asrs.saveWithoutMetadata(registries), "AsrsBlockEntity");

            asrs.onDataPacket(null, asrs.getUpdatePacket(), registries);
            helper.assertValueEqual(1, asrs.occupied(), "onDataPacket 不得擦除 ASRS 库位占用");
            helper.assertValueEqual(1, asrs.asrs().queueSize(), "onDataPacket 不得擦除 ASRS 队列");
            helper.assertTrue(asrs.displayFill() > 0.0F, "ASRS displayFill 已同步");
            helper.assertValueEqual(1, asrs.displayQueue(), "ASRS displayQueue 已同步");
            helper.assertFalse(asrs.displayWorn(), "ASRS displayWorn 已同步");
            helper.assertTrue(asrs.displayRepairable(), "ASRS displayRepairable 已同步");

            // 磨完态同步 DisplayWorn=true + DisplayRepairable=true；修复后两者均复位
            asrs.asrs().setWearSteps(Asrs.WEAR_CAPACITY_STEPS);
            CompoundTag asrsWornUpdate = asrs.getUpdateTag(registries);
            helper.assertTrue(asrsWornUpdate.getBoolean("DisplayWorn"), "磨完 ASRS DisplayWorn=true");
            helper.assertTrue(asrsWornUpdate.getBoolean("DisplayRepairable"), "磨完 ASRS DisplayRepairable=true");
            helper.assertFalse(asrsWornUpdate.contains("wear"), "磨完 ASRS updateTag 不应含 wear");
            assertNoDisplayKeys(helper, asrs.saveWithoutMetadata(registries), "AsrsBlockEntity(worn)");
            asrs.onDataPacket(null, asrs.getUpdatePacket(), registries);
            helper.assertTrue(asrs.displayWorn(), "ASRS displayWorn 已同步为 true");
            helper.assertTrue(asrs.displayRepairable(), "ASRS displayRepairable 已同步为 true");

            helper.assertTrue(asrs.repair(), "修复 ASRS 磨损");
            CompoundTag asrsRepairedUpdate = asrs.getUpdateTag(registries);
            helper.assertFalse(asrsRepairedUpdate.getBoolean("DisplayWorn"), "修复后 ASRS DisplayWorn=false");
            helper.assertFalse(asrsRepairedUpdate.contains("DisplayRepairable"),
                    "修复后 ASRS updateTag 应省略 DisplayRepairable");
            asrs.onDataPacket(null, asrs.getUpdatePacket(), registries);
            helper.assertFalse(asrs.displayWorn(), "修复后 ASRS displayWorn 复位为 false");
            helper.assertFalse(asrs.displayRepairable(), "修复后 ASRS displayRepairable 复位为 false");

            asrs.cancelQueue();
            asrs.extract(s -> true, 64, false);
            CompoundTag asrsEmpty = asrs.getUpdateTag(registries);
            helper.assertValueEqual(0.0F, asrsEmpty.getFloat("DisplayFill"), "清空后 ASRS DisplayFill=0");
            helper.assertValueEqual(0, asrsEmpty.getInt("DisplayQueue"), "清空后 ASRS DisplayQueue=0");
            asrs.onDataPacket(null, asrs.getUpdatePacket(), registries);
            helper.assertValueEqual(0.0F, asrs.displayFill(), "清空后 ASRS displayFill 复位");
            helper.assertValueEqual(0, asrs.displayQueue(), "清空后 ASRS displayQueue 复位");
        } finally {
            if (atm != null && atm.tank().amount() > 0) {
                atm.tank().drain(atm.tank().amount(), false);
            }
            if (gas != null && gas.holder().amount() > 0) {
                gas.take(gas.holder().amount());
            }
            if (cryo != null && cryo.tank().amount() > 0) {
                cryo.tank().drain(cryo.tank().amount(), false);
            }
            if (formedSphere != null && formedSphere.amount() > 0) {
                formedSphere.drain(formedSphere.amount(), false);
            }
            if (asrs != null) {
                asrs.cancelQueue();
                asrs.asrs().clear();
            }
            helper.setBlock(formedSphereRel, Blocks.AIR.defaultBlockState());
            for (int[] offset : SphereGeometry.shellOffsets(9)) {
                helper.setBlock(formedSphereRel.offset(offset[0], offset[1], offset[2]),
                        Blocks.AIR.defaultBlockState());
            }
            helper.setBlock(atmRel, Blocks.AIR.defaultBlockState());
            helper.setBlock(gasRel, Blocks.AIR.defaultBlockState());
            helper.setBlock(cryoRel, Blocks.AIR.defaultBlockState());
            helper.setBlock(asrsRel, Blocks.AIR.defaultBlockState());
            helper.setBlock(unformedSphereRel, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void forklift_and_agv_synched_cargo_and_multiblock_rack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PalletRegistry registry = PalletRegistry.get(level);
        UUID palletId = registry.create(Items.GOLD_INGOT, 512, null);
        ItemStack palletStack = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), palletId);

        BlockPos forkliftPos = helper.absolutePos(new BlockPos(2, 1, 5));
        BlockPos agvPos = helper.absolutePos(new BlockPos(4, 1, 5));
        BlockPos unformedBayRel = new BlockPos(3, 1, 5);
        BlockPos unformedBayAbs = helper.absolutePos(unformedBayRel);

        ForkliftEntity forklift = null;
        ForkliftEntity forkliftCopy = null;
        AgvEntity agv = null;
        AgvEntity agvCopy = null;

        try {
            // 1. ForkliftEntity 同步载货（插入 / 存读档 / 取出 / 未成型货架段安全）
            forklift = new ForkliftEntity(MiStorageEntities.FORKLIFT.get(), level);
            forklift.moveTo(forkliftPos.getX() + 0.5D, forkliftPos.getY(), forkliftPos.getZ() + 0.5D, 0.0F, 0.0F);
            helper.assertTrue(level.addFreshEntity(forklift), "叉车应生成成功");
            helper.assertTrue(forklift.clientCargo().isEmpty(), "叉车初始 clientCargo 应为空");
            helper.assertTrue(forklift.clientCargoItem().isEmpty(), "叉车初始 clientCargoItem 应为空");
            helper.assertValueEqual(0.0F, forklift.clientCargoFill(), "叉车初始 clientCargoFill=0");

            helper.setBlock(unformedBayRel, MiStorageBlocks.RACK_BAY.get());
            helper.assertFalse(forklift.pickFrom(level, unformedBayAbs), "未成型货架段 pickFrom 应返回 false");

            helper.assertTrue(forklift.insert(palletStack.copy(), false).isEmpty(), "叉车装入整托");
            helper.assertFalse(forklift.clientCargo().isEmpty(), "装入后 clientCargo 非空");
            helper.assertValueEqual(palletId, PalletItem.palletId(forklift.clientCargo()),
                    "clientCargo 应保留同一 pallet_id");
            helper.assertTrue(forklift.clientCargoItem().is(Items.GOLD_INGOT),
                    "clientCargoItem 应为金锭");
            helper.assertTrue(forklift.clientCargoFill() > 0.0F, "clientCargoFill 应大于 0");
            helper.assertFalse(forklift.placeInto(level, unformedBayAbs), "未成型货架段 placeInto 应返回 false");
            helper.assertFalse(forklift.isEmpty(), "placeInto 失败后叉车载货保留");

            CompoundTag savedForklift = new CompoundTag();
            forklift.saveWithoutId(savedForklift);
            forkliftCopy = new ForkliftEntity(MiStorageEntities.FORKLIFT.get(), level);
            forkliftCopy.load(savedForklift);
            helper.assertFalse(forkliftCopy.clientCargo().isEmpty(), "读档后 Forklift clientCargo 非空");
            helper.assertValueEqual(palletId, PalletItem.palletId(forkliftCopy.clientCargo()),
                    "读档后 Forklift clientCargo 保留同一 pallet_id");
            helper.assertTrue(forkliftCopy.clientCargoItem().is(Items.GOLD_INGOT),
                    "读档后 Forklift clientCargoItem 为金锭");
            helper.assertTrue(forkliftCopy.clientCargoFill() > 0.0F,
                    "读档后 Forklift clientCargoFill > 0");

            helper.assertFalse(forklift.extract(s -> true, 1, false).isEmpty(), "叉车卸下整托");
            helper.assertTrue(forklift.clientCargo().isEmpty(), "卸下后 clientCargo 应清空");
            helper.assertTrue(forklift.clientCargoItem().isEmpty(), "卸下后 clientCargoItem 应清空");
            helper.assertValueEqual(0.0F, forklift.clientCargoFill(), "卸下后 clientCargoFill=0");

            // 2. AgvEntity 同步载货（插入 / 存读档 / 取出）
            agv = new AgvEntity(level, agvPos.getX() + 0.5D, agvPos.getY(), agvPos.getZ() + 0.5D);
            helper.assertTrue(level.addFreshEntity(agv), "AGV 应生成成功");
            helper.assertTrue(agv.clientCargo().isEmpty(), "AGV 初始 clientCargo 应为空");

            helper.assertTrue(agv.insert(new ItemStack(Items.DIAMOND, 16), false).isEmpty(), "AGV 装入 16 钻石");
            helper.assertTrue(agv.clientCargo().is(Items.DIAMOND), "AGV clientCargo 物品应为钻石");
            helper.assertValueEqual(16, agv.clientCargo().getCount(), "AGV clientCargo 数量应为 16");

            CompoundTag savedAgv = new CompoundTag();
            agv.saveWithoutId(savedAgv);
            agvCopy = new AgvEntity(level, agvPos.getX() + 0.5D, agvPos.getY(), agvPos.getZ() + 0.5D);
            agvCopy.load(savedAgv);
            helper.assertTrue(agvCopy.clientCargo().is(Items.DIAMOND), "读档后 AGV clientCargo 物品应为钻石");
            helper.assertValueEqual(16, agvCopy.clientCargo().getCount(), "读档后 AGV clientCargo 数量应为 16");

            helper.assertValueEqual(16, agv.extract(s -> true, 16, false).getCount(), "AGV 卸下 16 钻石");
            helper.assertTrue(agv.clientCargo().isEmpty(), "卸下后 AGV clientCargo 应清空");
        } finally {
            if (forklift != null) {
                forklift.extract(s -> true, 1, false);
                forklift.discard();
            }
            if (forkliftCopy != null) {
                forkliftCopy.extract(s -> true, 1, false);
                forkliftCopy.discard();
            }
            if (agv != null) {
                agv.extract(s -> true, 64, false);
                agv.discard();
            }
            if (agvCopy != null) {
                agvCopy.extract(s -> true, 64, false);
                agvCopy.discard();
            }
            registry.remove(palletId);
            helper.setBlock(unformedBayRel, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }
}
