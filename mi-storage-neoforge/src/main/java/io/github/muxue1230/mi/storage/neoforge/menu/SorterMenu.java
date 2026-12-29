package io.github.muxue1230.mi.storage.neoforge.menu;

import io.github.muxue1230.mi.storage.neoforge.MiStorageMenus;
import io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 分拣器规则界面（S1-2b）：只承载三面规则的编辑，不搬物品。
 *
 * <p>玩家背包槽照常放进来（界面不至于空空的），但没有任何容器槽。
 * 规则的真正改动走 {@code SetSorterRulePayload} → 服务端 {@code SorterRuleHandler}。</p>
 */
public class SorterMenu extends AbstractContainerMenu {
    private final BlockPos pos;
    @Nullable
    private final SorterBlockEntity sorter;

    public SorterMenu(int containerId, Inventory playerInventory, BlockPos pos) {
        super(MiStorageMenus.SORTER.get(), containerId);
        this.pos = pos;
        this.sorter = playerInventory.player.level().getBlockEntity(pos) instanceof SorterBlockEntity s
                ? s : null;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, 142));
        }
    }

    public SorterMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buf) {
        this(containerId, playerInventory, buf.readBlockPos());
    }

    public BlockPos pos() {
        return pos;
    }

    @Nullable
    public SorterBlockEntity sorter() {
        return sorter;
    }

    /** 当前规则文本（客户端读显示用；服务端是权威）。 */
    public String rule(int face) {
        return sorter == null ? "" : sorter.rule(face);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return sorter != null && net.minecraft.world.Container.stillValidBlockEntity(sorter, player);
    }
}
