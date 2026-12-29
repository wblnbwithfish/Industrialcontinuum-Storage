package io.github.muxue1230.mi.storage.neoforge.lanerack;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * 驶入式 / 重力货架的 {@code Capabilities.ItemHandler.BLOCK}：每条巷道一个槽位，
 * 槽位内容是巷道队首库位；入库进第一条有空位的巷道，出库从对应巷道队首取。
 */
public final class LaneRackItemHandler implements IItemHandler {
    private final LaneRackBlockEntity rack;

    public LaneRackItemHandler(LaneRackBlockEntity rack) {
        this.rack = rack;
    }

    @Override
    public int getSlots() {
        return rack.rack().lanes();
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return rack.rack().front(slot);
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (slot < 0 || slot >= getSlots() || stack == null || stack.isEmpty()) {
            return stack;
        }
        return rack.insert(stack, simulate);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (slot < 0 || slot >= getSlots() || amount <= 0) {
            return ItemStack.EMPTY;
        }
        return rack.extractLane(slot, amount, simulate);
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
