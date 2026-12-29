package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtmosphericTankTest extends McTestBase {
    private static final long RATING = Units.bar(AtmosphericTank.DEFAULT_MAX_PRESSURE_BAR);

    private static AtmosphericTank tank(long m3) {
        return new AtmosphericTank(AtmosphericTank.capacityOf(m3), RATING);
    }

    private static TemperedFluid water(long amount) {
        return new TemperedFluid(Fluids.WATER, amount, Temperature.AMBIENT);
    }

    @Test
    void capacityClampsVolumeAndConvertsCubicMeters() {
        assertEquals(100 * Units.CUBIC_METER_MB, AtmosphericTank.capacityOf(1), "低于下限夹到 100 m³");
        assertEquals(500 * Units.CUBIC_METER_MB, AtmosphericTank.capacityOf(500));
        assertEquals(3000 * Units.CUBIC_METER_MB, AtmosphericTank.capacityOf(9000), "高于上限夹到 3000 m³");
        assertEquals(500_000L, AtmosphericTank.capacityOf(500), "1 m³ = 1000 mB");
    }

    @Test
    void receiveStoresSingleFluidAndRejectsOtherFluid() {
        AtmosphericTank tank = tank(500);
        long accepted = tank.receive(water(4000), false);
        assertEquals(4000, accepted);
        assertEquals(4000, tank.amount());
        assertFalse(tank.isEmpty());
        assertEquals(Fluids.WATER, tank.stored().fluid());
        assertEquals(Units.ATMOSPHERE_PA, tank.stored().pressure(), "常压罐储存压力恒为 1 atm");

        long rejected = tank.receive(new TemperedFluid(Fluids.LAVA, 1000, Temperature.AMBIENT), false);
        assertEquals(0, rejected, "不同流体拒收");
        assertEquals(4000, tank.amount());

        // 模拟只算不落
        assertEquals(1000, tank.receive(water(1000), true));
        assertEquals(4000, tank.amount(), "模拟不得改变存量");
    }

    @Test
    void mixingAveragesTemperatureAndKeepsLowerPurity() {
        AtmosphericTank tank = tank(500);
        TemperedFluid hot = new TemperedFluid(Fluids.WATER, 1000, Temperature.ofCelsius(80), Units.ATMOSPHERE_PA, PurityGrade.HIGH);
        TemperedFluid cold = new TemperedFluid(Fluids.WATER, 3000, Temperature.ofCelsius(20), Units.ATMOSPHERE_PA, PurityGrade.INDUSTRIAL);
        assertEquals(1000, tank.receive(hot, false));
        assertEquals(3000, tank.receive(cold, false));
        assertEquals(4000, tank.amount());
        assertEquals(Temperature.ofCelsius(35), tank.temperature(), "按量加权平均 (80*1000+20*3000)/4000=35℃");
        assertEquals(PurityGrade.INDUSTRIAL, tank.purity(), "混合后取较低纯度");
    }

    @Test
    void overpressureRejectsAndCounts() {
        AtmosphericTank tank = tank(500);
        TemperedFluid high = new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT, RATING + 1, TemperedFluid.DEFAULT_PURITY);
        assertEquals(0, tank.receive(high, false), "高于额定压力拒收");
        assertEquals(1, tank.overpressureRejects());
        assertTrue(tank.isEmpty());

        // 模拟模式不记超压计数
        assertEquals(0, tank.receive(high, true));
        assertEquals(1, tank.overpressureRejects());

        // 恰好等于额定压力可收
        TemperedFluid atLimit = high.withPressure(RATING);
        assertEquals(1000, tank.receive(atLimit, false));
    }

    @Test
    void overflowWithoutBermSpillsAndWithBermIsContained() {
        AtmosphericTank open = new AtmosphericTank(1000, RATING);
        assertEquals(1000, open.receive(water(1500), false), "只收下剩余容量 1000");
        assertEquals(1000, open.amount());
        assertEquals(500, open.overflowed());
        assertEquals(500, open.spilled(), "无防火堤：溢出计入外泄");
        assertEquals(0, open.containedSpills());
        open.clearSpilled();
        assertEquals(0, open.spilled());
        assertEquals(500, open.overflowed(), "清账只清待外泄量");

        AtmosphericTank diked = new AtmosphericTank(1000, RATING);
        diked.setContained(true);
        assertTrue(diked.contained());
        assertEquals(1000, diked.receive(water(1500), false));
        assertEquals(500, diked.overflowed());
        assertEquals(0, diked.spilled(), "有防火堤：不外泄");
        assertEquals(500, diked.containedSpills(), "被防火堤拦下");
    }

    @Test
    void drainAndTakeRespectSimulationAndResetOnEmpty() {
        AtmosphericTank tank = tank(500);
        tank.receive(water(2000), false);

        TemperedFluid preview = tank.drain(500, true);
        assertEquals(500, preview.amount());
        assertEquals(2000, tank.amount(), "模拟抽取不改变存量");

        TemperedFluid taken = tank.take(800);
        assertEquals(800, taken.amount());
        assertEquals(1200, tank.amount());
        assertEquals(1200, tank.drain(5000, false).amount());
        assertTrue(tank.isEmpty());
        assertEquals(TemperedFluid.EMPTY, tank.stored());
        assertEquals(TemperedFluid.EMPTY, tank.take(100), "空罐抽不出东西");
    }

    @Test
    void saveAndLoadRoundTripAndClampAmountToCapacity() {
        AtmosphericTank tank = tank(500);
        TemperedFluid hot = new TemperedFluid(Fluids.WATER, 3000, Temperature.ofCelsius(60), Units.ATMOSPHERE_PA, PurityGrade.CRUDE);
        tank.receive(hot, false);
        tank.setContained(true);
        TemperedFluid overflow = new TemperedFluid(Fluids.WATER, 1_000_000, Temperature.ofCelsius(60),
                Units.ATMOSPHERE_PA, PurityGrade.CRUDE);
        tank.receive(overflow, false); // 溢出（同温同纯度，不改变罐内温度）
        tank.receive(new TemperedFluid(Fluids.WATER, 10, Temperature.AMBIENT, RATING + 5, PurityGrade.CRUDE), false);

        CompoundTag tag = tank.save();
        AtmosphericTank loaded = tank(500);
        loaded.load(tag);
        assertEquals(tank.amount(), loaded.amount());
        assertEquals(Fluids.WATER, loaded.stored().fluid());
        assertEquals(Temperature.ofCelsius(60), loaded.temperature());
        assertEquals(PurityGrade.CRUDE, loaded.purity());
        assertTrue(loaded.contained());
        assertEquals(tank.overflowed(), loaded.overflowed());
        assertEquals(tank.containedSpills(), loaded.containedSpills());
        assertEquals(0, loaded.spilled(), "有防火堤时没有外泄");
        assertEquals(1, loaded.overpressureRejects());

        // 容量变小后读档：存量夹到新容量
        AtmosphericTank smaller = tank(100);
        smaller.load(tag);
        assertEquals(smaller.capacity(), smaller.amount());
    }

    @Test
    void loadKeepingOverflowPreservesContentsAndBlocksInput() {
        AtmosphericTank big = tank(500);
        big.receive(water(400_000), false);
        CompoundTag tag = big.save();

        AtmosphericTank small = tank(100);
        small.loadKeepingOverflow(tag);
        assertEquals(400_000, small.amount(), "容量调小后读档保留全部存量");
        assertEquals(0, small.receive(water(1000), false), "超容量期间拒收新料");
        assertEquals(400_000, small.amount(), "拒收后存量不变");
        assertEquals(400_000, small.drain(500_000, false).amount(), "超容量存量可全部抽出");
        assertTrue(small.isEmpty());
        assertEquals(1000, small.receive(water(1000), false), "清空后按新容量收料");
    }
}
