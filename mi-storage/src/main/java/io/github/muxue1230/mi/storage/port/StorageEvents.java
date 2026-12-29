package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 存储事件推送工具：按物品单堆上限把数量拆成合法 {@link ItemStack} 再逐条 fire。
 *
 * <p>散料仓 / 堆场 / 大容量整库一次可收发超过 64 件，事件载荷若直接带 20000 这类数量，
 * 监听方一旦序列化就会触发物品数量越界；统一在此拆堆，合计数量守恒。</p>
 */
public final class StorageEvents {
    private StorageEvents() {}

    public static void fire(ServerLevel level, BlockPos pos, StorageEvent.Kind kind, ItemStack stack) {
        if (level == null || pos == null || kind == null || stack == null || stack.isEmpty()
                || MiApi.storage() == null) {
            return;
        }
        int maxStack = Math.max(1, stack.getMaxStackSize());
        int remaining = stack.getCount();
        while (remaining > 0) {
            int chunk = Math.min(maxStack, remaining);
            MiApi.storage().fire(new StorageEvent(kind, level, pos, stack.copyWithCount(chunk)));
            remaining -= chunk;
        }
    }

    public static void fire(ServerLevel level, BlockPos pos, StorageEvent.Kind kind, Item item, long amount) {
        if (level == null || pos == null || kind == null || item == null || amount <= 0L
                || MiApi.storage() == null) {
            return;
        }
        int maxStack = Math.max(1, new ItemStack(item).getMaxStackSize());
        long remaining = amount;
        while (remaining > 0L) {
            int chunk = (int) Math.min(maxStack, remaining);
            MiApi.storage().fire(new StorageEvent(kind, level, pos, new ItemStack(item, chunk)));
            remaining -= chunk;
        }
    }
}
