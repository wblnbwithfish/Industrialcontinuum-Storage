package io.github.muxue1230.mi.storage.neoforge.menu;

import io.github.muxue1230.mi.storage.neoforge.MiStorageMenus;
import io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 码垛机 / 拆垛机界面：17 个容器槽按 9 列网格排布（散件槽 0..15 + 托盘槽 16）。
 *
 * <p>槽位进出限制由 {@link PalletMachineBlockEntity#canPlaceItem} 决定；
 * {@link AbstractStorageMenu#addStorageSlots} 的槽位把 {@code mayPlace} 委托给它
 * （1.21 原版 {@code Slot.mayPlace} 恒为 true，不会自动查容器）。</p>
 */
public class PalletMachineMenu extends AbstractStorageMenu {
    private static final int START_X = 8;
    private static final int START_Y = 18;

    public PalletMachineMenu(int containerId, Inventory playerInventory, PalletMachineBlockEntity machine) {
        super(MiStorageMenus.PALLET_MACHINE.get(), containerId, playerInventory, machine);
        int rows = (machine.getContainerSize() + 8) / 9;
        addStorageSlots(machine, machine.getContainerSize(), START_X, START_Y);
        addPlayerInventory(START_X, START_Y + rows * 18 + 14);
    }

    public PalletMachineMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buf) {
        this(containerId, playerInventory, resolve(playerInventory.player, buf));
    }

    private static PalletMachineBlockEntity resolve(Player player, FriendlyByteBuf buf) {
        var pos = buf.readBlockPos();
        if (player.level().getBlockEntity(pos) instanceof PalletMachineBlockEntity machine) {
            return machine;
        }
        throw new IllegalStateException("托盘机方块实体缺失: " + pos);
    }

    public PalletMachineBlockEntity machine() {
        return (PalletMachineBlockEntity) container;
    }

    @Override
    protected int storageSlotMaxStackSize(int index) {
        return index == PalletMachineBlockEntity.PALLET_SLOT ? 1 : -1;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return quickMove(player, index, storageSlots());
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }
}
