package io.github.muxue1230.mi.storage.neoforge.pallet;

import io.github.muxue1230.mi.api.port.ItemEndpoint;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.function.Supplier;

/**
 * 单托盘单元设施的 {@code Capabilities.ItemHandler.BLOCK} 适配（称重台 / 扫描门）：
 * 只收 / 只出带 {@code pallet_id} 的整托，槽位 1。
 */
public final class PalletUnitItemHandler implements IItemHandler {
    private final ItemEndpoint endpoint;
    private final Supplier<ItemStack> unit;

    public PalletUnitItemHandler(ItemEndpoint endpoint, Supplier<ItemStack> unit) {
        this.endpoint = endpoint;
        this.unit = unit;
    }

    @Override public int getSlots() { return 1; }

    @Override public ItemStack getStackInSlot(int slot) {
        ItemStack stack = unit.get();
        return stack == null ? ItemStack.EMPTY : stack;
    }

    @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        return endpoint.insert(stack, simulate);
    }

    @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
        return endpoint.extract(s -> true, amount, simulate);
    }

    @Override public int getSlotLimit(int slot) { return 1; }

    @Override public boolean isItemValid(int slot, ItemStack stack) {
        return PalletItem.palletId(stack) != null;
    }
}
