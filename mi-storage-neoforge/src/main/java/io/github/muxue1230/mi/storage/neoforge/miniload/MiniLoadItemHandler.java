package io.github.muxue1230.mi.storage.neoforge.miniload;

import io.github.muxue1230.mi.storage.logic.MiniLoad;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * 料箱穿梭库的 {@code Capabilities.ItemHandler.BLOCK}：每条巷道一个接口槽位，
 * 入库/出库交由穿梭车 + 提升机调度（槽位号仅表示巷道接口，不直接对应具体料箱）。
 */
public final class MiniLoadItemHandler implements IItemHandler {
    private final MiniLoadBlockEntity holder;

    public MiniLoadItemHandler(MiniLoadBlockEntity holder) {
        this.holder = holder;
    }

    @Override
    public int getSlots() {
        return holder.miniload().aisles();
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (slot < 0 || slot >= getSlots() || stack == null || stack.isEmpty()) {
            return stack;
        }
        return holder.insert(stack, simulate);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (slot < 0 || slot >= getSlots() || amount <= 0) {
            return ItemStack.EMPTY;
        }
        // 单次返回不超过槽位上限（64）且不超过物品单堆上限，避免跨料箱拼出超堆 ItemStack
        return holder.extract(s -> true, Math.min(amount, slotLimit()), simulate);
    }

    private int slotLimit() {
        MiniLoad load = holder.miniload();
        Item item = load.firstStoredItem();
        if (item == null) {
            return getSlotLimit(0);
        }
        return Math.min(getSlotLimit(0), Math.max(1, new ItemStack(item).getMaxStackSize()));
    }

    @Override
    public int getSlotLimit(int slot) {
        return 64;
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return slot >= 0 && slot < getSlots() && stack != null && !stack.isEmpty();
    }
}
