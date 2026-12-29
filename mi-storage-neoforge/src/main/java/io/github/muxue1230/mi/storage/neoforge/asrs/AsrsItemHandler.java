package io.github.muxue1230.mi.storage.neoforge.asrs;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * 立体仓库的 {@code Capabilities.ItemHandler.BLOCK}：每条巷道一个接口槽位，
 * 入库/出库交由堆垛机调度（槽位号仅表示巷道接口，不直接对应具体库位）。
 */
public final class AsrsItemHandler implements IItemHandler {
    private final AsrsBlockEntity holder;

    public AsrsItemHandler(AsrsBlockEntity holder) {
        this.holder = holder;
    }

    @Override
    public int getSlots() {
        return holder.asrs().lanes();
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
        return holder.extract(s -> true, amount, simulate);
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
