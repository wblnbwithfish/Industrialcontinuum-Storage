package io.github.muxue1230.mi.storage.neoforge.yard;

import io.github.muxue1230.mi.storage.bulk.BulkMaterialRegistry;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * 堆场标桩的 {@code Capabilities.ItemHandler.BLOCK}：顶面倒料、侧面铲出。
 *
 * <p>显式侧面时：只允许从 {@link Direction#UP} 进料、从水平侧面出料（顶/底不出料）；
 * {@code side == null} 不做方向限制。两根标桩暴露的是同一份堆场存量。</p>
 */
public final class YardItemHandler implements IItemHandler {
    private final YardStakeBlockEntity stake;
    @Nullable
    private final Direction side;

    public YardItemHandler(YardStakeBlockEntity stake, @Nullable Direction side) {
        this.stake = stake;
        this.side = side;
    }

    @Override
    public int getSlots() {
        return 1;
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        if (slot != 0 || stake.storedItem() == null || stake.items() <= 0) {
            return ItemStack.EMPTY;
        }
        int maxStack = Math.max(1, new ItemStack(stake.storedItem()).getMaxStackSize());
        return new ItemStack(stake.storedItem(), (int) Math.min(maxStack, stake.items()));
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (slot != 0) {
            return stack;
        }
        if (side != null && side != Direction.UP) {
            return stack;
        }
        return stake.insert(stack, simulate);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (slot != 0) {
            return ItemStack.EMPTY;
        }
        if (side != null && (side == Direction.UP || side == Direction.DOWN)) {
            return ItemStack.EMPTY;
        }
        if (amount <= 0) {
            return ItemStack.EMPTY;
        }
        // 单次返回不超过槽位上限（64）且不超过物品单堆上限，避免把整场散料塞进一个 ItemStack
        return stake.extract(s -> true, Math.min(amount, slotLimit()), simulate);
    }

    private int slotLimit() {
        if (stake.storedItem() == null) {
            return getSlotLimit(0);
        }
        return Math.min(getSlotLimit(0), Math.max(1, new ItemStack(stake.storedItem()).getMaxStackSize()));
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
