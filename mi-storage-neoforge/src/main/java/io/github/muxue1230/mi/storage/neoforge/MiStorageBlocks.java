package io.github.muxue1230.mi.storage.neoforge;

import io.github.muxue1230.mi.storage.MiStorageIds;
import io.github.muxue1230.mi.storage.neoforge.block.CrateTier;
import io.github.muxue1230.mi.storage.neoforge.block.IndustrialCrateBlock;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlock;
import io.github.muxue1230.mi.storage.neoforge.rack.RackBayBlock;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlock;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 方块与方块物品注册。 */
public final class MiStorageBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MiStorageIds.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MiStorageIds.MOD_ID);

    /** 存取口：input=true 为进料口，false 为出料口。 */
    public static final DeferredBlock<AccessPortBlock> ACCESS_PORT = BLOCKS.register("access_port",
            () -> new AccessPortBlock(BlockBehaviour.Properties.of().strength(2.0f)));

    /** 工业箱三档。 */
    public static final DeferredBlock<IndustrialCrateBlock> CRATE_IRON =
            registerCrate("industrial_crate_iron", CrateTier.IRON, 3.0f);
    public static final DeferredBlock<IndustrialCrateBlock> CRATE_STEEL =
            registerCrate("industrial_crate_steel", CrateTier.STEEL, 4.0f);
    public static final DeferredBlock<IndustrialCrateBlock> CRATE_STAINLESS =
            registerCrate("industrial_crate_stainless", CrateTier.STAINLESS, 5.0f);

    private static DeferredBlock<IndustrialCrateBlock> registerCrate(String name, CrateTier tier, float hardness) {
        DeferredBlock<IndustrialCrateBlock> block = BLOCKS.register(name,
                () -> new IndustrialCrateBlock(BlockBehaviour.Properties.of().strength(hardness), tier));
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    /** 托盘 / 物料笼：物品即方块物品，带 mi_storage:pallet_id 组件时代表一托。 */
    public static final DeferredBlock<PalletBlock> PALLET =
            BLOCKS.register("pallet", MiStorageBlocks::createPalletBlock);
    public static final DeferredBlock<PalletBlock> CAGE =
            BLOCKS.register("cage", MiStorageBlocks::createCageBlock);

    public static final DeferredItem<PalletItem> PALLET_ITEM =
            ITEMS.registerItem("pallet", MiStorageBlocks::createPalletItem, new net.minecraft.world.item.Item.Properties());
    public static final DeferredItem<PalletItem> CAGE_ITEM =
            ITEMS.registerItem("cage", MiStorageBlocks::createCageItem, new net.minecraft.world.item.Item.Properties());

    /** 标签物品（S1）：可贴到工业箱 / 货架控制器 / 托盘上的文本标签。 */
    public static final DeferredItem<io.github.muxue1230.mi.storage.neoforge.label.LabelItem> LABEL_ITEM =
            ITEMS.registerItem("label", io.github.muxue1230.mi.storage.neoforge.label.LabelItem::new,
                    new net.minecraft.world.item.Item.Properties());

    /** 托盘货架：控制器 + 若干 bay 段。 */
    public static final DeferredBlock<RackControllerBlock> RACK_CONTROLLER =
            BLOCKS.register("rack_controller", MiStorageBlocks::createRackController);
    public static final DeferredBlock<RackBayBlock> RACK_BAY =
            BLOCKS.register("rack_bay", MiStorageBlocks::createRackBay);

    /** 扫描门（S1-3b）：读标签/物品出数据点，命中过滤发红石脉冲。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlock> SCAN_GATE =
            BLOCKS.register("scan_gate", () -> new io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlock(
                    BlockBehaviour.Properties.of().strength(2.0f).noOcclusion()));

    /** 称重台（S1-3）：红石输出=填充比例 0-15；数据点供 PLC 读。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlock> WEIGH_SCALE =
            BLOCKS.register("weigh_scale", () -> new io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlock(
                    BlockBehaviour.Properties.of().strength(2.0f).noOcclusion()));

    /** 分拣器（S1-2）：单方块，按标签/物品 id 分向；PLC 信号留 S2b。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlock> SORTER =
            BLOCKS.register("sorter", () -> new io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlock(
                    BlockBehaviour.Properties.of().strength(2.0f).noOcclusion()));

    /** 辊筒输送线（S1-1）：单方块，独立于其他设施，可整块删除。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.roller.RollerBlock> ROLLER =
            BLOCKS.register("roller", () -> new io.github.muxue1230.mi.storage.neoforge.roller.RollerBlock(
                    BlockBehaviour.Properties.of().strength(2.0f).noOcclusion()));

    /** 料仓（S1 散料）：单方块，顶进底出，容量按 m³ 换算。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.silo.SiloBlock> SILO =
            BLOCKS.register("silo", () -> new io.github.muxue1230.mi.storage.neoforge.silo.SiloBlock(
                    BlockBehaviour.Properties.of().strength(4.0f)));

    /** 料仓振动器（S1 散料）：通电疏通邻接料仓结拱。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.silo.VibratorBlock> VIBRATOR =
            BLOCKS.register("vibrator", () -> new io.github.muxue1230.mi.storage.neoforge.silo.VibratorBlock(
                    BlockBehaviour.Properties.of().strength(2.0f)));

    /** 散料堆场标桩（S1 散料）：两根同高标桩对角圈地，1 m³ = 4 堆。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.yard.YardStakeBlock> YARD_STAKE =
            BLOCKS.register("yard_stake", () -> new io.github.muxue1230.mi.storage.neoforge.yard.YardStakeBlock(
                    BlockBehaviour.Properties.of().strength(1.5f).noOcclusion()));

    /** 常压立式储罐（S2a）：单方块占位，容量/额定压力走配置，流体走 FluidHandler 能力。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.tank.AtmTankBlock> ATM_TANK =
            BLOCKS.register("atm_tank", () -> new io.github.muxue1230.mi.storage.neoforge.tank.AtmTankBlock(
                    BlockBehaviour.Properties.of().strength(4.0f)));

    /** 防火堤（S2a）：围住常压储罐的矩形堤环，成环则拦下溢流。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.tank.BermBlock> BERM =
            BLOCKS.register("berm", () -> new io.github.muxue1230.mi.storage.neoforge.tank.BermBlock(
                    BlockBehaviour.Properties.of().strength(2.0f)));

    /** 气柜（S2a）：单方块占位，恒压削峰储存，容积/设定压力走配置。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.gas.GasHolderBlock> GAS_HOLDER =
            BLOCKS.register("gas_holder", () -> new io.github.muxue1230.mi.storage.neoforge.gas.GasHolderBlock(
                    BlockBehaviour.Properties.of().strength(4.0f)));

    /** 低温储罐（S3）：单方块占位，大容量储存 + 持续蒸发损耗，容积/蒸发率走配置。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankBlock> CRYO_TANK =
            BLOCKS.register("cryo_tank", () -> new io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankBlock(
                    BlockBehaviour.Properties.of().strength(4.0f)));

    /** 球罐控制器（S3）：放在球心，由球壳围成外径 9–15 的球体。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankBlock> SPHERE_TANK =
            BLOCKS.register("sphere_tank", () -> new io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankBlock(
                    BlockBehaviour.Properties.of().strength(4.0f)));

    /** 球罐外壳方块（S3）：围成球壳，增删时通知球心控制器重校验。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.sphere.SphereShellBlock> SPHERE_SHELL =
            BLOCKS.register("sphere_shell", () -> new io.github.muxue1230.mi.storage.neoforge.sphere.SphereShellBlock(
                    BlockBehaviour.Properties.of().strength(3.0f)));

    /** 立体仓库 · 单深（S3）：2×8×4 = 64 库位，堆垛机调度。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlock> ASRS_SINGLE =
            BLOCKS.register("asrs_single", () -> new io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlock(
                    io.github.muxue1230.mi.storage.logic.Asrs.Deep.SINGLE,
                    BlockBehaviour.Properties.of().strength(4.0f)));

    /** 立体仓库 · 双深（S3）：2×8×4×2 = 128 库位，含双伸位倒库。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlock> ASRS_DOUBLE =
            BLOCKS.register("asrs_double", () -> new io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlock(
                    io.github.muxue1230.mi.storage.logic.Asrs.Deep.DOUBLE,
                    BlockBehaviour.Properties.of().strength(4.0f)));

    /** 冷库控制器（S3）：围护封闭空间（洪水填充 ≤16384 格）+ 温度维持。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomBlock> COLD_ROOM =
            BLOCKS.register("cold_room", () -> new io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomBlock(
                    BlockBehaviour.Properties.of().strength(3.0f)));

    /** 冷库围护板（S3）：围成冷库封闭空间，增删时通知冷库控制器重算。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.zone.ColdPanelBlock> COLD_PANEL =
            BLOCKS.register("cold_panel", () -> new io.github.muxue1230.mi.storage.neoforge.zone.ColdPanelBlock(
                    BlockBehaviour.Properties.of().strength(2.5f)));

    /** 危险品库控制器（S3）：围护封闭空间（洪水填充 ≤16384 格）+ 危险品分类。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.zone.HazardStoreBlock> HAZARD_STORE =
            BLOCKS.register("hazard_store", () -> new io.github.muxue1230.mi.storage.neoforge.zone.HazardStoreBlock(
                    BlockBehaviour.Properties.of().strength(4.0f)));

    /** 危险品库围护墙（S3）：围成危险品库封闭空间，增删时通知控制器重算。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.zone.HazWallBlock> HAZ_WALL =
            BLOCKS.register("haz_wall", () -> new io.github.muxue1230.mi.storage.neoforge.zone.HazWallBlock(
                    BlockBehaviour.Properties.of().strength(3.5f)));

    /** 料箱穿梭库（S3）：每库位一只料箱（默认 16 件），穿梭车 + 提升机调度。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.miniload.MiniLoadBlock> MINILOAD =
            BLOCKS.register("miniload", () -> new io.github.muxue1230.mi.storage.neoforge.miniload.MiniLoadBlock(
                    BlockBehaviour.Properties.of().strength(3.5f)));

    /** AGV 地面导引标记（S3）：AGV 路线任务目标格。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.agv.GuideMarkerBlock> GUIDE_MARKER =
            BLOCKS.register("guide_marker", () -> new io.github.muxue1230.mi.storage.neoforge.agv.GuideMarkerBlock(
                    BlockBehaviour.Properties.of().strength(0.5f)));

    /** 大型筒仓控制器（S2a）：放在圆柱形筒仓底面中心，外径 5–9、高 8–24 外壳成型。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.silo.BulkSiloBlock> BULK_SILO =
            BLOCKS.register("bulk_silo", () -> new io.github.muxue1230.mi.storage.neoforge.silo.BulkSiloBlock(
                    BlockBehaviour.Properties.of().strength(3.5f)));

    /** 大型筒仓外壳方块（S2a）：围成圆柱壳，增删时通知控制器重校验。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.silo.SiloShellBlock> SILO_SHELL =
            BLOCKS.register("silo_shell", () -> new io.github.muxue1230.mi.storage.neoforge.silo.SiloShellBlock(
                    BlockBehaviour.Properties.of().strength(2.5f)));

    /** 驶入式货架（S2a）：巷道后进先出（LIFO），高密度多巷道。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.lanerack.LaneRackBlock> DRIVE_IN_RACK =
            BLOCKS.register("drive_in_rack", () -> new io.github.muxue1230.mi.storage.neoforge.lanerack.LaneRackBlock(
                    io.github.muxue1230.mi.storage.logic.LaneRack.Mode.LIFO,
                    BlockBehaviour.Properties.of().strength(3.0f)));

    /** 重力货架（S2a）：巷道先进先出（FIFO），高密度多巷道。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.lanerack.LaneRackBlock> GRAVITY_RACK =
            BLOCKS.register("gravity_rack", () -> new io.github.muxue1230.mi.storage.neoforge.lanerack.LaneRackBlock(
                    io.github.muxue1230.mi.storage.logic.LaneRack.Mode.FIFO,
                    BlockBehaviour.Properties.of().strength(3.0f)));

    /** 码垛机（S1）：16 堆散件 → 一托整托（带托盘 UUID）。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlock> PALLETIZER =
            BLOCKS.register("palletizer", () -> new io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlock(
                    BlockBehaviour.Properties.of().strength(2.5f),
                    io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineMode.PALLETIZER));

    /** 拆垛机（S1）：一托整托 → 散件（拆完回收空托）。 */
    public static final DeferredBlock<io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlock> DEPALLETIZER =
            BLOCKS.register("depalletizer", () -> new io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlock(
                    BlockBehaviour.Properties.of().strength(2.5f),
                    io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineMode.DEPALLETIZER));

    private static RackControllerBlock createRackController() {
        return new RackControllerBlock(BlockBehaviour.Properties.of().strength(4.0f));
    }

    private static RackBayBlock createRackBay() {
        return new RackBayBlock(BlockBehaviour.Properties.of().strength(3.0f));
    }

    private static PalletBlock createPalletBlock() {
        return new PalletBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion(), () -> PALLET_ITEM.get());
    }

    private static PalletBlock createCageBlock() {
        return new PalletBlock(BlockBehaviour.Properties.of().strength(1.0f).noOcclusion(), () -> CAGE_ITEM.get());
    }

    private static PalletItem createPalletItem(net.minecraft.world.item.Item.Properties props) {
        return new PalletItem(PALLET.get(), props, 16);
    }

    private static PalletItem createCageItem(net.minecraft.world.item.Item.Properties props) {
        return new PalletItem(CAGE.get(), props, 27);
    }
    static {
        ITEMS.registerSimpleBlockItem(ACCESS_PORT);
        ITEMS.registerSimpleBlockItem(RACK_CONTROLLER);
        ITEMS.registerSimpleBlockItem(RACK_BAY);
        ITEMS.registerSimpleBlockItem(ROLLER);
        ITEMS.registerSimpleBlockItem(SORTER);
        ITEMS.registerSimpleBlockItem(WEIGH_SCALE);
        ITEMS.registerSimpleBlockItem(SCAN_GATE);
        ITEMS.registerSimpleBlockItem(SILO);
        ITEMS.registerSimpleBlockItem(VIBRATOR);
        ITEMS.registerSimpleBlockItem(YARD_STAKE);
        ITEMS.registerSimpleBlockItem(PALLETIZER);
        ITEMS.registerSimpleBlockItem(DEPALLETIZER);
        ITEMS.registerSimpleBlockItem(ATM_TANK);
        ITEMS.registerSimpleBlockItem(BERM);
        ITEMS.registerSimpleBlockItem(GAS_HOLDER);
        ITEMS.registerSimpleBlockItem(CRYO_TANK);
        ITEMS.registerSimpleBlockItem(SPHERE_TANK);
        ITEMS.registerSimpleBlockItem(SPHERE_SHELL);
        ITEMS.registerSimpleBlockItem(ASRS_SINGLE);
        ITEMS.registerSimpleBlockItem(ASRS_DOUBLE);
        ITEMS.registerSimpleBlockItem(COLD_ROOM);
        ITEMS.registerSimpleBlockItem(COLD_PANEL);
        ITEMS.registerSimpleBlockItem(HAZARD_STORE);
        ITEMS.registerSimpleBlockItem(HAZ_WALL);
        ITEMS.registerSimpleBlockItem(MINILOAD);
        ITEMS.registerSimpleBlockItem(GUIDE_MARKER);
        ITEMS.registerSimpleBlockItem(BULK_SILO);
        ITEMS.registerSimpleBlockItem(SILO_SHELL);
        ITEMS.registerSimpleBlockItem(DRIVE_IN_RACK);
        ITEMS.registerSimpleBlockItem(GRAVITY_RACK);
        // 叉车 / AGV 生成物品（普通 Entity 不能用原版 SpawnEggItem）
    }

    public static final DeferredItem<io.github.muxue1230.mi.storage.neoforge.forklift.ForkliftSpawnItem> FORKLIFT_SPAWN_ITEM =
            ITEMS.register("forklift_spawn_egg", () -> new io.github.muxue1230.mi.storage.neoforge.forklift.ForkliftSpawnItem(
                    new net.minecraft.world.item.Item.Properties()));
    public static final DeferredItem<io.github.muxue1230.mi.storage.neoforge.agv.AgvSpawnItem> AGV_SPAWN_ITEM =
            ITEMS.register("agv_spawn_egg", () -> new io.github.muxue1230.mi.storage.neoforge.agv.AgvSpawnItem(
                    new net.minecraft.world.item.Item.Properties()));

    private MiStorageBlocks() {}
}