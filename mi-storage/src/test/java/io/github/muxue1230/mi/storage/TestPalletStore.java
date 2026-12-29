package io.github.muxue1230.mi.storage;

import io.github.muxue1230.mi.storage.data.Batch;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.RackStorage;
import net.minecraft.world.item.Item;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 内存版托盘登记簿，供纯逻辑单测使用。
 *
 * <p>生产路径上 {@link RackStorage.PalletStore} 的唯一实现是
 * {@code data.PalletRegistry}（per-level SavedData）；这个类只出现在测试源集里，
 * 不参与打包。</p>
 */
public final class TestPalletStore implements RackStorage.PalletStore {
    private final Map<UUID, PalletRecord> map = new LinkedHashMap<>();
    private long serial = 1L;

    @Override
    public PalletRecord get(UUID id) {
        return map.get(id);
    }

    @Override
    public void update(UUID id, PalletRecord record) {
        map.put(id, record);
    }

    @Override
    public void remove(UUID id) {
        map.remove(id);
    }

    @Override
    public UUID create(Item item, int count, Batch batch) {
        UUID id = UUID.randomUUID();
        map.put(id, new PalletRecord(id, item, count, "", batch));
        serial++;
        return id;
    }

    public int size() {
        return map.size();
    }

    public boolean contains(UUID id) {
        return map.containsKey(id);
    }
}
