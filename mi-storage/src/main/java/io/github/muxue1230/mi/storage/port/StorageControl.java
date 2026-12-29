package io.github.muxue1230.mi.storage.port;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * {@code ControlPoint.readControl} 的通用库存读键：{@code SLOTS / OCCUPIED / FREE / TOTAL / KINDS / COUNT:<item>}。
 *
 * <p>统一整库宿主（{@link StorageHost}）与工业箱等原版容器共用同一口径，
 * 供基础控制器 / PLC 规则按标签读取库存。</p>
 */
public final class StorageControl {
    private StorageControl() {}

    public static double read(StorageHost host, String key) {
        if (host == null || key == null) {
            return 0.0;
        }
        String name = key.toUpperCase(Locale.ROOT);
        switch (name) {
            case "SLOTS":
                return host.slots();
            case "OCCUPIED":
                return host.occupied();
            case "FREE":
                return host.free();
            case "TOTAL":
                return host.totalCount();
            case "KINDS":
                return host.kinds();
            default:
                break;
        }
        Item item = itemOf(key);
        return item == null ? 0.0 : host.countItem(item);
    }

    public static double readContainer(Container container, String key) {
        if (container == null || key == null) {
            return 0.0;
        }
        String name = key.toUpperCase(Locale.ROOT);
        if ("SLOTS".equals(name)) {
            return container.getContainerSize();
        }
        int occupied = 0;
        long total = 0L;
        Set<Item> kinds = new HashSet<>();
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            occupied++;
            total += stack.getCount();
            kinds.add(stack.getItem());
        }
        switch (name) {
            case "OCCUPIED":
                return occupied;
            case "FREE":
                return Math.max(0, container.getContainerSize() - occupied);
            case "TOTAL":
                return total;
            case "KINDS":
                return kinds.size();
            default:
                break;
        }
        Item item = itemOf(key);
        if (item == null) {
            return 0.0;
        }
        long count = 0L;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (!stack.isEmpty() && stack.is(item)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static Item itemOf(String key) {
        if (key == null || !key.regionMatches(true, 0, "COUNT:", 0, 6)) {
            return null;
        }
        String rawId = key.substring(6).toLowerCase(Locale.ROOT);
        ResourceLocation id = ResourceLocation.tryParse(rawId);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            return null;
        }
        return BuiltInRegistries.ITEM.get(id);
    }
}
