package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.storage.TestPalletStore;
import io.github.muxue1230.mi.storage.data.McTestBase;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.RackStorage;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RackInventoryHandle} 契约 + 守恒四路径。
 *
 * <p>守恒口径：任意操作序列后「库位 + 在途」总量恒定。在途 = 被 {@code extract}
 * 取走或 {@code insert} 退回的余量；本类每一段都同时断言总量与余量。</p>
 */
class RackInventoryHandleTest extends McTestBase {

    private static final int PALLET_CAPACITY = 16 * 64;

    private static RackInventoryHandle handle(RackStorage storage) {
        return new RackInventoryHandle(storage);
    }

    @Test
    void extractPartialKeepsThreeTablesConsistent() {
        TestPalletStore store = new TestPalletStore();
        RackStorage rack = new RackStorage(4, store);
        RackInventoryHandle h = handle(rack);

        h.insert(new ItemStack(Items.IRON_INGOT, 100), false);
        assertEquals(100L, rack.totalCount());

        ItemStack taken = h.extract(s -> s.is(Items.IRON_INGOT), 40, false);
        assertEquals(40, taken.getCount(), "应取出 40");
        assertEquals(60L, rack.totalCount(), "库存剩 60");
        assertEquals(60L, rack.summary().count(Items.IRON_INGOT), "汇总表口径应一致");
        assertEquals(1, rack.index().occupied(), "一托还没取空，库位仍占用");
        assertEquals(100, 40 + (int) rack.totalCount(), "守恒：取出量 + 余库 = 原总量");
    }

    @Test
    void extractEmptyingPalletReleasesSlotAndRegistry() {
        TestPalletStore store = new TestPalletStore();
        RackStorage rack = new RackStorage(4, store);
        RackInventoryHandle h = handle(rack);

        h.insert(new ItemStack(Items.IRON_INGOT, 500), false);
        UUID id = rack.index().get(0);
        assertNotNull(id);
        assertTrue(store.contains(id));

        ItemStack all = h.extract(s -> s.is(Items.IRON_INGOT), 1000, false);
        assertEquals(500, all.getCount(), "不足 max 时应全部取出");
        assertEquals(0L, rack.totalCount());
        assertEquals(0, rack.index().occupied(), "取空后库位应释放");
        assertFalse(store.contains(id), "取空的那一托应从登记簿删除");
    }

    @Test
    void simulateChangesNothing() {
        TestPalletStore store = new TestPalletStore();
        RackStorage rack = new RackStorage(4, store);
        RackInventoryHandle h = handle(rack);
        h.insert(new ItemStack(Items.IRON_INGOT, 60), false);

        ItemStack previewOut = h.extract(s -> s.is(Items.IRON_INGOT), 25, true);
        assertEquals(25, previewOut.getCount(), "模拟取出应报告可取出量");
        ItemStack previewIn = h.insert(new ItemStack(Items.IRON_INGOT, 30), true);
        assertTrue(previewIn.isEmpty(), "模拟放入应报告全部可放");

        assertEquals(60L, rack.totalCount(), "simulate 不得改动任何表");
        assertEquals(60L, rack.summary().count(Items.IRON_INGOT));
        assertEquals(1, rack.index().occupied());
        assertEquals(1, store.size(), "simulate 不得新建托盘记录");
    }

    @Test
    void insertTopsUpSameItemThenOpensNewPallet() {
        TestPalletStore store = new TestPalletStore();
        RackStorage rack = new RackStorage(4, store);
        RackInventoryHandle h = handle(rack);

        // 第一托塞满
        h.insert(new ItemStack(Items.IRON_INGOT, PALLET_CAPACITY), false);
        assertEquals(1, rack.index().occupied());

        // 再进 10 个：应先补满不了（已满）→ 开新托
        ItemStack leftover = h.insert(new ItemStack(Items.IRON_INGOT, 10), false);
        assertTrue(leftover.isEmpty(), "有空库位时应能全部放下");
        assertEquals(2, rack.index().occupied(), "应新开一托");
        assertEquals(PALLET_CAPACITY + 10L, rack.totalCount());
        assertEquals(PALLET_CAPACITY + 10L, rack.summary().count(Items.IRON_INGOT));
    }

    @Test
    void insertRollsBackWhenRackFull() {
        TestPalletStore store = new TestPalletStore();
        RackStorage rack = new RackStorage(1, store);
        RackInventoryHandle h = handle(rack);

        h.insert(new ItemStack(Items.IRON_INGOT, PALLET_CAPACITY), false);
        assertEquals(PALLET_CAPACITY, rack.totalCount());

        ItemStack leftover = h.insert(new ItemStack(Items.COPPER_INGOT, 32), false);
        assertEquals(32, leftover.getCount(), "库位满时应原样退回余量（Core 据此报 SHORTAGE）");
        assertEquals(PALLET_CAPACITY, rack.totalCount(), "回滚后总量不变");
        assertEquals(0L, rack.summary().count(Items.COPPER_INGOT), "回滚不得残留汇总项");
        assertEquals(1, store.size(), "回滚不得留下新托盘记录");
    }

    @Test
    void extractAccumulatesAcrossPallets() {
        TestPalletStore store = new TestPalletStore();
        RackStorage rack = new RackStorage(8, store);
        RackInventoryHandle h = handle(rack);

        UUID small = store.create(Items.IRON_INGOT, 4, null);
        rack.insertPallet(store.get(small));
        rack.insertPallet(store.get(store.create(Items.IRON_INGOT, 32, null)));
        assertEquals(36L, rack.totalCount());

        ItemStack out = h.extract(s -> s.is(Items.IRON_INGOT), 20, false);
        assertEquals(20, out.getCount(), "应跨托累计凑满 20（4 + 16），不能只取一托");
        assertEquals(16L, rack.totalCount(), "剩 32 - 16 = 16");
        assertEquals(1, rack.index().occupied(), "第一托取空后应释放库位");
        assertFalse(store.contains(small), "取空的那一托记录应删除");
    }

    @Test
    void conservationAcrossFourPaths() {
        TestPalletStore store = new TestPalletStore();
        RackStorage rack = new RackStorage(8, store);
        RackInventoryHandle h = handle(rack);

        // 路径 1：整托进 —— 守恒基准
        UUID first = store.create(Items.IRON_INGOT, 64, null);
        rack.insertPallet(store.get(first));
        assertEquals(64L, rack.totalCount());

        // 路径 2：物品级追加，余量为 0
        ItemStack leftover = h.insert(new ItemStack(Items.IRON_INGOT, 36), false);
        assertTrue(leftover.isEmpty());
        assertEquals(100L, rack.totalCount(), "64 + 36 = 100");

        // 路径 3：commit 取（模拟 Core 的全有或全无），取出 60
        ItemStack committed = h.extract(s -> s.is(Items.IRON_INGOT), 60, false);
        assertEquals(60, committed.getCount());
        assertEquals(40L, rack.totalCount());
        assertEquals(100, 60 + (int) rack.totalCount(), "守恒：取出 + 余库 = 100");

        // 路径 4：回滚插 —— 塞不下的部分原样退回，总量不变
        RackStorage tight = new RackStorage(1, new TestPalletStore());
        RackInventoryHandle th = handle(tight);
        th.insert(new ItemStack(Items.GOLD_INGOT, PALLET_CAPACITY), false);
        ItemStack rejected = th.insert(new ItemStack(Items.IRON_INGOT, 7), false);
        assertEquals(7, rejected.getCount());
        assertEquals(PALLET_CAPACITY, tight.totalCount(), "回滚路径总量恒定");
        assertEquals(PALLET_CAPACITY, 7 + (int) tight.totalCount() - 7, "退回量不计入库位");
    }
}
