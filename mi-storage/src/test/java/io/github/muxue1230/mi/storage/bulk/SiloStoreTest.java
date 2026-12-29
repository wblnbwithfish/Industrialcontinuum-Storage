package io.github.muxue1230.mi.storage.bulk;

import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 料仓存量模型（SiloStore）单测：容量换算 / 守恒 / 结拱与振动器 / 存档恢复。 */
class SiloStoreTest {

    @Test
    void capacityComesFromVolumeAndStacksPerCubicMeter() {
        BulkMaterial sand = new BulkMaterial(Items.SAND, 4, 30, false);
        // 3×3×6 ≈ 200 m³，1 m³ = 4 堆
        SiloStore store = new SiloStore(sand, 200L * 4L);
        assertEquals(800L, store.capacityStacks(), "200 m³ × 4 堆/m³ = 800 堆");
        assertEquals(800L * 64L, store.capacityItems(), "1 堆 = 64 个");
        assertEquals(0L, store.items());
        assertEquals(0L, store.volumeMilliM3());
    }

    @Test
    void fillClampsAtCapacityAndConserves() {
        BulkMaterial sand = BulkMaterial.simple(Items.SAND);
        SiloStore store = new SiloStore(sand, 2L); // 2 堆 = 128 个
        assertEquals(128L, store.capacityItems());

        assertEquals(100L, store.fill(100, 0), "未满时全收");
        assertEquals(28L, store.fill(100, 0), "超容量只收到上限");
        assertEquals(128L, store.items());
        assertEquals(0L, store.fill(10, 0), "已满不再收");
        assertEquals(2L, store.stacks());

        assertEquals(50L, store.discharge(50), "正常出料");
        assertEquals(78L, store.items());
        assertEquals(78L + 50L, 128L, "守恒：出料 + 剩余 == 原存量");

        assertEquals(78L, store.discharge(1000), "超过存量只出到空");
        assertEquals(0L, store.items());
        assertEquals(0L, store.discharge(10), "空了出 0");
    }

    @Test
    void acceptedDoesNotMutate() {
        SiloStore store = new SiloStore(BulkMaterial.simple(Items.SAND), 1L);
        store.fill(40, 0);
        assertEquals(24L, store.accepted(100), "剩余容量 64-40=24");
        assertEquals(0L, store.accepted(-5));
        assertEquals(40L, store.items(), "accepted 是纯查询");
    }

    @Test
    void finePowderJamsAndVibratorClears() {
        BulkMaterial powder = new BulkMaterial(Items.GUNPOWDER, 4, 85, false);
        SiloStore store = new SiloStore(powder, 4L);
        assertEquals(128L, store.fill(128, 0), "入库本身不受结拱影响");
        assertTrue(store.jammed(), "细粉应结拱");
        assertEquals(ArchState.Cause.GRANULARITY, store.arch().cause());
        assertEquals(0L, store.discharge(10), "堵塞期间不出料");
        assertEquals(128L, store.items(), "堵塞期间存量不变（守恒）");

        assertTrue(store.vibrate(), "振动器应疏通");
        assertFalse(store.jammed());
        assertEquals(10L, store.discharge(10), "疏通后恢复出料");
        assertEquals(118L, store.items());
        assertFalse(store.vibrate(), "没堵时振动器不报清掉");
    }

    @Test
    void moistureSensitiveMaterialJamsOnlyWhenHumid() {
        BulkMaterial wheat = new BulkMaterial(Items.WHEAT, 4, 20, true);
        SiloStore dry = new SiloStore(wheat, 4L);
        dry.fill(64, ArchState.HUMIDITY_THRESHOLD);
        assertFalse(dry.jammed(), "阈值处不算潮");
        assertEquals(64L, dry.discharge(64));

        SiloStore wet = new SiloStore(wheat, 4L);
        wet.fill(64, ArchState.HUMIDITY_THRESHOLD + 1);
        assertTrue(wet.jammed(), "湿度敏感物料受潮结拱");
        assertEquals(ArchState.Cause.HUMIDITY, wet.arch().cause());
        assertEquals(0L, wet.discharge(64));
    }

    @Test
    void restoreClampsAndRestoresJam() {
        BulkMaterial powder = new BulkMaterial(Items.GUNPOWDER, 4, 85, false);
        SiloStore store = new SiloStore(powder, 2L); // 128 个
        store.restore(999L, ArchState.Cause.GRANULARITY);
        assertEquals(128L, store.items(), "超容量存档夹到上限");
        assertTrue(store.jammed(), "堵塞态应随存档恢复");
        assertEquals(0L, store.discharge(1), "恢复后仍堵塞");

        store.restore(-5L, null);
        assertEquals(0L, store.items(), "负存量夹到 0");
        assertFalse(store.jammed(), "null 原因视为未堵塞");
    }

    @Test
    void restoreKeepingOverflowPreservesContentsAndBlocksInput() {
        BulkMaterial sand = BulkMaterial.simple(Items.SAND);
        SiloStore store = new SiloStore(sand, 2L); // 128 个
        store.restoreKeepingOverflow(300L, ArchState.Cause.NONE);
        assertEquals(300L, store.items(), "容量缩小后保留全部存量");
        assertEquals(0L, store.accepted(64), "存量超容量时拒收新料");
        assertEquals(0L, store.fill(64, 0), "超容量期间 fill 不收");
        assertEquals(300L, store.items(), "拒收后存量不变");
        assertEquals(300L, store.discharge(300), "超容量存量仍可全部出料");
        assertEquals(0L, store.items());
        assertEquals(128L, store.accepted(999), "清空后按新容量收料");
    }

    @Test
    void constructorRejectsBadArguments() {
        BulkMaterial sand = BulkMaterial.simple(Items.SAND);
        assertThrows(IllegalArgumentException.class, () -> new SiloStore(null, 1L));
        assertThrows(IllegalArgumentException.class, () -> new SiloStore(sand, 0L));
        assertThrows(IllegalArgumentException.class, () -> new SiloStore(sand, -3L));
    }
}
