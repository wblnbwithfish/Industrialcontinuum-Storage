package io.github.wblnn.mistorage.neoforge;

import io.github.wblnn.mistorage.MiStorageIds;

import io.github.wblnn.mistorage.neoforge.block.CrateBlockEntity;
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

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.wblnn.mistorage.neoforge.pallet.PalletBlockEntity>> PALLET =
            BLOCK_ENTITIES.register("pallet", MiStorageBlockEntities::createPalletType);

    private static BlockEntityType<io.github.wblnn.mistorage.neoforge.pallet.PalletBlockEntity> createPalletType() {

        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.wblnn.mistorage.neoforge.pallet.PalletBlockEntity(PALLET.get(), pos, state),
                MiStorageBlocks.PALLET.get(),
                MiStorageBlocks.CAGE.get()
        ).build(null);
    }

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.wblnn.mistorage.neoforge.rack.RackControllerBlockEntity>> RACK_CONTROLLER =
            BLOCK_ENTITIES.register("rack_controller", MiStorageBlockEntities::createRackControllerType);

    private static BlockEntityType<io.github.wblnn.mistorage.neoforge.rack.RackControllerBlockEntity> createRackControllerType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.wblnn.mistorage.neoforge.rack.RackControllerBlockEntity(RACK_CONTROLLER.get(), pos, state),
                MiStorageBlocks.RACK_CONTROLLER.get()
        ).build(null);
    }

    /** 存取口：无自有缓冲，insert/extract 转发到邻接宿主的 RackStorage。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.wblnn.mistorage.neoforge.port.AccessPortBlockEntity>> ACCESS_PORT =
            BLOCK_ENTITIES.register("access_port", MiStorageBlockEntities::createAccessPortType);

    private static BlockEntityType<io.github.wblnn.mistorage.neoforge.port.AccessPortBlockEntity> createAccessPortType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.wblnn.mistorage.neoforge.port.AccessPortBlockEntity(pos, state),
                MiStorageBlocks.ACCESS_PORT.get()
        ).build(null);
    }

    /** 辊筒：持 1 个整单元 + progress。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.wblnn.mistorage.neoforge.roller.RollerBlockEntity>> ROLLER =
            BLOCK_ENTITIES.register("roller", MiStorageBlockEntities::createRollerType);

    private static BlockEntityType<io.github.wblnn.mistorage.neoforge.roller.RollerBlockEntity> createRollerType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.wblnn.mistorage.neoforge.roller.RollerBlockEntity(pos, state),
                MiStorageBlocks.ROLLER.get()
        ).build(null);
    }

    /** 分拣器：1 个整单元 + progress + 三条输出规则。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.wblnn.mistorage.neoforge.sorter.SorterBlockEntity>> SORTER =
            BLOCK_ENTITIES.register("sorter", MiStorageBlockEntities::createSorterType);

    private static BlockEntityType<io.github.wblnn.mistorage.neoforge.sorter.SorterBlockEntity> createSorterType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.wblnn.mistorage.neoforge.sorter.SorterBlockEntity(pos, state),
                MiStorageBlocks.SORTER.get()
        ).build(null);
    }
    /** 称重台：1 整托单元，读填充度出红石/数据点。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.wblnn.mistorage.neoforge.weigh.WeighScaleBlockEntity>> WEIGH_SCALE =
            BLOCK_ENTITIES.register("weigh_scale", MiStorageBlockEntities::createWeighScaleType);

    private static BlockEntityType<io.github.wblnn.mistorage.neoforge.weigh.WeighScaleBlockEntity> createWeighScaleType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.wblnn.mistorage.neoforge.weigh.WeighScaleBlockEntity(pos, state),
                MiStorageBlocks.WEIGH_SCALE.get()
        ).build(null);
    }
    /** 扫描门：1 整托单元，读标签/物品出数据点 + 命中过滤的红石脉冲。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.wblnn.mistorage.neoforge.scan.ScanGateBlockEntity>> SCAN_GATE =
            BLOCK_ENTITIES.register("scan_gate", MiStorageBlockEntities::createScanGateType);

    private static BlockEntityType<io.github.wblnn.mistorage.neoforge.scan.ScanGateBlockEntity> createScanGateType() {
        return BlockEntityType.Builder.of(
                (pos, state) -> new io.github.wblnn.mistorage.neoforge.scan.ScanGateBlockEntity(pos, state),
                MiStorageBlocks.SCAN_GATE.get()
        ).build(null);
    }
    private MiStorageBlockEntities() {}
}