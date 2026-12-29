package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MiniLoadTest extends McTestBase {
    private static ItemStack stack(Item item, int count) {
        return new ItemStack(item, count);
    }

    @Test
    void defaultDimensionsAndBinCapacity() {
        MiniLoad ml = new MiniLoad();
        assertEquals(2, ml.aisles());
        assertEquals(20, ml.bays());
        assertEquals(15, ml.levels());
        assertEquals(16, ml.binCapacity());
        assertEquals(600, ml.slots(), "2×20×15 = 600 只料箱（规格 500–5000 范围内）");
        assertEquals(600, ml.free());
        assertTrue(ml.isEmpty());
    }

    @Test
    void insertSplitsAcrossBinsUpToCapacity() {
        MiniLoad ml = new MiniLoad(1, 3, 2, 16);
        assertTrue(ml.insert(stack(Items.SAND, 20), false).isEmpty(), "20 件沙拆成 16 + 4");
        assertEquals(2, ml.occupied());
        assertEquals(16, ml.bin(0, 0, 0).getCount(), "第一箱 16");
        assertEquals(4, ml.bin(0, 0, 1).getCount(), "第二箱 4（同分优先列小/层低）");
        assertEquals(20, ml.count(s -> s.is(Items.SAND)));
        assertEquals(3, ml.totalSteps(), "第一箱 0+1 步，第二箱 1+1 步");
        assertEquals(0, ml.shuttleBay(0));
        assertEquals(1, ml.liftLevel(0), "提升机停在第二箱层 1");

        // 再入 20 件同物品：先补满第二箱 12，再开第三箱 8
        assertTrue(ml.insert(stack(Items.SAND, 20), false).isEmpty());
        assertEquals(16, ml.bin(0, 0, 1).getCount(), "补满第二箱");
        assertEquals(8, ml.bin(0, 1, 1).getCount(), "第三箱 8（提升机在层 1，bay1/层1 距离 1 最近）");
        assertEquals(3, ml.occupied());
        assertEquals(40, ml.count(s -> s.is(Items.SAND)));
    }

    @Test
    void differentItemUsesEmptyBinAndDoesNotMix() {
        MiniLoad ml = new MiniLoad(1, 2, 1, 16);
        ml.insert(stack(Items.SAND, 10), false);
        ml.insert(stack(Items.GRAVEL, 5), false);
        assertEquals(2, ml.occupied());
        assertEquals(10, ml.bin(0, 0, 0).getCount(), "沙箱不被砾石混装");
        assertEquals(5, ml.bin(0, 1, 0).getCount(), "砾石进空箱");
        // 再入沙：只能回到沙箱（剩 6 空位），不会进砾石箱
        ml.insert(stack(Items.SAND, 10), false);
        assertEquals(16, ml.bin(0, 0, 0).getCount());
        assertEquals(5, ml.bin(0, 1, 0).getCount(), "砾石箱保持 5");
        assertTrue(ml.bin(0, 1, 0).is(Items.GRAVEL), "砾石箱仍为砾石");
    }

    @Test
    void extractGathersAcrossBinsByNearestFirst() {
        MiniLoad ml = new MiniLoad(1, 3, 2, 16);
        ml.insert(stack(Items.SAND, 20), false); // 箱(0,0,0)=16，箱(0,0,1)=4，提升机在层1
        long stepsBefore = ml.totalSteps();
        ItemStack out = ml.extract(s -> s.is(Items.SAND), 5, false);
        assertEquals(5, out.getCount(), "跨箱拼满 5 件");
        assertTrue(ml.bin(0, 0, 1).isEmpty(), "最近箱(层1)的 4 件被取空");
        assertEquals(15, ml.bin(0, 0, 0).getCount(), "箱0 再取 1 剩 15");
        assertEquals(1, ml.occupied(), "只剩 1 箱有货");
        assertTrue(ml.totalSteps() > stepsBefore, "出库计步");
    }

    @Test
    void extractPartialAndFilterMismatch() {
        MiniLoad ml = new MiniLoad(1, 1, 1, 16);
        ml.insert(stack(Items.IRON_INGOT, 10), false);
        long before = ml.totalSteps();
        assertTrue(ml.extract(s -> s.is(Items.GOLD_INGOT), 1, false).isEmpty(), "无匹配返回空");
        assertEquals(before, ml.totalSteps(), "无匹配不计步");

        ItemStack part = ml.extract(s -> s.is(Items.IRON_INGOT), 4, false);
        assertEquals(4, part.getCount());
        assertEquals(6, ml.bin(0, 0, 0).getCount(), "部分取出剩 6");
        assertEquals(6, ml.extract(s -> s.is(Items.IRON_INGOT), 100, false).getCount());
        assertTrue(ml.isEmpty());
    }

    @Test
    void simulationDoesNotMutateBinsOrSteps() {
        MiniLoad ml = new MiniLoad(1, 2, 2, 16);
        ml.insert(stack(Items.SAND, 20), false);
        List<ItemStack> before = ml.snapshot();
        long stepsBefore = ml.totalSteps();

        ItemStack preview = ml.extract(s -> s.is(Items.SAND), 5, true);
        assertEquals(5, preview.getCount(), "模拟出库数量正确");
        ItemStack leftover = ml.insert(stack(Items.GRAVEL, 20), true);
        assertTrue(leftover.isEmpty(), "模拟入库有足够空箱");
        assertEquals(stepsBefore, ml.totalSteps(), "模拟不计步");
        assertEquals(ml.occupied(), 2, "模拟不改占用");
        assertEquals(20, ml.count(s -> s.is(Items.SAND)), "模拟不改存量");
        for (int i = 0; i < before.size(); i++) {
            assertEquals(before.get(i).getItem(), ml.bin(0, i / 2, i % 2).getItem());
            assertEquals(before.get(i).getCount(), ml.bin(0, i / 2, i % 2).getCount());
        }
    }

    @Test
    void fullLibraryReturnsLeftover() {
        MiniLoad ml = new MiniLoad(1, 1, 1, 4);
        assertTrue(ml.insert(stack(Items.SAND, 4), false).isEmpty());
        ItemStack leftover = ml.insert(stack(Items.SAND, 3), false);
        assertEquals(3, leftover.getCount(), "满库拒收剩余 3");
        assertEquals(4, ml.count(s -> true));
    }

    @Test
    void snapshotRestoreRoundTripsAndClearsCraneState() {
        MiniLoad ml = new MiniLoad(1, 2, 2, 16);
        ml.insert(stack(Items.SAND, 20), false);
        ml.insert(stack(Items.GRAVEL, 5), false);
        List<ItemStack> snap = ml.snapshot();
        assertTrue(ml.totalSteps() > 0);

        MiniLoad restored = new MiniLoad(1, 2, 2, 16);
        restored.restore(snap);
        assertEquals(ml.occupied(), restored.occupied());
        assertEquals(20, restored.count(s -> s.is(Items.SAND)));
        assertEquals(5, restored.count(s -> s.is(Items.GRAVEL)));
        assertEquals(0, restored.totalSteps(), "恢复后步数归零");
        assertEquals(0, restored.shuttleBay(0));
        assertEquals(0, restored.liftLevel(0));

        restored.clear();
        assertTrue(restored.isEmpty());
    }

    @Test
    void binCapacityIsClampedByItemMaxStack() {
        MiniLoad ml = new MiniLoad(1, 2, 1, 64);
        assertTrue(ml.insert(new ItemStack(Items.ENDER_PEARL, 32), false).isEmpty(), "32 末影珍珠全部入库");
        assertEquals(2, ml.occupied(), "单槽不超过物品堆叠上限 16，拆成两槽");
        assertEquals(16, ml.bin(0, 0, 0).getCount());
        assertEquals(16, ml.bin(0, 1, 0).getCount());
        assertEquals(32L, ml.countItem(Items.ENDER_PEARL), "countItem 直接扫描料箱");
        assertEquals(0L, ml.countItem(Items.IRON_INGOT));
        assertEquals(0L, ml.countItem(null));
        assertEquals(1, ml.kinds());

        MiniLoad restored = new MiniLoad(1, 1, 1, 64);
        restored.restore(List.of(new ItemStack(Items.ENDER_PEARL, 32)));
        assertEquals(16, restored.bin(0, 0, 0).getCount(), "单箱放不下时读档按堆叠上限截断");

        MiniLoad spread = new MiniLoad(1, 2, 1, 64);
        spread.restore(List.of(new ItemStack(Items.ENDER_PEARL, 32)));
        assertEquals(16, spread.bin(0, 0, 0).getCount(), "读档超堆栈应拆到后续空箱");
        assertEquals(16, spread.bin(0, 1, 0).getCount());
        assertEquals(32L, spread.countItem(Items.ENDER_PEARL), "拆分不丢物品");
    }

    @Test
    void invalidArgumentsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new MiniLoad(0, 1, 1, 16));
        assertThrows(IllegalArgumentException.class, () -> new MiniLoad(1, 0, 1, 16));
        assertThrows(IllegalArgumentException.class, () -> new MiniLoad(1, 1, 0, 16));
        assertThrows(IllegalArgumentException.class, () -> new MiniLoad(1, 1, 1, 0));
        MiniLoad ml = new MiniLoad(1, 1, 1, 16);
        assertTrue(ml.insert(ItemStack.EMPTY, false).isEmpty());
        assertTrue(ml.extract(s -> true, 0, false).isEmpty());
    }
}
