package io.github.muxue1230.mi.storage.neoforge.menu;

import io.github.muxue1230.mi.storage.neoforge.MiStorageMenus;
import io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 扫描门过滤界面（S1-3b）：只承载过滤规则的编辑，不搬物品。
 *
 * <p>玩家背包槽照常放进来，但没有任何容器槽。规则的真正改动走
 * {@code SetScanFilterPayload} → 服务端 {@code ScanGateRuleHandler}。</p>
 */
public class ScanGateMenu extends AbstractContainerMenu {
    private final BlockPos pos;
    @Nullable
    private final ScanGateBlockEntity gate;

    public ScanGateMenu(int containerId, Inventory playerInventory, BlockPos pos) {
        super(MiStorageMenus.SCAN_GATE.get(), containerId);
        this.pos = pos;
        this.gate = playerInventory.player.level().getBlockEntity(pos) instanceof ScanGateBlockEntity g
                ? g : null;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, 142));
        }
    }

    public ScanGateMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buf) {
        this(containerId, playerInventory, buf.readBlockPos());
    }

    public BlockPos pos() {
        return pos;
    }

    @Nullable
    public ScanGateBlockEntity gate() {
        return gate;
    }

    /** 当前过滤规则文本（客户端读显示用；服务端是权威）。 */
    public String filter() {
        return gate == null ? "" : gate.filter();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return gate != null && net.minecraft.world.Container.stillValidBlockEntity(gate, player);
    }
}
