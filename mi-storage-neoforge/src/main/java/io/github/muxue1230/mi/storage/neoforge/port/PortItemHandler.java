package io.github.muxue1230.mi.storage.neoforge.port;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * 存取口的 {@code Capabilities.ItemHandler.BLOCK} 适配器。
 *
 * <p>端口不存东西，所以「槽位」只是个转发口：{@code insertItem} 打到邻接货架，
 * {@code extractItem} 从邻接货架取。未绑定时两者都拒绝。</p>
 */
public final class PortItemHandler implements IItemHandler {
    private final AccessPortBlockEntity port;

    public PortItemHandler(AccessPortBlockEntity port) {
        this.port = port;
    }

    @Override
    public int getSlots() {
        return 1;
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        // 端口无缓冲，永远是空的
        return ItemStack.EMPTY;
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        return port.insert(stack, simulate);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (amount <= 0) {
            return ItemStack.EMPTY;
        }
        int limit = getSlotLimit(slot);
        if (limit <= 0) {
            return ItemStack.EMPTY;
        }
        // 单次取出不超过对外声明的槽位上限（吞吐速率），避免一次拉出整库/多托拼成的超堆 ItemStack
        return port.extract(itemStack -> true, Math.min(amount, limit), simulate);
    }

    @Override
    public int getSlotLimit(int slot) {
        if (port.itemsRateLimit().unlimited()) {
            return Integer.MAX_VALUE;
        }
        long perTick = port.itemsRateLimit().perTick();
        if (perTick <= 0L) {
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, perTick);
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        // 手上没绑定就没法收
        return port.bound();
    }
}
