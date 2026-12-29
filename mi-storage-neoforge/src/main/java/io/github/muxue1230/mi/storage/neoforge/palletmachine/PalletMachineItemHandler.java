package io.github.muxue1230.mi.storage.neoforge.palletmachine;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/**
 * 码垛机 / 拆垛机的 {@code Capabilities.ItemHandler.BLOCK} 适配：在 {@link InvWrapper} 之上
 * 把托盘槽（{@link PalletMachineBlockEntity#PALLET_SLOT}）的单格上限收到 1。
 *
 * <p>托盘物品本身默认 64 堆叠（空托可堆叠），若不限 1，外部物流一次塞入多个同 UUID 整托时
 * {@code setItem} 会静默截断到 1 而能力层却按全部插入返回，导致多出的托盘凭空消失。</p>
 */
public final class PalletMachineItemHandler implements IItemHandler {
    private final PalletMachineBlockEntity machine;
    private final IItemHandler delegate;

    public PalletMachineItemHandler(PalletMachineBlockEntity machine) {
        this.machine = machine;
        this.delegate = new InvWrapper(machine);
    }

    @Override
    public int getSlots() {
        return delegate.getSlots();
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return delegate.getStackInSlot(slot);
    }

    @Override
    public int getSlotLimit(int slot) {
        if (slot == PalletMachineBlockEntity.PALLET_SLOT) {
            return 1;
        }
        return delegate.getSlotLimit(slot);
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return slot >= 0 && slot < getSlots() && delegate.isItemValid(slot, stack);
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || slot < 0 || slot >= getSlots() || !delegate.isItemValid(slot, stack)) {
            return stack;
        }
        ItemStack existing = machine.getItem(slot);
        int limit = Math.min(getSlotLimit(slot), stack.getMaxStackSize());
        if (!existing.isEmpty()) {
            if (!ItemStack.isSameItemSameComponents(existing, stack)) {
                return stack;
            }
            limit -= existing.getCount();
        }
        if (limit <= 0) {
            return stack;
        }
        int insert = Math.min(limit, stack.getCount());
        if (!simulate) {
            if (existing.isEmpty()) {
                machine.setItem(slot, stack.copyWithCount(insert));
            } else {
                existing.grow(insert);
                machine.setChanged();
            }
        }
        return insert >= stack.getCount()
                ? ItemStack.EMPTY
                : stack.copyWithCount(stack.getCount() - insert);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        return delegate.extractItem(slot, amount, simulate);
    }
}
