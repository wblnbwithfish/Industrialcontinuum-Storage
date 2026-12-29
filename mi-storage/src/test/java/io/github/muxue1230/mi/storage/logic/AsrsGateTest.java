package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * G3 放行证据：2 万库位性能基准、双深移库无死锁、物品守恒。
 */
class AsrsGateTest extends McTestBase {
    @Test
    void twentyThousandLocationsPerformanceBenchmark() {
        // 最大规格：8 巷道 × 40 列 × 32 层 × 双深 2 = 20480 库位
        Asrs asrs = new Asrs(8, 40, 32, 2);
        assertEquals(20480, asrs.slots(), "双深 20480 库位");
        assertEquals(20480, asrs.free());

        long start = System.nanoTime();
        int ops = 300;
        for (int i = 0; i < ops; i++) {
            ItemStack leftover = asrs.insert(new ItemStack(Items.IRON_INGOT, 1), false);
            assertTrue(leftover.isEmpty(), "第 " + i + " 次入库应成功");
        }
        assertEquals(ops, asrs.occupied(), "占用 = 入库次数");
        long insertedCount = asrs.count(s -> s.is(Items.IRON_INGOT));
        assertEquals(ops, insertedCount, "入库守恒");

        for (int i = 0; i < ops; i++) {
            ItemStack out = asrs.extract(s -> s.is(Items.IRON_INGOT), 1, false);
            assertEquals(Items.IRON_INGOT, out.getItem(), "第 " + i + " 次出库应成功");
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;

        assertTrue(asrs.isEmpty(), "全部取出后空库");
        assertEquals(0, asrs.count(s -> true), "空库计数 0");
        assertEquals(0, asrs.occupied());
        assertTrue(elapsedMs < 5000, "20480 库位 600 次存取耗时应 < 5s，实际 " + elapsedMs + " ms");
    }

    @Test
    void doubleDeepRelocationNeverDeadlocksAndConservesItems() {
        // 2×2×2 双深 = 16 库位
        Asrs asrs = new Asrs(2, 2, 2, 2);
        int total = asrs.slots();
        for (int i = 0; i < total; i++) {
            ItemStack item = i % 2 == 0 ? new ItemStack(Items.SAND, 1) : new ItemStack(Items.GRAVEL, 1);
            assertTrue(asrs.insert(item, false).isEmpty(), "第 " + i + " 托入库");
        }
        assertTrue(asrs.free() == 0, "满库");
        assertEquals(8, asrs.count(s -> s.is(Items.SAND)), "沙 8 托");
        assertEquals(8, asrs.count(s -> s.is(Items.GRAVEL)), "砾石 8 托");

        // 反复「取出一托 → 再入库」模拟移库：满库状态下每次都能成功且守恒，无死锁
        for (int round = 0; round < 50; round++) {
            ItemStack taken = asrs.extract(s -> s.is(Items.SAND), 1, false);
            assertEquals(Items.SAND, taken.getItem(), "第 " + round + " 轮取出沙应成功");
            assertEquals(total - 1, asrs.occupied(), "取出后少 1 托");
            ItemStack leftover = asrs.insert(taken, false);
            assertTrue(leftover.isEmpty(), "第 " + round + " 轮重新入库应成功（无死锁）");
            assertEquals(total, asrs.occupied(), "入库后恢复满库");
            assertEquals(8, asrs.count(s -> s.is(Items.SAND)), "沙数量守恒");
            assertEquals(8, asrs.count(s -> s.is(Items.GRAVEL)), "砾石数量守恒");
        }

        // 双深移库：把前排沙移到另一空位；先腾出一个位置再 relocate
        ItemStack out = asrs.extract(s -> s.is(Items.SAND), 1, false);
        assertEquals(Items.SAND, out.getItem());
        assertEquals(total - 1, asrs.occupied());
        int tl = -1, tb = -1, tv = -1, td = -1;
        search:
        for (int lane = 0; lane < asrs.lanes(); lane++) {
            for (int bay = 0; bay < asrs.bays(); bay++) {
                for (int level = 0; level < asrs.levels(); level++) {
                    for (int depth = 0; depth < asrs.deep(); depth++) {
                        if (asrs.slot(lane, bay, level, depth).isEmpty()) {
                            tl = lane;
                            tb = bay;
                            tv = level;
                            td = depth;
                            break search;
                        }
                    }
                }
            }
        }
        assertTrue(tl >= 0, "腾出一托后应有空库位");
        long stepsBefore = asrs.totalSteps();
        boolean moved = asrs.relocate(s -> s.is(Items.GRAVEL), tl, tb, tv, td, false);
        assertTrue(moved, "双深移库成功");
        assertEquals(total - 1, asrs.occupied(), "移库不改变占用数");
        assertEquals(7, asrs.count(s -> s.is(Items.SAND)), "沙 7 托");
        assertEquals(8, asrs.count(s -> s.is(Items.GRAVEL)), "砾石 8 托（移库守恒）");
        assertTrue(asrs.totalSteps() > stepsBefore, "移库计步");

        // 全部取出：剩余 15 托都能取出（无不可达死锁）
        int extracted = 0;
        for (int i = 0; i < total; i++) {
            ItemStack got = asrs.extract(s -> true, 1, false);
            if (!got.isEmpty()) {
                extracted++;
            }
        }
        assertEquals(total - 1, extracted, "剩余全部可取出");
        assertTrue(asrs.isEmpty(), "最终空库");
    }

    @Test
    void relocateRejectsOccupiedTargetAndRespectsSimulation() {
        Asrs asrs = new Asrs(1, 2, 1, 2);
        asrs.insert(new ItemStack(Items.SAND, 1), false); // 后排 (bay0,level0,depth1)
        assertFalse(asrs.relocate(s -> s.is(Items.SAND), 0, 0, 0, 1, false), "目标已占用拒绝");
        assertFalse(asrs.relocate(s -> s.is(Items.SAND), 9, 9, 9, 9, false), "越界拒绝");
        assertFalse(asrs.relocate(s -> s.is(Items.IRON_INGOT), 0, 0, 0, 0, false), "无匹配拒绝");

        long stepsBefore = asrs.totalSteps();
        assertTrue(asrs.relocate(s -> s.is(Items.SAND), 0, 1, 0, 0, true), "模拟移库成功");
        assertEquals(stepsBefore, asrs.totalSteps(), "模拟不计步");
        assertTrue(asrs.slot(0, 0, 0, 1).is(Items.SAND), "模拟不改库位");
        assertTrue(asrs.slot(0, 1, 0, 0).isEmpty(), "模拟不改目标");

        assertTrue(asrs.relocate(s -> s.is(Items.SAND), 0, 1, 0, 0, false), "真实移库成功");
        assertTrue(asrs.slot(0, 0, 0, 1).isEmpty(), "源已清空");
        assertTrue(asrs.slot(0, 1, 0, 0).is(Items.SAND), "目标已有沙");
        assertEquals(1, asrs.count(s -> s.is(Items.SAND)), "守恒");
    }
}
