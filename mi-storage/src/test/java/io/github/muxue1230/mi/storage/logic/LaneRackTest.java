package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LaneRackTest extends McTestBase {
    private static ItemStack stack(net.minecraft.world.item.Item item, int count) {
        return new ItemStack(item, count);
    }

    @Test
    void lifoDriveInReturnsLastInsertedFirst() {
        LaneRack rack = new LaneRack(LaneRack.Mode.LIFO, 1, 4);
        assertTrue(rack.insert(stack(Items.SAND, 1), false).isEmpty());
        assertTrue(rack.insert(stack(Items.GRAVEL, 1), false).isEmpty());
        assertTrue(rack.insert(stack(Items.DIRT, 1), false).isEmpty());
        assertEquals(3, rack.occupied());

        assertEquals(Items.DIRT, rack.extract(s -> true, 1, false).getItem(), "后进先出：最后进的先出");
        assertEquals(Items.GRAVEL, rack.extract(s -> true, 1, false).getItem());
        assertEquals(Items.SAND, rack.extract(s -> true, 1, false).getItem());
        assertTrue(rack.isEmpty());
    }

    @Test
    void fifoGravityReturnsFirstInsertedFirst() {
        LaneRack rack = new LaneRack(LaneRack.Mode.FIFO, 1, 4);
        rack.insert(stack(Items.SAND, 1), false);
        rack.insert(stack(Items.GRAVEL, 1), false);
        rack.insert(stack(Items.DIRT, 1), false);
        assertEquals(3, rack.occupied());

        assertEquals(Items.SAND, rack.extract(s -> true, 1, false).getItem(), "先进先出：最先进的先出");
        assertEquals(Items.GRAVEL, rack.extract(s -> true, 1, false).getItem());
        assertEquals(Items.DIRT, rack.extract(s -> true, 1, false).getItem());
        assertTrue(rack.isEmpty());
    }

    @Test
    void insertSplitsStacksAboveMaxStackSizeAcrossSlots() {
        LaneRack rack = new LaneRack(LaneRack.Mode.FIFO, 1, 4);
        assertTrue(rack.insert(stack(Items.IRON_INGOT, 100), false).isEmpty(), "100 铁全部入库");
        assertEquals(2, rack.occupied(), "按 64 上限拆成 2 库位");
        assertEquals(100L, rack.totalCount());
        assertEquals(64, rack.extract(s -> true, 64, false).getCount(), "FIFO 先出 64");
        assertEquals(36, rack.extract(s -> true, 64, false).getCount(), "再出 36");
        assertTrue(rack.isEmpty());

        LaneRack full = new LaneRack(LaneRack.Mode.LIFO, 1, 2);
        assertTrue(full.insert(stack(Items.SAND, 64), false).isEmpty());
        ItemStack leftover = full.insert(stack(Items.SAND, 100), false);
        assertEquals(36, leftover.getCount(), "仅剩 1 库位，只收 64 余 36");
        assertEquals(128L, full.totalCount());
    }

    @Test
    void capacitySpansLanesAndOverflowIsRejected() {
        LaneRack rack = new LaneRack(LaneRack.Mode.FIFO, 2, 2);
        assertEquals(4, rack.slots());
        for (int i = 0; i < 4; i++) {
            assertTrue(rack.insert(stack(Items.SAND, 1), false).isEmpty(), "第 " + i + " 托应入位");
        }
        assertEquals(4, rack.occupied());
        assertEquals(0, rack.free());
        ItemStack rejected = rack.insert(stack(Items.GOLD_INGOT, 1), false);
        assertEquals(1, rejected.getCount(), "满架拒收");
        assertEquals(0, rack.count(s -> s.is(Items.GOLD_INGOT)));
    }

    @Test
    void multiLaneInsertFillsFirstLaneThenSpillsToNext() {
        LaneRack rack = new LaneRack(LaneRack.Mode.LIFO, 2, 2);
        rack.insert(stack(Items.SAND, 1), false); // lane0
        rack.insert(stack(Items.SAND, 1), false); // lane0 满
        rack.insert(stack(Items.GRAVEL, 1), false); // lane1
        assertEquals(2, rack.laneSnapshot(0).size());
        assertEquals(1, rack.laneSnapshot(1).size());
        assertEquals(Items.GRAVEL, rack.laneSnapshot(1).get(0).getItem());
    }

    @Test
    void filterAndSimulationDoNotMutate() {
        LaneRack rack = new LaneRack(LaneRack.Mode.FIFO, 1, 4);
        rack.insert(stack(Items.SAND, 10), false);
        rack.insert(stack(Items.GRAVEL, 5), false);

        assertTrue(rack.extract(s -> s.is(Items.DIRT), 4, false).isEmpty(), "队首不匹配不能跳过取货");
        ItemStack preview = rack.extract(s -> s.is(Items.SAND), 4, true);
        assertEquals(4, preview.getCount());
        assertEquals(Items.SAND, preview.getItem());
        assertEquals(15, rack.count(s -> true), "模拟不改变存量");

        ItemStack partial = rack.extract(s -> s.is(Items.SAND), 4, false);
        assertEquals(4, partial.getCount());
        assertEquals(6, rack.front(0).getCount(), "剩余 6 个沙留在队首");
        assertEquals(11, rack.count(s -> true));

        ItemStack rest = rack.extractFromLane(0, s -> true, 100, false);
        assertEquals(6, rest.getCount());
        assertEquals(Items.GRAVEL, rack.front(0).getItem(), "取完沙后砾石来到队首");
    }

    @Test
    void restoreLanePreservesOrderAndClampsDepth() {
        LaneRack rack = new LaneRack(LaneRack.Mode.LIFO, 1, 2);
        rack.restoreLane(0, List.of(stack(Items.SAND, 1), stack(Items.GRAVEL, 1), stack(Items.DIRT, 1)));
        assertEquals(2, rack.occupied(), "超出深度截断");
        List<ItemStack> snap = rack.laneSnapshot(0);
        assertEquals(Items.SAND, snap.get(0).getItem());
        assertEquals(Items.GRAVEL, snap.get(1).getItem());
        assertEquals(Items.SAND, rack.extract(s -> true, 1, false).getItem(), "恢复后仍从队首出库");
        rack.clear();
        assertTrue(rack.isEmpty());

        LaneRack split = new LaneRack(LaneRack.Mode.FIFO, 1, 4);
        split.restoreLane(0, List.of(stack(Items.IRON_INGOT, 100)));
        assertEquals(2, split.occupied(), "读档超单堆上限应按堆上限拆成两槽");
        assertEquals(64, split.extract(s -> true, 64, false).getCount());
        assertEquals(36, split.extract(s -> true, 64, false).getCount());
        assertTrue(split.isEmpty());
    }

    @Test
    void invalidArgumentsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new LaneRack(null, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new LaneRack(LaneRack.Mode.LIFO, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new LaneRack(LaneRack.Mode.LIFO, 1, 0));
        LaneRack rack = new LaneRack(LaneRack.Mode.FIFO, 1, 1);
        assertTrue(rack.insert(ItemStack.EMPTY, false).isEmpty());
        assertTrue(rack.extract(s -> true, 0, false).isEmpty());
    }
}
