package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.api.inventory.InventoryHandle;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/**
 * 原版 {@link Container} 的写侧适配（S2b）：让 PLC 写指令能直接操作箱子/工业箱等普通容器。
 *
 * <p>语义与 {@link RackInventoryHandle} 一致：{@code insert} 返回放不下的余量，
 * {@code extract} 返回取出的副本，{@code simulate} 不改容器。</p>
 */
public final class ContainerInventoryHandle implements InventoryHandle {
    private final Container container;

    public ContainerInventoryHandle(Container container) {
        if (container == null) {
            throw new IllegalArgumentException("container 不能为 null");
        }
        this.container = container;
    }

    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack remaining = stack.copy();
        int size = container.getContainerSize();
        // 第一轮先并入同类未满堆，第二轮再占空槽
        for (int pass = 0; pass < 2 && !remaining.isEmpty(); pass++) {
            for (int slot = 0; slot < size && !remaining.isEmpty(); slot++) {
                if (!container.canPlaceItem(slot, remaining)) {
                    continue;
                }
                ItemStack existing = container.getItem(slot);
                if (pass == 0) {
                    if (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, remaining)) {
                        continue;
                    }
                    int limit = Math.min(container.getMaxStackSize(), existing.getMaxStackSize());
                    int space = limit - existing.getCount();
                    if (space <= 0) {
                        continue;
                    }
                    int move = Math.min(space, remaining.getCount());
                    if (!simulate) {
                        ItemStack grown = existing.copyWithCount(existing.getCount() + move);
                        container.setItem(slot, grown);
                    }
                    remaining.shrink(move);
                } else {
                    if (!existing.isEmpty()) {
                        continue;
                    }
                    int limit = Math.min(container.getMaxStackSize(),
                            Math.max(1, remaining.getMaxStackSize()));
                    int move = Math.min(limit, remaining.getCount());
                    if (move <= 0) {
                        continue;
                    }
                    if (!simulate) {
                        container.setItem(slot, remaining.copyWithCount(move));
                    }
                    remaining.shrink(move);
                }
            }
        }
        if (!simulate && remaining.getCount() != stack.getCount()) {
            container.setChanged();
        }
        return remaining.isEmpty() ? ItemStack.EMPTY : remaining;
    }

    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int max, boolean simulate) {
        if (max <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack out = ItemStack.EMPTY;
        int remaining = max;
        int size = container.getContainerSize();
        for (int slot = 0; slot < size && remaining > 0; slot++) {
            ItemStack existing = container.getItem(slot);
            if (existing.isEmpty()) {
                continue;
            }
            if (filter != null && !filter.test(existing.copy())) {
                continue;
            }
            if (!out.isEmpty() && !ItemStack.isSameItemSameComponents(out, existing)) {
                continue;
            }
            int take = Math.min(remaining, existing.getCount());
            if (out.isEmpty()) {
                out = existing.copyWithCount(take);
            } else {
                out.grow(take);
            }
            if (!simulate) {
                container.setItem(slot, existing.copyWithCount(existing.getCount() - take));
            }
            remaining -= take;
        }
        if (!simulate && !out.isEmpty()) {
            container.setChanged();
        }
        return out;
    }
}
