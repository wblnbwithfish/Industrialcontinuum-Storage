package io.github.muxue1230.mi.storage.neoforge.menu;

import io.github.muxue1230.mi.storage.neoforge.MiStorageMenus;
import io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 冷库目标温度界面（S3）：只编辑目标温度（°C），不搬物品。
 *
 * <p>真正的改动走 {@code SetColdRoomTargetPayload} → 服务端 {@code ColdRoomTargetHandler}
 * → {@code writeControl("TARGET_C", …)}。</p>
 */
public class ColdRoomMenu extends AbstractContainerMenu {
    private final BlockPos pos;
    @Nullable
    private final ColdRoomBlockEntity room;

    public ColdRoomMenu(int containerId, Inventory playerInventory, BlockPos pos) {
        super(MiStorageMenus.COLD_ROOM.get(), containerId);
        this.pos = pos;
        this.room = playerInventory.player.level().getBlockEntity(pos) instanceof ColdRoomBlockEntity r
                ? r : null;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, 142));
        }
    }

    public ColdRoomMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buf) {
        this(containerId, playerInventory, buf.readBlockPos());
    }

    public BlockPos pos() {
        return pos;
    }

    @Nullable
    public ColdRoomBlockEntity room() {
        return room;
    }

    /** 当前目标温度（客户端读显示用；服务端是权威）。 */
    public double targetCelsius() {
        return room == null ? 0.0 : room.room().targetCelsius();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return room != null && net.minecraft.world.Container.stillValidBlockEntity(room, player);
    }
}
