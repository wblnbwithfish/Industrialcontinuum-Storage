package io.github.muxue1230.mi.storage.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 数值三档预设（BalancePreset）单测：解析 / RAW 与 BALANCED 差异 / 自定义标记 / 数值合法。 */
class BalancePresetTest {

    @Test
    void parsesIdsCaseInsensitivelyWithFallback() {
        assertEquals(BalancePreset.RAW, BalancePreset.byId("raw", BalancePreset.BALANCED));
        assertEquals(BalancePreset.BALANCED, BalancePreset.byId(" BALANCED ", BalancePreset.RAW));
        assertEquals(BalancePreset.CUSTOM, BalancePreset.byId("Custom", BalancePreset.BALANCED));
        assertEquals(BalancePreset.BALANCED, BalancePreset.byId("unknown", BalancePreset.BALANCED));
        assertEquals(BalancePreset.BALANCED, BalancePreset.byId(null, BalancePreset.BALANCED));
        assertEquals(BalancePreset.BALANCED, BalancePreset.byId("x", null));
    }

    @Test
    void rawHasHigherLogisticsSpeedAndDropCapThanBalanced() {
        assertEquals(0.1D, BalancePreset.RAW.rollerBlocksPerTick());
        assertEquals(0.1D, BalancePreset.RAW.sorterBlocksPerTick());
        assertEquals(16, BalancePreset.RAW.dropsStacksPerTick());

        assertEquals(0.05D, BalancePreset.BALANCED.rollerBlocksPerTick());
        assertEquals(0.05D, BalancePreset.BALANCED.sorterBlocksPerTick());
        assertEquals(8, BalancePreset.BALANCED.dropsStacksPerTick());
        assertTrue(BalancePreset.RAW.rollerBlocksPerTick() > BalancePreset.BALANCED.rollerBlocksPerTick());
        assertTrue(BalancePreset.RAW.dropsStacksPerTick() > BalancePreset.BALANCED.dropsStacksPerTick());
    }

    @Test
    void capacityAndThroughputMatchDesignValues() {
        for (BalancePreset preset : BalancePreset.values()) {
            assertEquals(54, preset.crateIronSlots(), preset + " 铁箱 54 槽");
            assertEquals(81, preset.crateSteelSlots(), preset + " 钢箱 81 槽");
            assertEquals(108, preset.crateStainlessSlots(), preset + " 不锈钢箱 108 槽");
            assertEquals(200, preset.siloCapacityCubicMeters(), preset + " 料仓 200 m³");
            assertEquals(64, preset.portsItemsPerTick(), preset + " 存取口 64 个/tick");
            assertEquals(1, preset.portsPalletsPerTick(), preset + " 存取口 1 托/tick");
            assertEquals(0, preset.siloHumidityPercent(), preset + " 料仓默认干燥");
            assertEquals(0, preset.yardRainHumidityPercent(), preset + " 堆场雨淋默认关");
            assertEquals(500, preset.atmTankCapacityCubicMeters(), preset + " 常压罐 500 m³");
            assertEquals(1.2D, preset.atmTankMaxPressureBar(), preset + " 常压罐额定 1.2 bar");
            assertEquals(1000, preset.gasHolderCapacityCubicMeters(), preset + " 气柜 1000 m³");
            assertEquals(1.0D, preset.gasHolderPressureBar(), preset + " 气柜设定 1.0 bar");
            assertEquals(2000L, preset.cryoTankCoolingPowerWatts(), preset + " 低温罐保冷 2000 W");
        }
    }

    @Test
    void onlyCustomUsesConfigKeys() {
        assertFalse(BalancePreset.RAW.usesCustomConfig());
        assertFalse(BalancePreset.BALANCED.usesCustomConfig());
        assertTrue(BalancePreset.CUSTOM.usesCustomConfig());
        assertEquals("balanced", BalancePreset.BALANCED.id());
    }

    @Test
    void valuesAreInSaneRanges() {
        for (BalancePreset preset : BalancePreset.values()) {
            assertTrue(preset.crateIronSlots() < preset.crateSteelSlots()
                    && preset.crateSteelSlots() < preset.crateStainlessSlots(), preset + " 箱容量应递增");
            assertTrue(preset.rollerBlocksPerTick() > 0 && preset.rollerBlocksPerTick() <= 1.0D);
            assertTrue(preset.sorterBlocksPerTick() > 0 && preset.sorterBlocksPerTick() <= 1.0D);
            assertTrue(preset.dropsStacksPerTick() >= 1);
            assertTrue(preset.siloHumidityPercent() >= 0 && preset.siloHumidityPercent() <= 100);
            assertTrue(preset.yardRainHumidityPercent() >= 0 && preset.yardRainHumidityPercent() <= 100);
            assertTrue(preset.cryoTankCoolingPowerWatts() >= 0L);
        }
    }
}
