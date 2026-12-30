package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AsrsTest extends McTestBase {
    private static ItemStack stack(net.minecraft.world.item.Item item, int count) {
        return new ItemStack(item, count);
    }

    @Test
    void capacityDependsOnDeepMode() {
        Asrs single = new Asrs(Asrs.Deep.SINGLE);
        assertEquals(1000, single.slots(), "2×20×25 单深 = 1000 库位（规格下限）");
        assertEquals(1, single.deep());
        assertEquals(1000, single.free());
        Asrs dbl = new Asrs(Asrs.Deep.DOUBLE);
        assertEquals(2000, dbl.slots(), "2×20×25 双深 = 2000 库位");
        assertEquals(2, dbl.deep());
        assertTrue(dbl.isDoubleDeep());
    }

    @Test
    void wearAccumulatesPerRealOperationAndReportsRemaining() {
        Asrs asrs = new Asrs(1, 2, 1, 1);
        assertEquals(0L, asrs.wearSteps());
        assertEquals(1.0, asrs.wearRemaining(), 1e-9);
        assertFalse(asrs.wornOut());

        asrs.insert(stack(Items.SAND, 1), false);
        assertEquals(1L, asrs.wearSteps(), "真实入库 +1 磨损");
        asrs.insert(stack(Items.SAND, 1), true);
        assertEquals(1L, asrs.wearSteps(), "模拟不计磨损");
        asrs.extract(s -> true, 1, false);
        assertEquals(2L, asrs.wearSteps(), "真实出库 +1 磨损");
        asrs.extract(s -> true, 1, true);
        assertEquals(2L, asrs.wearSteps(), "模拟出库不计磨损");

        asrs.setWearSteps(Asrs.WEAR_CAPACITY_STEPS - 1);
        assertEquals(1.0 / Asrs.WEAR_CAPACITY_STEPS, asrs.wearRemaining(), 1e-12);
        assertFalse(asrs.wornOut(), "差一次未磨完");
        asrs.insert(stack(Items.GRAVEL, 1), false);
        assertEquals(Asrs.WEAR_CAPACITY_STEPS, asrs.wearSteps());
        assertTrue(asrs.wornOut(), "达到容量即磨完");
        assertEquals(0.0, asrs.wearRemaining(), 1e-9);
        asrs.setWearSteps(-5L);
        assertEquals(0L, asrs.wearSteps(), "负值夹到 0");
    }

    @Test
    void wearSurvivesRestoreAndRelocateCountsAsOperation() {
        Asrs asrs = new Asrs(1, 2, 1, 1);
        asrs.insert(stack(Items.SAND, 1), false); // wear 1
        asrs.relocate(s -> s.is(Items.SAND), 0, 1, 0, 0, false); // wear 2
        assertEquals(2L, asrs.wearSteps(), "移库 +1 磨损");
        List<ItemStack> snap = asrs.snapshot();
        asrs.restore(snap);
        assertEquals(2L, asrs.wearSteps(), "恢复库位不清零磨损（读档保留）");
        assertEquals(0L, asrs.totalSteps(), "步数归零但磨损保留");
    }

    @Test
    void singleDeepInsertPicksNearestEmptyAndRejectsWhenFull() {
        Asrs asrs = new Asrs(1, 3, 2, 1);
        assertTrue(asrs.insert(stack(Items.SAND, 1), false).isEmpty());
        assertEquals(Items.SAND, asrs.slot(0, 0, 0, 0).getItem(), "首次入库放堆垛机初始位 (0,0)");
        assertEquals(0, asrs.craneBay(0));
        assertEquals(0, asrs.craneLevel(0));
        assertEquals(1, asrs.totalSteps(), "移动 0 + 取放 1 步");

        assertTrue(asrs.insert(stack(Items.GRAVEL, 1), false).isEmpty());
        // 从 (0,0) 出发：到 (0,1) 与 (1,0) 距离都为 1；同分按遍历顺序优先 bay 小 → (bay=0, level=1)
        assertEquals(Items.GRAVEL, asrs.slot(0, 0, 1, 0).getItem(), "同分优先 bay 小/层低：bay=0,level=1");
        assertEquals(0, asrs.craneBay(0));
        assertEquals(1, asrs.craneLevel(0));

        Asrs small = new Asrs(1, 1, 1, 1);
        assertTrue(small.insert(stack(Items.DIRT, 1), false).isEmpty());
        ItemStack rejected = small.insert(stack(Items.GOLD_INGOT, 1), false);
        assertEquals(1, rejected.getCount(), "满库拒收");
        assertEquals(0, small.count(s -> s.is(Items.GOLD_INGOT)));
    }

    @Test
    void doubleDeepStoresBackFirstThenFrontAndHandlesRetrieval() {
        Asrs asrs = new Asrs(1, 1, 1, 2);
        assertTrue(asrs.insert(stack(Items.SAND, 1), false).isEmpty());
        assertEquals(Items.SAND, asrs.slot(0, 0, 0, 1).getItem(), "双深入库优先放后排");
        assertTrue(asrs.slot(0, 0, 0, 0).isEmpty());

        assertTrue(asrs.insert(stack(Items.GRAVEL, 1), false).isEmpty());
        assertEquals(Items.GRAVEL, asrs.slot(0, 0, 0, 0).getItem(), "后排占用后放前排");
        assertEquals(2, asrs.occupied());

        // 取后排沙：前排砾石有货 → 双伸位倒库（额外 2 步），前排保持原样
        long stepsBefore = asrs.totalSteps();
        ItemStack out = asrs.extract(s -> s.is(Items.SAND), 1, false);
        assertEquals(Items.SAND, out.getItem(), "取出后排沙");
        assertEquals(1, asrs.occupied());
        assertEquals(Items.GRAVEL, asrs.slot(0, 0, 0, 0).getItem(), "前排砾石倒库后仍在前排");
        assertEquals(stepsBefore + 3, asrs.totalSteps(), "移动 0 + 倒库 2 + 取放 1 = 3 步");
    }

    @Test
    void extractPrefersFrontAndNearestWithFilter() {
        Asrs asrs = new Asrs(2, 2, 1, 1);
        asrs.insert(stack(Items.SAND, 1), false); // (0,0,0)
        asrs.insert(stack(Items.GRAVEL, 1), false); // (1,0,0)? 1,0? bay1
        asrs.insert(stack(Items.DIRT, 1), false);
        // 从当前 (1,0) 取：匹配砾石的库位就在原地 → 0 移动
        long before = asrs.totalSteps();
        ItemStack out = asrs.extract(s -> s.is(Items.GRAVEL), 1, false);
        assertEquals(Items.GRAVEL, out.getItem());
        assertEquals(before + 1, asrs.totalSteps(), "原地取货只计 1 步");

        // 无匹配返回空且不计步
        long after = asrs.totalSteps();
        assertTrue(asrs.extract(s -> s.is(Items.GOLD_INGOT), 1, false).isEmpty());
        assertEquals(after, asrs.totalSteps());
    }

    @Test
    void partialExtractionLeavesRemainderAndSimulationDoesNotMutate() {
        Asrs asrs = new Asrs(1, 1, 1, 1);
        asrs.insert(stack(Items.IRON_INGOT, 10), false);
        long stepsBefore = asrs.totalSteps();

        ItemStack preview = asrs.extract(s -> s.is(Items.IRON_INGOT), 4, true);
        assertEquals(4, preview.getCount());
        assertEquals(10, asrs.count(s -> true), "模拟不改存量");
        assertEquals(stepsBefore, asrs.totalSteps(), "模拟不计步");

        ItemStack taken = asrs.extract(s -> s.is(Items.IRON_INGOT), 4, false);
        assertEquals(4, taken.getCount());
        assertEquals(6, asrs.slot(0, 0, 0, 0).getCount(), "剩 6 个铁");
        ItemStack rest = asrs.extract(s -> s.is(Items.IRON_INGOT), 100, false);
        assertEquals(6, rest.getCount());
        assertTrue(asrs.isEmpty());
    }

    @Test
    void snapshotRestoreRoundTripsAndClearsCraneState() {
        Asrs asrs = new Asrs(2, 2, 2, 2);
        asrs.insert(stack(Items.SAND, 5), false);
        asrs.insert(stack(Items.GRAVEL, 3), false);
        List<ItemStack> snap = asrs.snapshot();
        assertTrue(asrs.totalSteps() > 0);

        Asrs restored = new Asrs(2, 2, 2, 2);
        restored.restore(snap);
        assertEquals(asrs.occupied(), restored.occupied());
        assertEquals(5, restored.count(s -> s.is(Items.SAND)));
        assertEquals(3, restored.count(s -> s.is(Items.GRAVEL)));
        assertEquals(0, restored.totalSteps(), "恢复后步数归零");
        assertEquals(0, restored.craneBay(0));
        assertEquals(0, restored.craneLevel(0));

        restored.clear();
        assertTrue(restored.isEmpty());
    }

    @Test
    void invalidDimensionsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Asrs(0, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Asrs(1, 0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Asrs(1, 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new Asrs(1, 1, 1, 3));
        Asrs asrs = new Asrs(1, 1, 1, 1);
        assertTrue(asrs.insert(ItemStack.EMPTY, false).isEmpty());
        assertTrue(asrs.extract(s -> true, 0, false).isEmpty());
    }

    @Test
    void insertSplitsStacksAboveMaxStackSizeAcrossSlots() {
        Asrs asrs = new Asrs(1, 1, 3, 1);
        assertTrue(asrs.insert(stack(Items.IRON_INGOT, 100), false).isEmpty(), "100 铁全部入库");
        assertEquals(2, asrs.occupied(), "按 64 上限拆成 2 库位");
        assertEquals(100L, asrs.totalCount());
        assertEquals(100L, asrs.countItem(Items.IRON_INGOT), "countItem 直接扫描库位");
        assertEquals(0L, asrs.countItem(Items.GOLD_INGOT));
        assertEquals(0L, asrs.countItem(null));
        assertEquals(1, asrs.kinds(), "kinds 直接扫描库位");
        for (ItemStack s : asrs.snapshot()) {
            assertTrue(s.isEmpty() || s.getCount() <= s.getMaxStackSize(), "每库位不超过单堆上限");
        }
        int taken = 0;
        while (taken < 100) {
            ItemStack out = asrs.extract(s -> s.is(Items.IRON_INGOT), 64, false);
            if (out.isEmpty()) {
                break;
            }
            taken += out.getCount();
        }
        assertEquals(100, taken, "分两库位取回 100");
        assertTrue(asrs.isEmpty());

        Asrs small = new Asrs(1, 1, 2, 1);
        assertTrue(small.insert(stack(Items.SAND, 64), false).isEmpty());
        ItemStack leftover = small.insert(stack(Items.SAND, 100), false);
        assertEquals(36, leftover.getCount(), "仅剩 1 库位，只收 64 余 36");
        assertEquals(128L, small.totalCount());
    }

    @Test
    void restoreSplitsStacksAboveMaxStackSizeAcrossSlots() {
        Asrs asrs = new Asrs(1, 1, 3, 1);
        asrs.restore(List.of(stack(Items.IRON_INGOT, 100)));
        assertEquals(2, asrs.occupied(), "读档超堆栈应拆成两库位");
        assertEquals(100L, asrs.totalCount(), "拆分不丢物品");
        for (ItemStack s : asrs.snapshot()) {
            assertTrue(s.isEmpty() || s.getCount() <= s.getMaxStackSize(), "每库位不超过单堆上限");
        }
    }

    @Test
    void wornOutBlocksOperationsUntilRepaired() {
        Asrs asrs = new Asrs(1, 3, 1, 1);
        assertTrue(asrs.insert(stack(Items.SAND, 10), false).isEmpty());
        assertEquals(1L, asrs.wearSteps());
        assertTrue(asrs.repair(), "有磨损时 repair 返回 true");
        assertEquals(0L, asrs.wearSteps());
        assertFalse(asrs.repair(), "无磨损时 repair 返回 false");

        asrs.setWearSteps(Asrs.WEAR_CAPACITY_STEPS);
        assertTrue(asrs.wornOut());
        assertEquals(0.0, asrs.wearRemaining(), 1e-9);
        long stepsBefore = asrs.totalSteps();
        long wearBefore = asrs.wearSteps();

        assertEquals(5, asrs.insert(stack(Items.GRAVEL, 5), true).getCount(), "磨完模拟入库拒绝");
        assertEquals(5, asrs.insert(stack(Items.GRAVEL, 5), false).getCount(), "磨完真实入库拒绝并原样返还");
        assertTrue(asrs.extract(s -> s.is(Items.SAND), 5, true).isEmpty(), "磨完模拟出库返回空");
        assertTrue(asrs.extract(s -> s.is(Items.SAND), 5, false).isEmpty(), "磨完真实出库返回空");
        assertFalse(asrs.relocate(s -> s.is(Items.SAND), 0, 1, 0, 0, true), "磨完模拟移库拒绝");
        assertFalse(asrs.relocate(s -> s.is(Items.SAND), 0, 1, 0, 0, false), "磨完真实移库拒绝");
        assertEquals(stepsBefore, asrs.totalSteps(), "磨完拒收不增步数");
        assertEquals(wearBefore, asrs.wearSteps(), "磨完拒收不增磨损");
        assertEquals(10, asrs.count(s -> s.is(Items.SAND)), "库存未丢失");
        assertEquals(0, asrs.count(s -> s.is(Items.GRAVEL)));

        assertTrue(asrs.repair(), "磨完后可修复");
        assertFalse(asrs.wornOut());
        assertEquals(0L, asrs.wearSteps());
        assertEquals(1.0, asrs.wearRemaining(), 1e-9);
        assertFalse(asrs.repair(), "重复修复返回 false");

        assertTrue(asrs.insert(stack(Items.GRAVEL, 5), false).isEmpty(), "修复后恢复入库");
        ItemStack extracted = asrs.extract(s -> s.is(Items.SAND), 4, false);
        assertEquals(4, extracted.getCount(), "修复后恢复出库");
        assertEquals(6, asrs.count(s -> s.is(Items.SAND)));
        assertTrue(asrs.relocate(s -> s.is(Items.GRAVEL), 0, 2, 0, 0, false), "修复后恢复移库");
        assertEquals(Items.GRAVEL, asrs.slot(0, 2, 0, 0).getItem());
        assertEquals(3L, asrs.wearSteps(), "修复后入库/出库/移库各计 1 次磨损");
    }

    @Test
    void multiSlotInsertStopsAtWearCapacityWithoutExceedingOrLosingItems() {
        Asrs asrs = new Asrs(1, 1, 3, 1);
        asrs.setWearSteps(Asrs.WEAR_CAPACITY_STEPS - 1);
        assertFalse(asrs.wornOut());

        ItemStack preview = asrs.insert(stack(Items.IRON_INGOT, 100), true);
        assertEquals(36, preview.getCount(), "模拟应按剩余 1 次磨损预算只收 1 槽 64 个");
        assertEquals(Asrs.WEAR_CAPACITY_STEPS - 1, asrs.wearSteps(), "模拟不改变磨损");
        assertEquals(0L, asrs.totalCount(), "模拟不改变库存");

        ItemStack leftover = asrs.insert(stack(Items.IRON_INGOT, 100), false);
        assertEquals(36, leftover.getCount(), "剩余 1 次磨损只放 64 个，余 36 个守恒返还");
        assertEquals(64L, asrs.totalCount());
        assertEquals(1, asrs.occupied());
        assertEquals(Asrs.WEAR_CAPACITY_STEPS, asrs.wearSteps(), "磨损精确停在容量上限");
        assertTrue(asrs.wornOut());

        ItemStack rejected = asrs.insert(leftover, false);
        assertEquals(36, rejected.getCount(), "磨完后余量不再接收");
        assertEquals(Asrs.WEAR_CAPACITY_STEPS, asrs.wearSteps());
    }
}
