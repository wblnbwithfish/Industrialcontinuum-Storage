package io.github.muxue1230.mi.storage.neoforge.menu;

import io.github.muxue1230.mi.storage.neoforge.MiStorageMenus;
import io.github.muxue1230.mi.storage.neoforge.block.CrateBlockEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 工业箱 GUI：9 列网格，最多 12 行（108 槽）。
 *
 * <p>锁定格操作：<b>空手点击</b>槽位可把该槽锁成当前物品，再点一次解锁。
 * 走的是原版 ClickType.PICKUP，不需要自定义网络包。</p>
 */
public class CrateMenu extends AbstractStorageMenu {
    private static final int START_X = 8;
    private static final int START_Y = 18;

    public CrateMenu(int containerId, Inventory playerInventory, CrateBlockEntity crate) {
        super(MiStorageMenus.CRATE.get(), containerId, playerInventory, crate);
        int rows = (crate.getContainerSize() + 8) / 9;
        // 面板只画 min(总行数, 6) 行，多余行由界面滚动查看：玩家背包固定在可见区下方
        int visibleRows = Math.min(rows, MAX_VISIBLE_ROWS);
        addStorageSlots(crate, crate.getContainerSize(), START_X, START_Y);
        addPlayerInventory(START_X, START_Y + visibleRows * 18 + 14);
    }

    public CrateMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buf) {
        this(containerId, playerInventory, resolve(playerInventory.player, buf));
    }

    private static CrateBlockEntity resolve(Player player, FriendlyByteBuf buf) {
        var pos = buf.readBlockPos();
        if (player.level().getBlockEntity(pos) instanceof CrateBlockEntity crate) {
            return crate;
        }
        throw new IllegalStateException("工业箱方块实体缺失: " + pos);
    }

    public CrateBlockEntity crate() {
        return (CrateBlockEntity) container;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (clickType == ClickType.PICKUP && slotId >= 0 && slotId < storageSlots()
                && getCarried().isEmpty()) {
            CrateBlockEntity crate = crate();
            if (!crate.getItem(slotId).isEmpty() || crate.isLocked(slotId)) {
                crate.toggleLock(slotId);
                return;
            }
        }
        java.util.List<ItemStack> before = captureStorage();
        super.clicked(slotId, button, clickType, player);
        fireStorageDelta(player, before);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        java.util.List<ItemStack> before = captureStorage();
        ItemStack moved = quickMove(player, index, storageSlots());
        fireStorageDelta(player, before);
        return moved;
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }
}