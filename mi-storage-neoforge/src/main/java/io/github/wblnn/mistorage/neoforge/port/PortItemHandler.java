package io.github.wblnn.mistorage.neoforge.port;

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
        return port.extract(itemStack -> true, amount, simulate);
    }

    @Override
    public int getSlotLimit(int slot) {
        return io.github.wblnn.mistorage.neoforge.MiStorageConfig.portsItemsPerTick();
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        // 手上没绑定就没法收
        return port.bound();
    }
}
