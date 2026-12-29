package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.api.inventory.InventoryHandle;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/**
 * 写侧句柄装饰器（S2b）：非模拟的入库/出库成功后向 {@link StorageApi#fire(StorageEvent)}
 * 推送 {@code STORE} / {@code RETRIEVE} 事件，供 PLC / 监听方响应。
 */
public final class EventFiringHandle implements InventoryHandle {
    private final ServerLevel level;
    private final BlockPos pos;
    private final InventoryHandle delegate;

    public EventFiringHandle(ServerLevel level, BlockPos pos, InventoryHandle delegate) {
        if (level == null || pos == null || delegate == null) {
            throw new IllegalArgumentException("level/pos/delegate 不能为 null");
        }
        this.level = level;
        this.pos = pos;
        this.delegate = delegate;
    }

    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        int before = stack.getCount();
        ItemStack leftover = delegate.insert(stack, simulate);
        int left = leftover == null ? 0 : leftover.getCount();
        int inserted = before - left;
        if (!simulate && inserted > 0) {
            fire(StorageEvent.Kind.STORE, stack.copyWithCount(inserted));
        }
        return leftover;
    }

    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int max, boolean simulate) {
        ItemStack out = delegate.extract(filter, max, simulate);
        if (!simulate && out != null && !out.isEmpty()) {
            fire(StorageEvent.Kind.RETRIEVE, out.copy());
        }
        return out;
    }

    private void fire(StorageEvent.Kind kind, ItemStack stack) {
        StorageEvents.fire(level, pos, kind, stack);
    }
}
