package io.github.wblnn.mistorage.neoforge;

import io.github.muxue1230.mi.api.MiApi;
import io.github.wblnn.mistorage.MiStorage;
import io.github.wblnn.mistorage.MiStorageIds;
import io.github.wblnn.mistorage.neoforge.client.MiStorageClient;
import io.github.wblnn.mistorage.neoforge.pallet.PalletItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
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
            MiStorage.setPalletMaterializer(
                    record -> PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), record.id()));
            MiStorage.init();
            MiApi.Internal.markStorageInstalled();
            LOGGER.info("[mi_storage] 注册完成, storage().installed()={}", MiApi.storage().installed());
        } catch (Throwable t) {
            LOGGER.error("[mi_storage] 注册失败", t);
        }
    }

    private static void onRegisterPayloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) {
        net.neoforged.neoforge.network.registration.PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(
                io.github.wblnn.mistorage.neoforge.net.SetSorterRulePayload.TYPE,
                io.github.wblnn.mistorage.neoforge.net.SetSorterRulePayload.STREAM_CODEC,
                io.github.wblnn.mistorage.neoforge.net.SetSorterRulePayload::handleServer);
    }

    private void onCapabilities(RegisterCapabilitiesEvent event) {
        // 工业箱是容器，不限速（限速在存取口）
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.CRATE.get(),
                (be, side) -> new InvWrapper(be));
        // 存取口：无缓冲，ItemHandler 直接把 insert/extract 转发到邻接货架（受 TokenBucket 限速）
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.ACCESS_PORT.get(),
                (be, side) -> new io.github.wblnn.mistorage.neoforge.port.PortItemHandler(be));
        // 辊筒：只收/只出整单元（带 pallet_id 的满托/料笼）
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.SORTER.get(),
                (be, side) -> new io.github.wblnn.mistorage.neoforge.sorter.SorterItemHandler(be));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MiStorageBlockEntities.ROLLER.get(),
                (be, side) -> new io.github.wblnn.mistorage.neoforge.roller.RollerItemHandler(be));
    }
}