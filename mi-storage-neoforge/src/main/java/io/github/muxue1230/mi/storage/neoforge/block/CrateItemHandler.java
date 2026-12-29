package io.github.muxue1230.mi.storage.neoforge.block;

import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.port.StorageEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/**
 * 工业箱的 {@code Capabilities.ItemHandler.BLOCK} 适配器：在容器本身之上按
 * {@link CrateBlockEntity#bucket()} 限速（吞吐复用 {@code ports.itemsPerTick}，与存取口同一口径）。
 *
 * <p>模拟调用不消耗令牌；真实调用只按实际可接收 / 可取出的数量扣令牌。</p>
 */
public final class CrateItemHandler implements IItemHandler {
    private final CrateBlockEntity crate;
    private final IItemHandler delegate;

    public CrateItemHandler(CrateBlockEntity crate) {
        this.crate = crate;
        this.delegate = new InvWrapper(crate);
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
        return delegate.getSlotLimit(slot);
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return delegate.isItemValid(slot, stack);
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (simulate) {
            return delegate.insertItem(slot, stack, true);
        }
        ItemStack dryRun = delegate.insertItem(slot, stack, true);
        int capacity = stack.getCount() - dryRun.getCount();
        if (capacity <= 0) {
            return stack;
        }
        long allowed = crate.bucket().take(capacity, gameTime());
        if (allowed <= 0) {
            return stack;
        }
        int want = (int) Math.min(allowed, capacity);
        ItemStack leftoverFromDelegate = delegate.insertItem(slot, stack.copyWithCount(want), false);
        int accepted = want - leftoverFromDelegate.getCount();
        if (accepted <= 0) {
            return stack;
        }
        fire(StorageEvent.Kind.STORE, stack.copyWithCount(accepted));
        ItemStack leftover = stack.copy();
        leftover.shrink(accepted);
        return leftover;
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (amount <= 0) {
            return ItemStack.EMPTY;
        }
        if (simulate) {
            return delegate.extractItem(slot, amount, true);
        }
        ItemStack dryRun = delegate.extractItem(slot, amount, true);
        int available = dryRun.getCount();
        if (available <= 0) {
            return ItemStack.EMPTY;
        }
        long allowed = crate.bucket().take(available, gameTime());
        if (allowed <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack out = delegate.extractItem(slot, (int) Math.min(allowed, available), false);
        if (!out.isEmpty()) {
            fire(StorageEvent.Kind.RETRIEVE, out);
        }
        return out;
    }

    private long gameTime() {
        return crate.getLevel() == null ? 0L : crate.getLevel().getGameTime();
    }

    /** 能力路径（漏斗/管道）同样推送存储事件，与整库宿主口径一致。 */
    private void fire(StorageEvent.Kind kind, ItemStack stack) {
        if (crate.getLevel() instanceof ServerLevel serverLevel) {
            StorageEvents.fire(serverLevel, crate.getBlockPos(), kind, stack);
        }
    }
}
