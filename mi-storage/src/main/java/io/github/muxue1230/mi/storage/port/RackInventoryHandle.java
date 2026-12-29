package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.api.inventory.InventoryHandle;
import io.github.muxue1230.mi.storage.data.RackStorage;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/**
 * 整库取放的写侧句柄。所有状态变更都落到 {@link RackStorage}，
 * 由它维护「库位索引 / 汇总表 / 托盘登记簿」三者一致。
 *
 * <p>语义要点：</p>
 * <ul>
 *   <li>{@code simulate} 一律不改任何表；</li>
 *   <li>{@link #extract} 取空一托时释放库位并删掉登记簿记录；</li>
 *   <li>{@link #insert} 返回**放不下的余量**（不是放进去的量），Core 据此报 SHORTAGE。</li>
 * </ul>
 */
public final class RackInventoryHandle implements InventoryHandle {
    private final RackStorage storage;

    public RackInventoryHandle(RackStorage storage) {
        if (storage == null) {
            throw new IllegalArgumentException("storage 不能为 null");
        }
        this.storage = storage;
    }

    public RackStorage storage() {
        return storage;
    }

    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int max, boolean simulate) {
        return storage.extract(filter, max, simulate);
    }

    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        return storage.insert(stack, simulate);
    }
}
