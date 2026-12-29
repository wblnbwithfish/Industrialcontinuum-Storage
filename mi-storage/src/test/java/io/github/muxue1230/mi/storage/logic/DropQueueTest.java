package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 拆除掉落队列（DropQueue）单测：FIFO 分批 / 整堆不拆 / 守恒 / 存读档。 */
class DropQueueTest extends McTestBase {

    @Test
    void enqueueIgnoresEmptyAndNull() {
        DropQueue queue = new DropQueue();
        queue.enqueue(new BlockPos(1, 2, 3), ItemStack.EMPTY);
        queue.enqueue(new BlockPos(1, 2, 3), null);
        queue.enqueue(null, new ItemStack(Items.IRON_INGOT, 8));
        assertTrue(queue.isEmpty());
        assertEquals(0, queue.size());
    }

    @Test
    void drainRespectsLimitAndOrder() {
        DropQueue queue = new DropQueue();
        BlockPos pos = new BlockPos(4, 64, -2);
        for (int i = 0; i < 20; i++) {
            queue.enqueue(pos, new ItemStack(Items.IRON_INGOT, i + 1));
        }
        assertEquals(20, queue.size());

        assertEquals(0, queue.drain(0).size(), "上限 0 不出队");
        assertEquals(0, queue.drain(-3).size(), "负上限不出队");

        List<DropQueue.Drop> first = queue.drain(8);
        assertEquals(8, first.size(), "第一批 8 条");
        assertEquals(1, first.get(0).stack().getCount(), "FIFO：第一条是最早入队的 1 个");
        assertEquals(8, first.get(7).stack().getCount(), "第八条是 8 个");
        assertEquals(12, queue.size(), "剩余 12 条");

        List<DropQueue.Drop> rest = queue.drain(100);
        assertEquals(12, rest.size(), "上限大于余量时全部取出");
        assertEquals(20, rest.get(11).stack().getCount(), "最后一条是 20 个");
        assertTrue(queue.isEmpty(), "取空后队列为空");
        assertEquals(0, queue.drain(8).size(), "空队列再取为 0");
    }

    @Test
    void enqueueCopiesStackAndKeepsPosition() {
        DropQueue queue = new DropQueue();
        BlockPos mutable = new BlockPos(1, 2, 3);
        ItemStack source = new ItemStack(Items.GOLD_INGOT, 32);
        queue.enqueue(mutable, source);
        source.shrink(32); // 入队后修改原堆不应影响队列
        List<DropQueue.Drop> out = queue.drain(1);
        assertEquals(32, out.get(0).stack().getCount(), "队列保存的是副本");
        assertEquals(new BlockPos(1, 2, 3), out.get(0).pos(), "掉落位置原样保留");
    }

    @Test
    void saveAndLoadRoundTrip() {
        DropQueue queue = new DropQueue();
        BlockPos a = new BlockPos(2, 64, 3);
        BlockPos b = new BlockPos(-5, 70, 8);
        queue.enqueue(a, new ItemStack(Items.IRON_INGOT, 64));
        queue.enqueue(b, new ItemStack(Items.GOLD_INGOT, 12));

        CompoundTag tag = queue.save(RegistryAccess.EMPTY);
        DropQueue restored = new DropQueue();
        restored.enqueue(BlockPos.ZERO, new ItemStack(Items.STONE, 1)); // 先放脏数据，load 应清空
        restored.load(tag, RegistryAccess.EMPTY);

        assertEquals(2, restored.size(), "读档后条数一致");
        List<DropQueue.Drop> out = restored.drain(2);
        assertEquals(a, out.get(0).pos(), "位置一致");
        assertTrue(out.get(0).stack().is(Items.IRON_INGOT), "物品种类一致");
        assertEquals(64, out.get(0).stack().getCount(), "数量一致");
        assertEquals(b, out.get(1).pos(), "第二条位置一致");
        assertTrue(out.get(1).stack().is(Items.GOLD_INGOT), "第二条物品种类一致");
        assertEquals(12, out.get(1).stack().getCount(), "第二条数量一致");
    }

    @Test
    void loadNullClearsQueue() {
        DropQueue queue = new DropQueue();
        queue.enqueue(new BlockPos(0, 64, 0), new ItemStack(Items.IRON_INGOT, 1));
        queue.load(null, RegistryAccess.EMPTY);
        assertTrue(queue.isEmpty(), "load(null) 应清空队列");
    }
}
