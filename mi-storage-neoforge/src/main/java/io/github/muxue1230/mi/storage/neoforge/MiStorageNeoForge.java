package io.github.muxue1230.mi.storage.neoforge;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.storage.MiStorage;
import io.github.muxue1230.mi.storage.MiStorageIds;
import io.github.muxue1230.mi.storage.neoforge.client.MiStorageClient;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(MiStorageIds.MOD_ID)
public final class MiStorageNeoForge {
    private static final Logger LOGGER = LoggerFactory.getLogger("mi_storage");

    public MiStorageNeoForge(IEventBus modBus, net.neoforged.fml.ModContainer modContainer) {
        // 独立 config：辊筒速度等（不复用 Core 的 ports.*）
        modContainer.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER, MiStorageConfig.SPEC);
        modBus.addListener(RegisterCapabilitiesEvent.class, this::onCapabilities);
        modBus.addListener(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent.class,
                MiStorageNeoForge::onRegisterPayloads);
        MiStorageBlocks.BLOCKS.register(modBus);
        MiStorageBlocks.ITEMS.register(modBus);
        MiStorageBlockEntities.BLOCK_ENTITIES.register(modBus);
        MiStorageMenus.MENUS.register(modBus);
        MiStorageDataComponents.DATA_COMPONENTS.register(modBus);
        MiStorageEntities.ENTITIES.register(modBus);
        MiStorageCreativeTab.TABS.register(modBus);
        // 拆除掉落分 tick 生成：每 tick 最多 drops.stacksPerTick 堆（G1 掉落风暴不卡）
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                net.neoforged.neoforge.event.tick.LevelTickEvent.Post.class, event -> {
                    if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                        io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops.get(serverLevel).flush(serverLevel);
                    }
                });
        if (FMLEnvironment.dist == Dist.CLIENT) {
            MiStorageClient.register(modBus);
        }

        boolean structures = MiApi.structures() != null;
        boolean inventory = MiApi.inventory() != null;
        boolean plc = MiApi.plc() != null;
        LOGGER.info("[mi_storage] Core API 可用性: structures={} inventory={} plc={} materials={}",
                structures, inventory, plc, MiApi.materials() != null);

        if (!structures || !inventory || !plc) {
            LOGGER.error("[mi_storage] Core API 不可用，跳过注册。请确认 mods 里有 Modern Industry Core。");
            return;
        }

        try {
            // 逻辑模块不能引用 PalletItem，托盘物化器只能在这里注入 —— 且必须在 init() 之前，
            // init() 会把捕获到的物化器闭包进 mi_storage:rack 的工厂。
            MiStorage.setPalletMaterializer(record -> PalletItem.withPallet(record));
            MiStorage.init();
            // AGV 路线任务派发桥：PLC 指令 mi_storage:agv_dispatch → 最近 AGV + 导引标记校验 + L 形路线
            io.github.muxue1230.mi.storage.plc.AgvTasks.setDispatcher(
                    io.github.muxue1230.mi.storage.neoforge.agv.AgvEntity::dispatchNearest);
            MiApi.Internal.markStorageInstalled();
            LOGGER.info("[mi_storage] 注册完成, storage().installed()={}", MiApi.storage().installed());
        } catch (Throwable t) {
            LOGGER.error("[mi_storage] 注册失败", t);
        }
    }

    private static void onRegisterPayloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) {
        net.neoforged.neoforge.network.registration.PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(
                io.github.muxue1230.mi.storage.neoforge.net.SetSorterRulePayload.TYPE,
                io.github.muxue1230.mi.storage.neoforge.net.SetSorterRulePayload.STREAM_CODEC,
                io.github.muxue1230.mi.storage.neoforge.net.SetSorterRulePayload::handleServer);
        registrar.playToServer(
                io.github.muxue1230.mi.storage.neoforge.net.SetScanFilterPayload.TYPE,
                io.github.muxue1230.mi.storage.neoforge.net.SetScanFilterPayload.STREAM_CODEC,
                io.github.muxue1230.mi.storage.neoforge.net.SetScanFilterPayload::handleServer);
        registrar.playToServer(
                io.github.muxue1230.mi.storage.neoforge.net.SetHazardClassPayload.TYPE,
                io.github.muxue1230.mi.storage.neoforge.net.SetHazardClassPayload.STREAM_CODEC,
                io.github.muxue1230.mi.storage.neoforge.net.SetHazardClassPayload::handleServer);
        registrar.playToServer(
                io.github.muxue1230.mi.storage.neoforge.net.SetColdRoomTargetPayload.TYPE,
                io.github.muxue1230.mi.storage.neoforge.net.SetColdRoomTargetPayload.STREAM_CODEC,
                io.github.muxue1230.mi.storage.neoforge.net.SetColdRoomTargetPayload::handleServer);
        registrar.playToServer(
                io.github.muxue1230.mi.storage.neoforge.net.ForkliftActionPayload.TYPE,
                io.github.muxue1230.mi.storage.neoforge.net.ForkliftActionPayload.STREAM_CODEC,
                io.github.muxue1230.mi.storage.neoforge.net.ForkliftActionPayload::handleServer);
    }

    private void onCapabilities(RegisterCapabilitiesEvent event) {
        // 工业箱：容器 + 端口限速（吞吐复用 ports.itemsPerTick，与存取口同一口径）
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.CRATE.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.block.CrateItemHandler(be));
        // 存取口：无缓冲，ItemHandler 直接把 insert/extract 转发到邻接货架（受 TokenBucket 限速）
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.ACCESS_PORT.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.port.PortItemHandler(be));
        // 辊筒：只收/只出整单元（带 pallet_id 的满托/料笼）
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.SORTER.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.sorter.SorterItemHandler(be));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.ROLLER.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.roller.RollerItemHandler(be));
        // 料仓：顶进底出，只收散料
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.SILO.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.silo.SiloItemHandler(be, side));
        // 散料堆场标桩：顶面倒料、侧面铲出，两根标桩共享同一份存量
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.YARD_STAKE.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.yard.YardItemHandler(be, side));
        // 码垛机 / 拆垛机：容器槽进出限制由 canPlaceItem 决定（散件槽 / 托盘槽，托盘槽上限 1）
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.PALLET_MACHINE.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineItemHandler(be));
        // 称重台 / 扫描门：单托盘单元停留位，只收/只出带 pallet_id 的整托
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.WEIGH_SCALE.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.pallet.PalletUnitItemHandler(be, be::unit));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.SCAN_GATE.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.pallet.PalletUnitItemHandler(be, be::unit));
        // 常压储罐：流体能力适配（Core 管道/泵可对接）
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, MiStorageBlockEntities.ATM_TANK.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.tank.AtmTankFluidHandler(be));
        // 气柜：流体能力适配（恒压削峰储存）
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, MiStorageBlockEntities.GAS_HOLDER.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.gas.GasHolderFluidHandler(be));
        // 低温储罐：仅暴露流体能力；主动保冷走 MI 原生 EnergyPort（J/W），FE 转换由主模组 mi:grid_tie_converter 负责
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, MiStorageBlockEntities.CRYO_TANK.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankFluidHandler(be));
        // 球罐：流体能力适配（球壳成型 + 设计压力上限/安全阀）
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, MiStorageBlockEntities.SPHERE_TANK.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankFluidHandler(be));
        // 大型筒仓：顶进底出，只收散料（未成型拒收）
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.BULK_SILO.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.silo.BulkSiloItemHandler(be, side));
        // 驶入式 / 重力货架：每条巷道一个槽位，FIFO/LIFO 由方块类型决定
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.LANE_RACK.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.lanerack.LaneRackItemHandler(be));
        // 立体仓库：单深 / 双深，堆垛机调度存取
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.ASRS.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.asrs.AsrsItemHandler(be));
        // 料箱穿梭库：料箱 + 穿梭车/提升机调度
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.MINILOAD.get(),
                (be, side) -> new io.github.muxue1230.mi.storage.neoforge.miniload.MiniLoadItemHandler(be));
    }
}