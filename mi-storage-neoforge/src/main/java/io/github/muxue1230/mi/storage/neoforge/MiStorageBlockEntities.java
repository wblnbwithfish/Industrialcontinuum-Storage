package io.github.muxue1230.mi.storage.neoforge;

import io.github.muxue1230.mi.storage.MiStorageIds;

import io.github.muxue1230.mi.storage.neoforge.block.CrateBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 方块实体类型注册。 */
public final class MiStorageBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MiStorageIds.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CrateBlockEntity>> CRATE =
            BLOCK_ENTITIES.register("industrial_crate", () -> BlockEntityType.Builder.of(
                    CrateBlockEntity::new,
                    MiStorageBlocks.CRATE_IRON.get(),
                    MiStorageBlocks.CRATE_STEEL.get(),
                    MiStorageBlocks.CRATE_STAINLESS.get()
            ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlockEntity>> PALLET =
            BLOCK_ENTITIES.register("pallet", MiStorageBlockEntities::createPalletType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlockEntity> createPalletType() {

        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlockEntity(PALLET.get(), pos, state),
                MiStorageBlocks.PALLET.get(),
                MiStorageBlocks.CAGE.get()
        ).build(null);
    }

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity>> RACK_CONTROLLER =
            BLOCK_ENTITIES.register("rack_controller", MiStorageBlockEntities::createRackControllerType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity> createRackControllerType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity(RACK_CONTROLLER.get(), pos, state),
                MiStorageBlocks.RACK_CONTROLLER.get()
        ).build(null);
    }

    /** 存取口：无自有缓冲，insert/extract 转发到邻接宿主的 RackStorage。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlockEntity>> ACCESS_PORT =
            BLOCK_ENTITIES.register("access_port", MiStorageBlockEntities::createAccessPortType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlockEntity> createAccessPortType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlockEntity(pos, state),
                MiStorageBlocks.ACCESS_PORT.get()
        ).build(null);
    }

    /** 辊筒：持 1 个整单元 + progress。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity>> ROLLER =
            BLOCK_ENTITIES.register("roller", MiStorageBlockEntities::createRollerType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity> createRollerType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity(pos, state),
                MiStorageBlocks.ROLLER.get()
        ).build(null);
    }

    /** 分拣器：1 个整单元 + progress + 三条输出规则。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity>> SORTER =
            BLOCK_ENTITIES.register("sorter", MiStorageBlockEntities::createSorterType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity> createSorterType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity(pos, state),
                MiStorageBlocks.SORTER.get()
        ).build(null);
    }
    /** 称重台：1 整托单元，读填充度出红石/数据点。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlockEntity>> WEIGH_SCALE =
            BLOCK_ENTITIES.register("weigh_scale", MiStorageBlockEntities::createWeighScaleType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlockEntity> createWeighScaleType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlockEntity(pos, state),
                MiStorageBlocks.WEIGH_SCALE.get()
        ).build(null);
    }
    /** 扫描门：1 整托单元，读标签/物品出数据点 + 命中过滤的红石脉冲。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity>> SCAN_GATE =
            BLOCK_ENTITIES.register("scan_gate", MiStorageBlockEntities::createScanGateType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity> createScanGateType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity(pos, state),
                MiStorageBlocks.SCAN_GATE.get()
        ).build(null);
    }
    /** 料仓：单一散料 + 容量 + 结拱。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.silo.SiloBlockEntity>> SILO =
            BLOCK_ENTITIES.register("silo", MiStorageBlockEntities::createSiloType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.silo.SiloBlockEntity> createSiloType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.silo.SiloBlockEntity(pos, state),
                MiStorageBlocks.SILO.get()
        ).build(null);
    }
    /** 散料堆场标桩：两根同高标桩圈地，主桩持有堆场存量。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.yard.YardStakeBlockEntity>> YARD_STAKE =
            BLOCK_ENTITIES.register("yard_stake", MiStorageBlockEntities::createYardStakeType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.yard.YardStakeBlockEntity> createYardStakeType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.yard.YardStakeBlockEntity(pos, state),
                MiStorageBlocks.YARD_STAKE.get()
        ).build(null);
    }
    /** 码垛机 / 拆垛机：同一方块实体按方块模式区分，16 散件槽 + 1 托盘槽。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity>> PALLET_MACHINE =
            BLOCK_ENTITIES.register("pallet_machine", MiStorageBlockEntities::createPalletMachineType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity> createPalletMachineType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity(pos, state),
                MiStorageBlocks.PALLETIZER.get(),
                MiStorageBlocks.DEPALLETIZER.get()
        ).build(null);
    }
    /** 常压立式储罐：单液储存 + 常压限制 + 防火堤围护校验。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.tank.AtmTankBlockEntity>> ATM_TANK =
            BLOCK_ENTITIES.register("atm_tank", MiStorageBlockEntities::createAtmTankType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.tank.AtmTankBlockEntity> createAtmTankType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.tank.AtmTankBlockEntity(pos, state),
                MiStorageBlocks.ATM_TANK.get()
        ).build(null);
    }
    /** 气柜：恒压削峰储存 + 放散统计。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.gas.GasHolderBlockEntity>> GAS_HOLDER =
            BLOCK_ENTITIES.register("gas_holder", MiStorageBlockEntities::createGasHolderType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.gas.GasHolderBlockEntity> createGasHolderType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.gas.GasHolderBlockEntity(pos, state),
                MiStorageBlocks.GAS_HOLDER.get()
        ).build(null);
    }
    /** 低温储罐：大容量储存 + 每 tick 蒸发损耗。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankBlockEntity>> CRYO_TANK =
            BLOCK_ENTITIES.register("cryo_tank", MiStorageBlockEntities::createCryoTankType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankBlockEntity> createCryoTankType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankBlockEntity(pos, state),
                MiStorageBlocks.CRYO_TANK.get()
        ).build(null);
    }
    /** 料箱穿梭库：料箱 + 穿梭车/提升机调度。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.miniload.MiniLoadBlockEntity>> MINILOAD =
            BLOCK_ENTITIES.register("miniload", MiStorageBlockEntities::createMiniLoadType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.miniload.MiniLoadBlockEntity> createMiniLoadType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.miniload.MiniLoadBlockEntity(pos, state),
                MiStorageBlocks.MINILOAD.get()
        ).build(null);
    }
    /** 冷库：围护封闭空间 + 温度维持。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomBlockEntity>> COLD_ROOM =
            BLOCK_ENTITIES.register("cold_room", MiStorageBlockEntities::createColdRoomType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomBlockEntity> createColdRoomType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomBlockEntity(pos, state),
                MiStorageBlocks.COLD_ROOM.get()
        ).build(null);
    }
    /** 危险品库：围护封闭空间 + 危险品分类。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.zone.HazardStoreBlockEntity>> HAZARD_STORE =
            BLOCK_ENTITIES.register("hazard_store", MiStorageBlockEntities::createHazardStoreType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.zone.HazardStoreBlockEntity> createHazardStoreType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.zone.HazardStoreBlockEntity(pos, state),
                MiStorageBlocks.HAZARD_STORE.get()
        ).build(null);
    }
    /** 立体仓库：单深 / 双深共用方块实体类型，堆垛机调度存取。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlockEntity>> ASRS =
            BLOCK_ENTITIES.register("asrs", MiStorageBlockEntities::createAsrsType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlockEntity> createAsrsType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlockEntity(pos, state),
                MiStorageBlocks.ASRS_SINGLE.get(),
                MiStorageBlocks.ASRS_DOUBLE.get()
        ).build(null);
    }
    /** 球罐：球形外壳几何成型 + 压力上限/安全阀。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankBlockEntity>> SPHERE_TANK =
            BLOCK_ENTITIES.register("sphere_tank", MiStorageBlockEntities::createSphereTankType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankBlockEntity> createSphereTankType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankBlockEntity(pos, state),
                MiStorageBlocks.SPHERE_TANK.get()
        ).build(null);
    }
    /** 大型筒仓：外壳几何成型 + 散料存量。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.silo.BulkSiloBlockEntity>> BULK_SILO =
            BLOCK_ENTITIES.register("bulk_silo", MiStorageBlockEntities::createBulkSiloType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.silo.BulkSiloBlockEntity> createBulkSiloType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.silo.BulkSiloBlockEntity(pos, state),
                MiStorageBlocks.BULK_SILO.get()
        ).build(null);
    }
    /** 驶入式 / 重力货架：FIFO/LIFO 由方块类型决定，共用方块实体类型。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.muxue1230.mi.storage.neoforge.lanerack.LaneRackBlockEntity>> LANE_RACK =
            BLOCK_ENTITIES.register("lane_rack", MiStorageBlockEntities::createLaneRackType);

    private static BlockEntityType<io.github.muxue1230.mi.storage.neoforge.lanerack.LaneRackBlockEntity> createLaneRackType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.muxue1230.mi.storage.neoforge.lanerack.LaneRackBlockEntity(pos, state),
                MiStorageBlocks.DRIVE_IN_RACK.get(),
                MiStorageBlocks.GRAVITY_RACK.get()
        ).build(null);
    }
    private MiStorageBlockEntities() {}
}