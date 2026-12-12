package io.github.wblnn.mistorage.data;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RackStorageTest extends McTestBase {

    /** 内存版登记簿，供纯逻辑测试使用。 */
    private static final class FakeStore implements RackStorage.PalletStore {
        final Map<UUID, PalletRecord> map = new HashMap<>();

        @Override public PalletRecord get(UUID id) { return map.get(id); }
        @Override public void update(UUID id, PalletRecord record) { map.put(id, record); }
        @Override public void remove(UUID id) { map.remove(id); }

        @Override
        public UUID create(Item item, int count, Batch batch) {
            UUID id = UUID.randomUUID();
            map.put(id, new PalletRecord(id, item, count, "",
                    new Batch(map.size() + 1L, ResourceLocation.parse("minecraft:overworld"), 0L,
                            io.github.muxue1230.mi.api.material.PurityGrade.INDUSTRIAL)));
            return id;
        }
    }

    private static PalletRecord pallet(FakeStore store, Item item, int count) {
        UUID id = store.create(item, count, null);
        return store.get(id);
    }

    @Test
    void palletsFillSequentiallyAndReuseFreedSlot() {
        FakeStore store = new FakeStore();
        RackStorage rack = new RackStorage(4, store);

        int a = rack.insertPallet(pallet(store, Items.IRON_INGOT, 64));
        int b = rack.insertPallet(pallet(store, Items.COPPER_INGOT, 32));
        int c = rack.insertPallet(pallet(store, Items.GOLD_INGOT, 16));
        assertEquals(0, a);
        assertEquals(1, b);
        assertEquals(2, c);
        assertEquals(3, rack.index().occupied());

        assertNotNull(rack.extractPallet(1));
        assertNull(rack.index().get(1));
        assertEquals(2, rack.index().occupied());

        int reused = rack.insertPallet(pallet(store, Items.GOLD_INGOT, 8));
        assertEquals(1, reused, "顺序填充应复用第一个空位");
        assertEquals(88L, rack.totalCount(), "取出整托后剩余 64+8+16");
    }

    @Test
    void itemLevelInsertAndExtractKeepThreeTablesConsistent() {
        FakeStore store = new FakeStore();
        RackStorage rack = new RackStorage(8, store);

        ItemStack leftover = rack.insert(new ItemStack(Items.IRON_INGOT, 100), false);
        assertTrue(leftover.isEmpty(), "8 库位足够放下 100 个");
        assertEquals(100L, rack.totalCount());
        assertEquals(100L, rack.summary().count(Items.IRON_INGOT));

        ItemStack taken = rack.extract(s -> s.is(Items.IRON_INGOT), 40, false);
        assertEquals(40, taken.getCount());
        assertEquals(60L, rack.totalCount());
        assertEquals(60L, rack.summary().count(Items.IRON_INGOT));

        ItemStack all = rack.extract(s -> s.is(Items.IRON_INGOT), 1000, false);
        assertEquals(60, all.getCount());
        assertEquals(0L, rack.totalCount());
        assertEquals(0L, rack.summary().count(Items.IRON_INGOT));
        assertEquals(0, rack.index().occupied(), "取空后库位应释放");
    }

    @Test
    void simulateDoesNotMutate() {
        FakeStore store = new FakeStore();
        RackStorage rack = new RackStorage(4, store);
        rack.insert(new ItemStack(Items.IRON_INGOT, 50), false);

        ItemStack preview = rack.extract(s -> s.is(Items.IRON_INGOT), 30, true);
        assertEquals(30, preview.getCount());
        assertEquals(50L, rack.totalCount(), "simulate 不应改变库存");
        assertEquals(1, rack.index().occupied());
    }

    @Test
    void saveAndLoadRebuildSummary() {
        FakeStore store = new FakeStore();
        RackStorage rack = new RackStorage(4, store);
        rack.insert(new ItemStack(Items.IRON_INGOT, 70), false);
        rack.insert(new ItemStack(Items.COPPER_INGOT, 20), false);

        var tag = rack.save();
        RackStorage restored = new RackStorage(4, store);
        restored.load(tag);

        assertEquals(2, restored.index().occupied());
        assertEquals(70L, restored.summary().count(Items.IRON_INGOT));
        assertEquals(20L, restored.summary().count(Items.COPPER_INGOT));
        assertEquals(rack.totalCount(), restored.totalCount());
    }
}