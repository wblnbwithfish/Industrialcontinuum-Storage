package io.github.muxue1230.mi.storage.neoforge.client;

import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageMenus;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** 客户端专用注册（专用服务器上不会加载这个类）。 */
public final class MiStorageClient {
    private MiStorageClient() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterMenuScreensEvent.class, MiStorageClient::onScreens);
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class, MiStorageClient::onRenderers);
        ForkliftClientInput.register(modBus);
    }

    private static void onRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(MiStorageEntities.FORKLIFT.get(), ForkliftRenderer::new);
        event.registerEntityRenderer(MiStorageEntities.AGV.get(), AgvRenderer::new);

        event.registerBlockEntityRenderer(MiStorageBlockEntities.PALLET.get(), UnitLoadBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(MiStorageBlockEntities.ROLLER.get(), UnitLoadBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(MiStorageBlockEntities.SORTER.get(), UnitLoadBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(MiStorageBlockEntities.WEIGH_SCALE.get(), UnitLoadBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(MiStorageBlockEntities.SCAN_GATE.get(), UnitLoadBlockEntityRenderer::new);

        event.registerBlockEntityRenderer(MiStorageBlockEntities.ATM_TANK.get(), TankGaugeRenderer::new);
        event.registerBlockEntityRenderer(MiStorageBlockEntities.GAS_HOLDER.get(), TankGaugeRenderer::new);
        event.registerBlockEntityRenderer(MiStorageBlockEntities.CRYO_TANK.get(), TankGaugeRenderer::new);
        event.registerBlockEntityRenderer(MiStorageBlockEntities.SPHERE_TANK.get(), TankGaugeRenderer::new);

        event.registerBlockEntityRenderer(MiStorageBlockEntities.ASRS.get(), ctx -> new AsrsStackerRenderer(ctx));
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