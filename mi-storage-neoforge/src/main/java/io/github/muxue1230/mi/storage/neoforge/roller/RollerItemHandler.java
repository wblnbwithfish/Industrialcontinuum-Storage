package io.github.muxue1230.mi.storage.neoforge.roller;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/** 辊筒的 {@code Capabilities.ItemHandler.BLOCK}：只收/只出整单元。 */
public final class RollerItemHandler implements IItemHandler {
    private final RollerBlockEntity roller;

    public RollerItemHandler(RollerBlockEntity roller) {
        this.roller = roller;
    }

    @Override public int getSlots() { return 1; }
    @Override public ItemStack getStackInSlot(int slot) {
        ItemStack unit = roller.unit();
        return unit == null ? ItemStack.EMPTY : unit;
    }
    @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        return roller.insert(stack, simulate);
    }
    @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
        return roller.extract(s -> true, amount, simulate);
    }
    @Override public int getSlotLimit(int slot) { return 1; }
    @Override public boolean isItemValid(int slot, ItemStack stack) {
        return io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem.palletId(stack) != null;
    }
}
