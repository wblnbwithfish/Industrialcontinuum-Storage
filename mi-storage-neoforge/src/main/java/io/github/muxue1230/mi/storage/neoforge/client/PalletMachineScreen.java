package io.github.muxue1230.mi.storage.neoforge.client;

import io.github.muxue1230.mi.storage.neoforge.menu.PalletMachineMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** 码垛机 / 拆垛机界面。 */
public class PalletMachineScreen extends AbstractStorageScreen<PalletMachineMenu> {
    public PalletMachineScreen(PalletMachineMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }
}
