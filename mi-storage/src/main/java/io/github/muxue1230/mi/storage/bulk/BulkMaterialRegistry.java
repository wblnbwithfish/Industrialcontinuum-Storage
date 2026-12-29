package io.github.muxue1230.mi.storage.bulk;

import net.minecraft.world.item.Item;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 散料注册表：物品 → {@link BulkMaterial}。
 *
 * <p>纯静态表，不依赖世界、不存档；注册在模组初始化时做（或由测试直接塞）。
 * 没注册的物品视为「不是散料」——调用方拿到 null 就该按普通物品处理。</p>
 */
public final class BulkMaterialRegistry {
    private static final Map<Item, BulkMaterial> BY_ITEM = new LinkedHashMap<>();

    private BulkMaterialRegistry() {}

    /** 注册一种散料；同一物品重复注册时后者覆盖前者。 */
    public static void register(BulkMaterial material) {
        if (material == null) {
            return;
        }
        BY_ITEM.put(material.item(), material);
    }

    public static BulkMaterial get(Item item) {
        return item == null ? null : BY_ITEM.get(item);
    }

    public static boolean isBulk(Item item) {
        return get(item) != null;
    }

    public static Collection<BulkMaterial> all() {
        return Collections.unmodifiableCollection(BY_ITEM.values());
    }

    public static int size() {
        return BY_ITEM.size();
    }

    /** 测试用：清空注册表。 */
    public static void clear() {
        BY_ITEM.clear();
    }
}
