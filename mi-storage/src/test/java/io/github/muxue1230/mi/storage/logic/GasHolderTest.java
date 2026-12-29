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

class GasHolderTest extends McTestBase {
    private static final long PRESSURE = Units.bar(GasHolder.DEFAULT_PRESSURE_BAR);

    private static GasHolder holder(long m3) {
        return new GasHolder(GasHolder.capacityOf(m3), PRESSURE);
    }

    private static TemperedFluid gas(long amount, long pressurePa) {
        return new TemperedFluid(Fluids.WATER, amount, Temperature.AMBIENT, pressurePa, TemperedFluid.DEFAULT_PURITY);
    }

    @Test
    void capacityClampsVolumeAndConvertsCubicMeters() {
        assertEquals(500 * Units.CUBIC_METER_MB, GasHolder.capacityOf(1), "低于下限夹到 500 m³");
        assertEquals(1000 * Units.CUBIC_METER_MB, GasHolder.capacityOf(1000));
        assertEquals(5000 * Units.CUBIC_METER_MB, GasHolder.capacityOf(9000), "高于上限夹到 5000 m³");
        assertEquals(1_000_000L, GasHolder.capacityOf(1000), "1 m³ = 1000 mB");
    }

    @Test
    void storedAndOutputStayAtConstantPressure() {
        GasHolder holder = holder(1000);
        long highPressure = Units.bar(3.0);
        assertEquals(4000, holder.receive(gas(4000, highPressure), false));
        assertEquals(PRESSURE, holder.stored().pressure(), "进柜高压气体被稳到设定压力");
        assertEquals(PRESSURE, holder.offer().pressure(), "offer 恒压");
        assertEquals(PRESSURE, holder.take(1000).pressure(), "释放恒压");
        assertEquals(3000, holder.amount());
    }

    @Test
    void lowPressureGasIsRejectedAndCounted() {
        GasHolder holder = holder(1000);
        long low = PRESSURE - 1;
        assertEquals(0, holder.receive(gas(1000, low), false), "低于设定压力拒收");
        assertEquals(1, holder.lowPressureRejects());
        assertTrue(holder.isEmpty());

        assertEquals(0, holder.receive(gas(1000, low), true), "模拟同样拒收");
        assertEquals(1, holder.lowPressureRejects(), "模拟不计数");

        assertEquals(1000, holder.receive(gas(1000, PRESSURE), false), "等于设定压力可收");
        assertEquals(1, holder.lowPressureRejects());
    }

    @Test
    void differentGasIsRejectedAndSimulationDoesNotMutate() {
        GasHolder holder = holder(1000);
        assertEquals(2000, holder.receive(gas(2000, PRESSURE), false));
        long other = holder.receive(new TemperedFluid(Fluids.LAVA, 500, Temperature.AMBIENT, PRESSURE,
                TemperedFluid.DEFAULT_PURITY), false);
        assertEquals(0, other, "不同气体拒收");
        assertEquals(2000, holder.amount());

        assertEquals(1000, holder.receive(gas(1000, PRESSURE), true), "模拟返回可收量");
        assertEquals(2000, holder.amount(), "模拟不改变存量");
        assertEquals(0, holder.vented());
    }

    @Test
    void overfillVentsExcess() {
        GasHolder holder = new GasHolder(1000, PRESSURE);
        assertEquals(1000, holder.receive(gas(1500, PRESSURE), false), "只收下剩余容量 1000");
        assertEquals(1000, holder.amount());
        assertEquals(500, holder.vented(), "满柜超出部分放散");
        assertEquals(0, holder.lowPressureRejects());
    }

    @Test
    void mixingAveragesTemperatureAndKeepsLowerPurity() {
        GasHolder holder = holder(1000);
        TemperedFluid hot = new TemperedFluid(Fluids.WATER, 1000, Temperature.ofCelsius(80), Units.bar(2.0), PurityGrade.HIGH);
        TemperedFluid cold = new TemperedFluid(Fluids.WATER, 3000, Temperature.ofCelsius(20), PRESSURE, PurityGrade.INDUSTRIAL);
        assertEquals(1000, holder.receive(hot, false));
        assertEquals(3000, holder.receive(cold, false));
        assertEquals(Temperature.ofCelsius(35), holder.temperature(), "按量加权平均 (80*1000+20*3000)/4000=35℃");
        assertEquals(PurityGrade.INDUSTRIAL, holder.purity(), "混合取低纯度");
    }

    @Test
    void drainRespectsSimulationAndResetsOnEmpty() {
        GasHolder holder = holder(1000);
        holder.receive(gas(2000, PRESSURE), false);

        TemperedFluid preview = holder.drain(500, true);
        assertEquals(500, preview.amount());
        assertEquals(PRESSURE, preview.pressure());
        assertEquals(2000, holder.amount(), "模拟抽取不改变存量");

        assertEquals(800, holder.take(800).amount());
        assertEquals(1200, holder.amount());
        assertEquals(1200, holder.drain(5000, false).amount());
        assertTrue(holder.isEmpty());
        assertEquals(TemperedFluid.EMPTY, holder.stored());
        assertEquals(TemperedFluid.EMPTY, holder.take(100), "空柜抽不出气体");
    }

    @Test
    void saveAndLoadRoundTripAndClampAmountToCapacity() {
        GasHolder holder = holder(1000);
        holder.receive(new TemperedFluid(Fluids.WATER, 3000, Temperature.ofCelsius(60), Units.bar(2.0), PurityGrade.CRUDE), false);
        holder.receive(gas(2_000_000, PRESSURE), false);
        holder.receive(gas(10, PRESSURE - 1), false);

        CompoundTag tag = holder.save();
        GasHolder loaded = holder(1000);
        loaded.load(tag);
        assertEquals(holder.amount(), loaded.amount());
        assertEquals(Fluids.WATER, loaded.stored().fluid());
        assertEquals(PRESSURE, loaded.stored().pressure(), "读档后仍恒压");
        assertEquals(holder.vented(), loaded.vented());
        assertEquals(1, loaded.lowPressureRejects());

        GasHolder smaller = holder(500);
        smaller.load(tag);
        assertEquals(smaller.capacity(), smaller.amount(), "容量变小后读档夹到新容量");
    }

    @Test
    void loadKeepingOverflowPreservesContentsAndBlocksInput() {
        GasHolder big = holder(1000);
        big.receive(gas(800_000, PRESSURE), false);
        CompoundTag tag = big.save();

        GasHolder small = holder(500);
        small.loadKeepingOverflow(tag);
        assertEquals(800_000, small.amount(), "容量调小后读档保留全部存量");
        assertEquals(0, small.receive(gas(1000, PRESSURE), false), "超容量期间拒收新料");
        assertEquals(800_000, small.amount(), "拒收后存量不变");
        assertEquals(800_000, small.drain(900_000, false).amount(), "超容量存量可全部抽出");
        assertTrue(small.isEmpty());
        assertEquals(1000, small.receive(gas(1000, PRESSURE), false), "清空后按新容量收气");
    }
}
