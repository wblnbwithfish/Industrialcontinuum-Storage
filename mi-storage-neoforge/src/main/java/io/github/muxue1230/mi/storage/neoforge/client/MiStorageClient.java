package io.github.muxue1230.mi.storage.neoforge.client;

import io.github.muxue1230.mi.storage.neoforge.MiStorageMenus;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** 客户端专用注册（专用服务器上不会加载这个类）。 */
public final class MiStorageClient {
    private MiStorageClient() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterMenuScreensEvent.class, MiStorageClient::onScreens);
        modBus.addListener(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers.class,
                MiStorageClient::onRenderers);
    }

    private static void onRenderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(io.github.muxue1230.mi.storage.neoforge.MiStorageEntities.FORKLIFT.get(),
                io.github.muxue1230.mi.storage.neoforge.client.ForkliftRenderer::new);
        event.registerEntityRenderer(io.github.muxue1230.mi.storage.neoforge.MiStorageEntities.AGV.get(),
                io.github.muxue1230.mi.storage.neoforge.client.AgvRenderer::new);
    }

    private static void onScreens(RegisterMenuScreensEvent event) {
        event.register(MiStorageMenus.CRATE.get(), CrateScreen::new);
        event.register(MiStorageMenus.RACK.get(), RackScreen::new);
        event.register(MiStorageMenus.SORTER.get(), SorterScreen::new);
        event.register(MiStorageMenus.SCAN_GATE.get(), ScanGateScreen::new);
        event.register(MiStorageMenus.HAZARD_STORE.get(), HazardStoreScreen::new);
        event.register(MiStorageMenus.COLD_ROOM.get(), ColdRoomScreen::new);
        event.register(MiStorageMenus.PALLET_MACHINE.get(), PalletMachineScreen::new);
    }
}