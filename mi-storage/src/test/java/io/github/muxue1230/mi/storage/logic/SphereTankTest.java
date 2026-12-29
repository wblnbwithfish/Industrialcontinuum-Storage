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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SphereTankTest extends McTestBase {
    private static SphereTank tank() {
        return new SphereTank(SphereTank.capacityOf(9));
    }

    private static TemperedFluid fluid(long amount, double bar, int temp, PurityGrade purity) {
        return new TemperedFluid(Fluids.WATER, amount, temp, Units.bar(bar), purity);
    }

    @Test
    void capacityComesFromSphereInterior() {
        SphereTank tank = tank();
        assertEquals(123_000L, tank.capacity(), "d=9 → 123 m³ → 123000 mB");
        assertEquals(925_000L, SphereTank.capacityOf(15), "d=15 → 925 m³");
        assertThrows(IllegalArgumentException.class, () -> new SphereTank(0));
    }

    @Test
    void overpressureRupturesTankVentsContentsAndRequiresRepair() {
        SphereTank tank = tank();
        TemperedFluid normal = fluid(1000, 1.2, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY);
        assertEquals(1000, tank.receive(normal, false), "低于安全阀设定压力可正常进料");
        assertEquals(1000, tank.amount());
        assertEquals(1.2, tank.pressureBar(), 1e-6, "罐压为进料压力");
        assertTrue(!tank.ruptured());

        TemperedFluid over = fluid(1000, SphereTank.MAX_PRESSURE_BAR + 0.1, Temperature.AMBIENT,
                TemperedFluid.DEFAULT_PURITY);
        // 模拟超压不损毁
        assertEquals(0, tank.receive(over, true), "模拟超压拒收且不损毁");
        assertTrue(!tank.ruptured(), "模拟不改变损毁态");
        assertEquals(1000, tank.amount());

        assertEquals(0, tank.receive(over, false), "超过设计压力上限拒收");
        assertTrue(tank.ruptured(), "超压损毁");
        assertTrue(tank.isEmpty(), "损毁后罐内清空");
        assertEquals(1000, tank.vented(), "罐内原有 1000 全部泄放计入 vented");
        assertEquals(0, tank.receive(normal, false), "损毁态拒收一切来料");
        assertTrue(tank.drain(100, false).isEmpty(), "损毁态无料可出");

        // 修复后恢复可用
        assertTrue(tank.repair(), "修复损毁");
        assertTrue(!tank.ruptured());
        assertTrue(!tank.repair(), "未损毁时 repair 返回 false");
        assertEquals(1000, tank.receive(normal, false), "修复后可正常进料");
        assertEquals(1000, tank.amount());
    }

    @Test
    void safetyValveVentsWhenIncomingAboveValveSetPressure() {
        SphereTank tank = tank();
        TemperedFluid high = fluid(1000, SphereTank.SAFETY_VALVE_BAR + 0.1, Temperature.AMBIENT,
                TemperedFluid.DEFAULT_PURITY);
        assertEquals(1000, tank.receive(high, false), "阀起跳仍收下进料量");
        assertEquals(100, tank.vented(), "安全阀泄放 10% = 100 mB");
        assertEquals(900, tank.amount(), "实存 900 mB");
        assertEquals(SphereTank.SAFETY_VALVE_BAR, tank.pressureBar(), 1e-6, "罐压封顶在安全阀设定压力");
        assertEquals(900, tank.stored().amount());
    }

    @Test
    void normalReceiveMixesTemperaturePurityAndSingleFluid() {
        SphereTank tank = tank();
        tank.receive(fluid(1000, 1.0, Temperature.AMBIENT, PurityGrade.HIGH), false);
        int cold = Temperature.ofCelsius(-80.0);
        tank.receive(fluid(3000, 1.0, cold, PurityGrade.INDUSTRIAL), false);
        assertEquals(4000, tank.amount());
        assertEquals(PurityGrade.INDUSTRIAL, tank.purity(), "纯度取低");
        int expected = (int) Math.round((Temperature.AMBIENT + 3.0 * cold) / 4.0);
        assertEquals(expected, tank.temperature(), "温度按存量加权");

        assertEquals(0, tank.receive(new TemperedFluid(Fluids.LAVA, 100, Temperature.AMBIENT,
                Units.bar(1.0), PurityGrade.HIGH), false), "不同流体拒收");
        assertEquals(4000, tank.amount());
    }

    @Test
    void overflowCountedAndSimulationDoesNotMutate() {
        SphereTank small = new SphereTank(1000);
        assertEquals(600, small.receive(fluid(600, 1.0, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false));
        long accepted = small.receive(fluid(800, 1.0, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false);
        assertEquals(400, accepted, "只收到容量上限");
        assertEquals(1000, small.amount());
        assertEquals(400, small.overflowed(), "超出部分计入 overflowed");

        long ventedBefore = small.vented();
        long overflowBefore = small.overflowed();
        assertEquals(0, small.receive(fluid(100, SphereTank.SAFETY_VALVE_BAR + 0.2, Temperature.AMBIENT,
                TemperedFluid.DEFAULT_PURITY), true), "满罐模拟接收 0");
        assertEquals(ventedBefore, small.vented(), "模拟不泄放");
        assertEquals(overflowBefore, small.overflowed(), "模拟不记溢出");
    }

    @Test
    void drainUsesStoredPressureAndResetsWhenEmpty() {
        SphereTank tank = tank();
        tank.receive(fluid(5000, 1.2, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false);
        TemperedFluid preview = tank.drain(1000, true);
        assertEquals(1000, preview.amount());
        assertEquals(1.2, preview.pressure() / (double) Units.bar(1.0), 1e-6, "输出压力为罐内记录压力");
        assertEquals(5000, tank.amount(), "模拟不改存量");

        TemperedFluid taken = tank.take(2000);
        assertEquals(2000, taken.amount());
        assertEquals(3000, tank.amount());
        assertEquals(3000, tank.take(10_000).amount(), "取尽剩余");
        assertTrue(tank.isEmpty());
        assertEquals(Units.ATMOSPHERE_PA / (double) Units.bar(1.0), tank.pressureBar(), 1e-6,
                "空罐压力回到常压");
        assertTrue(tank.take(100).isEmpty());
    }

    @Test
    void shrinkKeepsOverflowAndBlocksInputUntilDrained() {
        SphereTank big = tank();
        big.receive(fluid(120_000, 1.0, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false);
        CompoundTag saved = big.save();

        SphereTank small = new SphereTank(100_000);
        small.loadKeepingOverflow(saved);
        assertEquals(120_000, small.amount(), "容量缩到 100000 仍保留 120000 存量");
        assertEquals(0, small.receive(fluid(500, 1.0, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false),
                "超容量期间拒收新料");
        assertEquals(120_000, small.amount(), "拒收后存量不变");
        assertEquals(120_000, small.take(120_000).amount(), "超容量存量可全部抽出");
        assertTrue(small.isEmpty());
        assertEquals(500, small.receive(fluid(500, 1.0, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false),
                "清空后按新容量收料");
        assertEquals(500, small.amount());

        SphereTank clamped = new SphereTank(100_000);
        clamped.load(saved);
        assertEquals(100_000, clamped.amount(), "普通读档仍夹到容量上限");
    }

    @Test
    void saveLoadRoundTripsContentsPressureAndCounters() {
        SphereTank tank = tank();
        tank.receive(fluid(5000, SphereTank.SAFETY_VALVE_BAR + 0.1, Temperature.ofCelsius(-30.0),
                PurityGrade.HIGH), false);
        CompoundTag saved = tank.save();

        SphereTank loaded = tank();
        loaded.load(saved);
        assertEquals(tank.amount(), loaded.amount());
        assertEquals(tank.temperature(), loaded.temperature());
        assertEquals(tank.purity(), loaded.purity());
        assertEquals(tank.pressurePa(), loaded.pressurePa());
        assertEquals(tank.vented(), loaded.vented());
        assertEquals(tank.overflowed(), loaded.overflowed());
        assertEquals(tank.ruptured(), loaded.ruptured(), "读档保留损毁态");

        // 损毁态存读档
        SphereTank broken = tank();
        broken.receive(fluid(500, 1.0, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false);
        broken.receive(fluid(100, SphereTank.MAX_PRESSURE_BAR + 0.2, Temperature.AMBIENT,
                TemperedFluid.DEFAULT_PURITY), false);
        assertTrue(broken.ruptured());
        CompoundTag brokenTag = broken.save();
        SphereTank loadedBroken = tank();
        loadedBroken.load(brokenTag);
        assertTrue(loadedBroken.ruptured(), "读档恢复损毁态");
        assertEquals(500, loadedBroken.vented(), "读档恢复损毁泄放量");
        assertEquals(0, loadedBroken.receive(fluid(100, 1.0, Temperature.AMBIENT,
                TemperedFluid.DEFAULT_PURITY), false), "读档后仍拒收");
    }
}
