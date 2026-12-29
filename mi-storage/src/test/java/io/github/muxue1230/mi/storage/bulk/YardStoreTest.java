package io.github.muxue1230.mi.storage.bulk;

import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 散料堆场存量模型（YardStore）单测：面积容量 / 守恒 / 雨淋受潮与晾干 / 存档恢复。 */
class YardStoreTest {

    @Test
    void capacityFollowsAreaDynamically() {
        BulkMaterial sand = BulkMaterial.simple(Items.SAND); // 4 堆/m³
        assertEquals(256L, YardStore.capacityItems(sand, 1L), "1 m³ = 4 堆 = 256 个");
        assertEquals(1536L, YardStore.capacityItems(sand, 6L), "6 m³ = 24 堆 = 1536 个");
        assertEquals(0L, YardStore.capacityItems(sand, 0L));
        assertEquals(0L, YardStore.capacityItems(sand, -2L));
    }

    @Test
    void fillClampsToAreaCapacityAndConserves() {
        YardStore store = new YardStore(BulkMaterial.simple(Items.SAND));
        assertEquals(0L, store.fill(0, 1L, 0));
        assertEquals(200L, store.fill(200, 1L, 0), "1 m³ 容量 256，收 200");
        assertEquals(56L, store.fill(100, 1L, 0), "超容量只收到 256");
        assertEquals(256L, store.items());
        assertEquals(4L, store.stacks());
        assertEquals(0L, store.fill(10, 1L, 0), "满了不收");

        // 圈地扩大到 2 m³ → 容量 512，可继续收
        assertEquals(256L, store.fill(1000, 2L, 0), "扩大后收 512-256=256");
        assertEquals(512L, store.items());

        // 圈地缩小到 1 m³：存量不裁，但不再收料
        assertEquals(0L, store.accepted(10, 1L), "存量超容量时不收");
        assertEquals(0L, store.fill(10, 1L, 0));
        assertEquals(512L, store.items(), "缩地不裁存量（守恒）");

        long out = store.discharge(100);
        assertEquals(100L, out);
        assertEquals(out + store.items(), 512L, "守恒：已出 + 剩余 == 原存量");
        assertEquals(412L, store.discharge(10000), "出到空");
        assertEquals(0L, store.items());
        assertEquals(0L, store.discharge(10), "空了出 0");
    }

    @Test
    void rainWetsMoistureSensitiveMaterialAndDryingRecovers() {
        BulkMaterial wheat = new BulkMaterial(Items.WHEAT, 4, 20, true);
        YardStore store = new YardStore(wheat);

        // 配置关闭 / 无雨：湿度 0 → 不受潮
        assertEquals(128L, store.fill(128, 1L, 0));
        assertFalse(store.jammed());
        assertEquals(64L, store.discharge(64), "干堆可正常出料");
        store.restore(128L, ArchState.Cause.NONE);

        // 开启雨淋且 > 60：受潮结块，不出料、存量不变
        assertTrue(store.updateMoisture(ArchState.HUMIDITY_THRESHOLD + 1), "受潮结块");
        assertTrue(store.jammed());
        assertEquals(ArchState.Cause.HUMIDITY, store.cause());
        assertEquals(0L, store.discharge(64), "受潮期间不出料");
        assertEquals(128L, store.items(), "受潮期间存量不变（守恒）");

        // 遮雨/停雨：湿度回到阈值以下 → 自动晾干
        assertFalse(store.updateMoisture(ArchState.HUMIDITY_THRESHOLD), "变干自动恢复");
        assertFalse(store.jammed());
        assertEquals(64L, store.discharge(64), "晾干后恢复出料");
        assertEquals(64L, store.items());
    }

    @Test
    void thresholdIsExclusiveAndNonSensitiveNeverWets() {
        BulkMaterial wheat = new BulkMaterial(Items.WHEAT, 4, 20, true);
        YardStore store = new YardStore(wheat);
        store.fill(64, 1L, ArchState.HUMIDITY_THRESHOLD);
        assertFalse(store.jammed(), "阈值处不算受潮");
        assertEquals(64L, store.discharge(64));

        YardStore sand = new YardStore(BulkMaterial.simple(Items.SAND));
        sand.fill(64, 1L, 100);
        assertFalse(sand.jammed(), "非湿度敏感散料大雨也不结块");
        assertEquals(64L, sand.discharge(64));
    }

    @Test
    void yardOnlyCaresAboutMoistureNotGranularity() {
        // 火药粒度 85：料仓里会因细粉结拱，堆场只看雨淋湿度 → 干燥时不堵
        BulkMaterial powder = new BulkMaterial(Items.GUNPOWDER, 4, 85, false);
        YardStore store = new YardStore(powder);
        assertEquals(128L, store.fill(128, 1L, 100));
        assertFalse(store.jammed(), "堆场不做细粉结拱");
        assertEquals(64L, store.discharge(64));
    }

    @Test
    void restoreKeepsItemsAndJamWithoutAreaClamp() {
        BulkMaterial wheat = new BulkMaterial(Items.WHEAT, 4, 20, true);
        YardStore store = new YardStore(wheat);
        store.restore(5000L, ArchState.Cause.HUMIDITY);
        assertEquals(5000L, store.items(), "存档恢复不按面积裁剪");
        assertTrue(store.jammed(), "受潮态随存档恢复");
        assertEquals(0L, store.discharge(10));

        store.restore(-5L, null);
        assertEquals(0L, store.items(), "负存量夹到 0");
        assertFalse(store.jammed());
    }

    @Test
    void constructorAndHelpersRejectBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> new YardStore(null));
        assertThrows(IllegalArgumentException.class, () -> YardStore.capacityItems(null, 1L));
    }

    @Test
    void predictMoistureDoesNotMutateState() {
        BulkMaterial wheat = new BulkMaterial(Items.WHEAT, 4, 20, true);
        YardStore store = new YardStore(wheat);
        store.fill(64, 1L, 0);
        assertFalse(store.jammed());

        assertEquals(ArchState.Cause.HUMIDITY,
                store.arch().predictMoisture(wheat, ArchState.HUMIDITY_THRESHOLD + 1),
                "预测受潮原因");
        assertFalse(store.jammed(), "预测不改变堵塞状态");
        assertEquals(ArchState.Cause.NONE, store.arch().predictMoisture(wheat, 0));

        store.updateMoisture(ArchState.HUMIDITY_THRESHOLD + 1);
        assertTrue(store.jammed());
        assertEquals(ArchState.Cause.NONE, store.arch().predictMoisture(wheat, 0),
                "预测晾干后恢复");
        assertTrue(store.jammed(), "预测晾干不改变当前堵塞状态");
    }
}
