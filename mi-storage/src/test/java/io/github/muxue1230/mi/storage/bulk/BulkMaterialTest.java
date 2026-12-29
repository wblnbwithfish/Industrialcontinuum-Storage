package io.github.muxue1230.mi.storage.bulk;

import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 散料模型（S1 散料基座）纯逻辑单测：换算 / 注册表 / 结拱 / 守恒。 */
class BulkMaterialTest {

    @BeforeEach
    void resetRegistry() {
        BulkMaterialRegistry.clear();
    }

    // ---------------- 换算 ----------------

    @Test
    void defaultIsFourStacksPerCubicMeter() {
        BulkMaterial m = BulkMaterial.simple(Items.SAND);
        assertEquals(4, m.stacksPerCubicMeter(), "默认 1 m³ = 4 堆");
        assertEquals(1000L, BulkMaterial.MILLI_PER_M3, "1 m³ = 1000 milli-m³");
        // 1 m³ = 4 堆
        assertEquals(4L, m.stacksForVolume(1000L), "1 m³ 应折合 4 堆");
        // 0.5 m³ = 2 堆
        assertEquals(2L, m.stacksForVolume(500L), "0.5 m³ 应折合 2 堆");
        // 零头向下取整
        assertEquals(0L, m.stacksForVolume(249L), "0.249 m³ 不足 1 堆，取 0");
    }

    @Test
    void volumeAndStacksRoundTrip() {
        BulkMaterial m = new BulkMaterial(Items.SAND, 4, 10, false);
        // 堆数取「每 m³ 堆数的整数倍」时往返精确
        for (long stacks : new long[]{4, 8, 40, 400, 4000}) {
            long volume = m.volumeForStacks(stacks);
            assertEquals(stacks * 250L, volume, "每堆 250 milli-m³");
            assertEquals(stacks, m.stacksForVolume(volume), "体积回换算应回到原堆数");
        }
        // 4 堆/m³ 时每堆正好 250 milli-m³，任意堆数往返都精确
        assertEquals(1750L, m.volumeForStacks(7), "7 堆 = 1750 milli-m³");
        assertEquals(7L, m.stacksForVolume(1750L), "回算仍是 7 堆");

        // 换一个把 1000 除不尽的换算率，才能看出向下取整的损失
        BulkMaterial third = new BulkMaterial(Items.SAND, 3, 10, false);
        long oneStackVolume = third.volumeForStacks(1);
        assertEquals(333L, oneStackVolume, "3 堆/m³ 时 1 堆 = 333 milli-m³（向下取整）");
        long back = third.stacksForVolume(oneStackVolume);
        assertTrue(back <= 1, "取整损失不得凭空多出堆数: " + back);
        assertEquals(0L, back, "333 milli-m³ 不足 1 堆 → 回算 0 堆");
    }

    @Test
    void extremeValuesSaturateInsteadOfWrapping() {
        BulkMaterial m = new BulkMaterial(Items.SAND, 64, 0, false);
        long huge = Long.MAX_VALUE / 2;
        long stacks = m.stacksForVolume(huge);
        assertTrue(stacks >= 0, "超大数据不得回绕成负数: " + stacks);
        long volume = m.volumeForStacks(Long.MAX_VALUE / 4);
        assertTrue(volume >= 0, "超大数据不得回绕成负数: " + volume);
        // 负数/零输入一律 0
        assertEquals(0L, m.stacksForVolume(0L));
        assertEquals(0L, m.stacksForVolume(-123L));
        assertEquals(0L, m.volumeForStacks(0L));
        assertEquals(0L, m.volumeForStacks(-5L));
    }

    @Test
    void constructorRejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> new BulkMaterial(Items.SAND, 0, 0, false));
        assertThrows(IllegalArgumentException.class, () -> new BulkMaterial(Items.SAND, 4, -1, false));
        assertThrows(IllegalArgumentException.class, () -> new BulkMaterial(Items.SAND, 4, 101, false));
        assertThrows(IllegalArgumentException.class, () -> new BulkMaterial(null, 4, 0, false));
    }

    // ---------------- 注册表 ----------------

    @Test
    void registryRoundTripAndOverwrite() {
        BulkMaterial m = new BulkMaterial(Items.SAND, 4, 80, false);
        BulkMaterialRegistry.register(m);
        assertTrue(BulkMaterialRegistry.isBulk(Items.SAND));
        assertNotNull(BulkMaterialRegistry.get(Items.SAND));
        assertEquals(80, BulkMaterialRegistry.get(Items.SAND).granularity());
        assertEquals(1, BulkMaterialRegistry.size());

        // 后者覆盖前者
        BulkMaterial replaced = new BulkMaterial(Items.SAND, 8, 10, false);
        BulkMaterialRegistry.register(replaced);
        assertEquals(1, BulkMaterialRegistry.size(), "同一物品不应产生两条");
        assertEquals(8, BulkMaterialRegistry.get(Items.SAND).stacksPerCubicMeter(), "应被覆盖");

        // 未注册的物品返回 null
        assertNull(BulkMaterialRegistry.get(Items.DIAMOND));
        assertFalse(BulkMaterialRegistry.isBulk(Items.DIAMOND));
        assertNull(BulkMaterialRegistry.get(null));

        // 注册 null 无副作用
        BulkMaterialRegistry.register(null);
        assertEquals(1, BulkMaterialRegistry.size());
    }

    // ---------------- 结拱状态机 ----------------

    @Test
    void humidityTriggersArchOnlyForSensitiveMaterials() {
        BulkMaterial wetSensitive = new BulkMaterial(Items.SAND, 4, 10, true);
        BulkMaterial dryInsensitive = new BulkMaterial(Items.SAND, 4, 10, false);

        ArchState a = new ArchState();
        assertFalse(a.update(wetSensitive, ArchState.HUMIDITY_THRESHOLD), "阈值处不算超");
        assertTrue(a.update(wetSensitive, ArchState.HUMIDITY_THRESHOLD + 1), "超阈值应结拱");
        assertEquals(ArchState.Cause.HUMIDITY, a.cause());
        assertFalse(a.canDischarge(), "堵了就不能出料");

        ArchState b = new ArchState();
        assertFalse(b.update(dryInsensitive, 99), "不敏感物料再潮也不因湿度结拱");
        assertFalse(b.jammed());
    }

    @Test
    void fineGranularityTriggersArch() {
        BulkMaterial powder = new BulkMaterial(Items.SAND, 4, ArchState.GRANULARITY_THRESHOLD, false);
        ArchState a = new ArchState();
        assertTrue(a.update(powder, 0), "粒度达到阈值即结拱（哪怕环境干燥）");
        assertEquals(ArchState.Cause.GRANULARITY, a.cause());

        BulkMaterial coarse = new BulkMaterial(Items.GRAVEL, 4, ArchState.GRANULARITY_THRESHOLD - 1, false);
        ArchState b = new ArchState();
        assertFalse(b.update(coarse, 0), "粒度低于阈值不结拱");
    }

    @Test
    void vibratorAndManualClearUnjamButDoNotAutoClear() {
        BulkMaterial wet = new BulkMaterial(Items.SAND, 4, 10, true);
        ArchState a = new ArchState();
        assertTrue(a.update(wet, 90));

        // 已堵塞后 update 不会自动解开（否则振动器毫无意义）
        assertTrue(a.update(wet, 0), "堵塞态必须靠振动器/人工清，update 不自动解开");
        assertTrue(a.jammed());

        assertTrue(a.vibrate(), "振动器应能清除堵塞");
        assertFalse(a.jammed());
        assertTrue(a.canDischarge(), "疏通后应可出料");
        assertFalse(a.vibrate(), "没堵时振动器不该报「清掉了」");

        // 人工疏通同理
        assertTrue(a.update(wet, 90));
        assertTrue(a.clearManually(), "人工疏通应能清除堵塞");
        assertFalse(a.jammed());
    }

    // ---------------- 守恒 ----------------

    @Test
    void jamStopsDischargeButConservesTotal() {
        BulkMaterial wet = new BulkMaterial(Items.SAND, 4, 10, true);
        BulkStore store = new BulkStore();
        store.fill(64);
        assertEquals(64, store.stacks());

        // 未堵时正常出料
        assertEquals(10, store.discharge(10), "未堵应能出 10");
        assertEquals(54, store.stacks());

        // 结拱：出料恒为 0，总量不变
        assertTrue(store.arch().update(wet, 90));
        assertEquals(0, store.discharge(100), "堵塞期间不得出料");
        assertEquals(54, store.stacks(), "堵塞期间总量不变（守恒）");

        // 疏通后恢复出料
        assertTrue(store.arch().vibrate());
        long taken = store.discharge(100);
        assertEquals(54, taken, "疏通后应把剩下的 54 全出");
        assertEquals(0, store.stacks());
    }

    @Test
    void totalIsConservedAcrossAnyOperationSequence() {
        BulkMaterial dry = new BulkMaterial(Items.SAND, 4, 10, false);
        BulkStore store = new BulkStore();
        store.fill(30);
        long total = 30;

        long produced = 0;
        produced += store.discharge(7);
        store.fill(12);
        total += 12;
        store.arch().update(dry, 99);          // 不敏感，不堵
        produced += store.discharge(5);
        store.fill(3);
        total += 3;
        produced += store.discharge(1000);      // 超过存量，只能出到空

        assertEquals(0, store.stacks(), "已被取空");
        assertEquals(total, produced, "守恒：累计入库 == 累计出料 + 剩余");
        assertEquals(total, produced + store.stacks(), "守恒式");
    }
}
