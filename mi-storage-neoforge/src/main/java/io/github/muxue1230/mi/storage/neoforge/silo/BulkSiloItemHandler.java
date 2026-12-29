package io.github.muxue1230.mi.storage.neoforge.silo;

import io.github.muxue1230.mi.storage.bulk.BulkMaterialRegistry;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * 大型筒仓的 {@code Capabilities.ItemHandler.BLOCK}：顶进底出，只收散料。
 *
 * <p>显式侧面时只允许从 {@link Direction#UP} 进料、从 {@link Direction#DOWN} 出料；
 * {@code side == null}（无方向查询）不做方向限制。</p>
 */
public final class BulkSiloItemHandler implements IItemHandler {
    private final BulkSiloBlockEntity silo;
    @Nullable
    private final Direction side;

    public BulkSiloItemHandler(BulkSiloBlockEntity silo, @Nullable Direction side) {
        this.silo = silo;
        this.side = side;
    }

    @Override
    public int getSlots() {
        return 1;
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        if (slot != 0 || silo.storedItem() == null || silo.items() <= 0) {
            return ItemStack.EMPTY;
        }
        int maxStack = Math.max(1, new ItemStack(silo.storedItem()).getMaxStackSize());
        return new ItemStack(silo.storedItem(), (int) Math.min(maxStack, silo.items()));
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (slot != 0) {
            return stack;
        }
        if (side != null && side != Direction.UP) {
            return stack;
        }
        return silo.insert(stack, simulate);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (slot != 0) {
            return ItemStack.EMPTY;
        }
        if (side != null && side != Direction.DOWN) {
            return ItemStack.EMPTY;
        }
        if (amount <= 0) {
            return ItemStack.EMPTY;
        }
        // 单次返回不超过槽位上限（64）且不超过物品单堆上限，避免把整仓散料塞进一个 ItemStack
        return silo.extract(s -> true, Math.min(amount, slotLimit()), simulate);
    }

    private int slotLimit() {
        if (silo.storedItem() == null) {
            return getSlotLimit(0);
        }
        return Math.min(getSlotLimit(0), Math.max(1, new ItemStack(silo.storedItem()).getMaxStackSize()));
    }

    @Override
    public int getSlotLimit(int slot) {
        return 64;
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return BulkMaterialRegistry.isBulk(stack.getItem());
    }
}
