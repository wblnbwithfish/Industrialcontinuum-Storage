package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** S3 规格：AS/RS FIFO 任务队列 ≤16、出库暂存、物品守恒。 */
class AsrsQueueTest extends McTestBase {
    private static ItemStack stack(Item item, int count) {
        return new ItemStack(item, count);
    }

    @Test
    void queueCapacityIsSixteenAndRejectsOverflow() {
        Asrs asrs = new Asrs(1, 4, 1, 1);
        for (int i = 0; i < Asrs.MAX_QUEUE; i++) {
            assertTrue(asrs.queueStore(stack(Items.SAND, 1)), "第 " + i + " 个任务可入队");
        }
        assertEquals(16, asrs.queueSize());
        assertTrue(asrs.queueFull());
        assertFalse(asrs.queueStore(stack(Items.SAND, 1)), "第 17 个入库任务拒绝");
        assertFalse(asrs.queueExtract(stack(Items.SAND, 1), 1), "第 17 个出库任务拒绝");
        assertFalse(asrs.queueStore(ItemStack.EMPTY), "空堆拒绝");
        assertFalse(asrs.queueExtract(stack(Items.SAND, 1), 0), "数量 0 拒绝");
        assertEquals(16, asrs.queueSize());
    }

    @Test
    void queueTasksRespectItemMaxStack() {
        Asrs asrs = new Asrs(1, 2, 1, 1);
        assertTrue(asrs.queueStore(new ItemStack(Items.IRON_INGOT, 100)), "100 铁入队");
        assertEquals(2, asrs.queueSize(), "超单堆上限按 64 拆成两个入库任务");
        assertEquals(64, asrs.peekTask().stack().getCount());
        while (asrs.queueSize() > 0) {
            assertTrue(asrs.tickTasks());
        }
        assertEquals(100, asrs.count(s -> s.is(Items.IRON_INGOT)), "两任务合计入库 100");
        assertEquals(2L, asrs.completedTasks());

        Asrs pearls = new Asrs(1, 2, 1, 1);
        assertTrue(pearls.insert(new ItemStack(Items.ENDER_PEARL, 16), false).isEmpty());
        assertTrue(pearls.insert(new ItemStack(Items.ENDER_PEARL, 16), false).isEmpty());
        assertTrue(pearls.queueExtract(new ItemStack(Items.ENDER_PEARL, 16), 64));
        assertEquals(16, pearls.peekTask().stack().getCount(), "出库请求按物品堆叠上限 16 截断");
        assertTrue(pearls.tickTasks());
        assertEquals(16, pearls.output().getCount());
        assertEquals(16, pearls.output().getMaxStackSize());
    }

    @Test
    void fifoStoreTasksProcessOnePerTick() {
        Asrs asrs = new Asrs(1, 2, 1, 1);
        assertTrue(asrs.queueStore(stack(Items.SAND, 3)));
        assertTrue(asrs.queueStore(stack(Items.GRAVEL, 2)));
        assertEquals(Asrs.TaskKind.STORE, asrs.peekTask().kind());
        assertEquals(Items.SAND, asrs.peekTask().stack().getItem(), "队首先进先出");

        assertTrue(asrs.tickTasks());
        assertEquals(3, asrs.count(s -> s.is(Items.SAND)), "第 1 tick 先入库沙");
        assertEquals(0, asrs.count(s -> s.is(Items.GRAVEL)), "砾石尚未处理");
        assertEquals(1, asrs.queueSize());
        assertEquals(1L, asrs.completedTasks());

        assertTrue(asrs.tickTasks());
        assertEquals(2, asrs.count(s -> s.is(Items.GRAVEL)), "第 2 tick 入库砾石");
        assertEquals(0, asrs.queueSize());
        assertEquals(2L, asrs.completedTasks());
        assertFalse(asrs.tickTasks(), "空队列不做事");
        assertEquals(5, asrs.count(s -> true), "物品守恒");
    }

    @Test
    void fullWarehouseStoreTaskWaitsWithoutLosingItems() {
        Asrs asrs = new Asrs(1, 1, 1, 1);
        asrs.insert(stack(Items.SAND, 1), false); // 满库
        assertTrue(asrs.queueStore(stack(Items.GRAVEL, 5)));
        assertFalse(asrs.tickTasks(), "满库无法入库 → 队首原地等待");
        assertEquals(1, asrs.queueSize(), "任务不丢失");
        assertEquals(5, asrs.peekTask().stack().getCount(), "货物不丢失");
        assertEquals(1, asrs.occupied());

        // 腾空后下一 tick 自动完成
        assertEquals(1, asrs.extract(s -> s.is(Items.SAND), 1, false).getCount());
        assertTrue(asrs.tickTasks());
        assertEquals(0, asrs.queueSize(), "任务完成出队");
        assertEquals(5, asrs.count(s -> s.is(Items.GRAVEL)));
        assertEquals(1L, asrs.completedTasks());
        assertEquals(5, asrs.count(s -> true), "库内 5 砾石守恒（1 沙已取出）");
    }

    @Test
    void storeTaskRunsAfterSpaceFreedInDoubleDeep() {
        Asrs dbl = new Asrs(1, 1, 1, 2);
        dbl.insert(stack(Items.SAND, 1), false); // 后排
        dbl.insert(stack(Items.GRAVEL, 1), false); // 前排 → 满库
        assertTrue(dbl.queueStore(stack(Items.SAND, 1)));
        assertFalse(dbl.tickTasks(), "满库等待");
        assertEquals(1, dbl.queueSize());
        dbl.extract(s -> s.is(Items.GRAVEL), 1, false); // 腾出前排
        assertTrue(dbl.tickTasks());
        assertEquals(0, dbl.queueSize(), "腾位后任务完成");
        assertEquals(2, dbl.count(s -> s.is(Items.SAND)), "沙 2 托");
        assertEquals(2, dbl.occupied(), "满库");
        assertEquals(1L, dbl.completedTasks());
    }

    @Test
    void extractTaskProducesOutputAndCountsFailureWhenMissing() {
        Asrs asrs = new Asrs(1, 2, 1, 1);
        asrs.insert(stack(Items.SAND, 5), false);
        asrs.insert(stack(Items.GRAVEL, 5), false);
        assertTrue(asrs.queueExtract(stack(Items.SAND, 2), 2));
        assertTrue(asrs.tickTasks());
        assertEquals(0, asrs.queueSize());
        assertEquals(1L, asrs.completedTasks());
        assertEquals(2, asrs.output().getCount(), "出库产物进暂存");
        assertEquals(Items.SAND, asrs.output().getItem());
        assertEquals(3, asrs.count(s -> s.is(Items.SAND)), "库位剩 3 沙");
        assertEquals(5, asrs.count(s -> s.is(Items.GRAVEL)), "砾石不动");
        assertEquals(10, asrs.count(s -> true) + asrs.output().getCount(), "5+5 = 库位 8 + 暂存 2 守恒");

        ItemStack taken = asrs.takeOutput(2, false);
        assertEquals(2, taken.getCount());
        assertTrue(asrs.outputEmpty());

        assertTrue(asrs.queueExtract(stack(Items.IRON_INGOT, 1), 1));
        assertTrue(asrs.tickTasks());
        assertEquals(0, asrs.queueSize());
        assertEquals(1L, asrs.failedTasks(), "无货出库计失败");
        assertTrue(asrs.outputEmpty());
    }

    @Test
    void outputBlocksOtherItemsAndPartialExtractKeepsRemainderRequest() {
        Asrs asrs = new Asrs(1, 2, 1, 1);
        asrs.insert(stack(Items.SAND, 10), false);
        asrs.insert(stack(Items.GRAVEL, 10), false);
        assertTrue(asrs.queueExtract(stack(Items.SAND, 12), 12));
        assertTrue(asrs.tickTasks());
        assertEquals(10, asrs.output().getCount(), "只取到 10 沙");
        assertEquals(1, asrs.queueSize(), "余量 2 请求留在队首");
        assertEquals(2, asrs.peekTask().stack().getCount());
        assertTrue(asrs.tickTasks());
        assertEquals(0, asrs.queueSize(), "再取不到 → 出队");
        assertEquals(1L, asrs.failedTasks(), "计失败但暂存 10 沙仍在");
        assertEquals(10, asrs.output().getCount());

        // 暂存异种物品时，砾石出库任务等待
        assertTrue(asrs.queueExtract(stack(Items.GRAVEL, 5), 5));
        assertFalse(asrs.tickTasks(), "暂存被沙占用 → 等待");
        assertEquals(1, asrs.queueSize());
        assertEquals(10, asrs.takeOutput(10, false).getCount());
        assertTrue(asrs.tickTasks());
        assertEquals(5, asrs.output().getCount(), "砾石 5 进暂存");
        assertEquals(Items.GRAVEL, asrs.output().getItem());
        assertEquals(5, asrs.count(s -> s.is(Items.GRAVEL)), "砾石库位剩 5");
    }

    @Test
    void cancelQueueReturnsAllHeldGoodsConserved() {
        Asrs asrs = new Asrs(1, 4, 1, 1);
        assertTrue(asrs.insert(stack(Items.IRON_INGOT, 5), false).isEmpty());
        assertTrue(asrs.queueStore(stack(Items.SAND, 3)));
        assertTrue(asrs.queueStore(stack(Items.GRAVEL, 2)));
        assertTrue(asrs.queueExtract(stack(Items.SAND, 1), 1));
        asrs.restoreOutput(stack(Items.DIRT, 4));
        long before = asrs.count(s -> true) + asrs.output().getCount() + 3 + 2;

        List<ItemStack> held = asrs.cancelQueue();
        assertEquals(3, held.size(), "暂存 1 堆 + STORE 任务 2 堆");
        assertEquals(Items.DIRT, held.get(0).getItem(), "先返还出库暂存");
        assertEquals(4, held.get(0).getCount());
        assertEquals(Items.SAND, held.get(1).getItem(), "再按 FIFO 返还 STORE 货物");
        assertEquals(3, held.get(1).getCount());
        assertEquals(Items.GRAVEL, held.get(2).getItem());
        assertEquals(2, held.get(2).getCount());
        assertEquals(0, asrs.queueSize(), "取消后队列清空");
        assertTrue(asrs.outputEmpty(), "取消后暂存清空");

        long after = asrs.count(s -> true);
        for (ItemStack h : held) {
            after += h.getCount();
        }
        assertEquals(before, after, "取消后库位 + 返还 = 原库位 + 在途（守恒）");

        for (ItemStack h : held) {
            assertTrue(asrs.insert(h.copy(), false).isEmpty(), "返还货物应能重新入库");
        }
        assertEquals(before, asrs.count(s -> true), "重新入库后总量不变");
    }

    @Test
    void restoreQueueOutputAndCountersRoundTrip() {
        Asrs asrs = new Asrs(1, 2, 1, 1);
        asrs.insert(stack(Items.SAND, 5), false);
        asrs.queueStore(stack(Items.GRAVEL, 2));
        asrs.queueExtract(stack(Items.SAND, 3), 3);
        asrs.setTaskCounters(4L, 1L);
        asrs.restoreOutput(stack(Items.DIRT, 7));
        List<Asrs.Task> tasks = asrs.queueSnapshot();
        assertEquals(2, tasks.size());

        Asrs restored = new Asrs(1, 2, 1, 1);
        restored.restoreQueue(tasks);
        restored.restoreOutput(stack(Items.DIRT, 7));
        restored.setTaskCounters(4L, 1L);
        assertEquals(2, restored.queueSize());
        assertEquals(Items.GRAVEL, restored.peekTask().stack().getItem(), "队列顺序保留");
        assertEquals(7, restored.output().getCount());
        assertEquals(4L, restored.completedTasks());
        assertEquals(1L, restored.failedTasks());
        restored.clearQueueAndOutput();
        assertEquals(0, restored.queueSize());
        assertTrue(restored.outputEmpty());
    }
}
