package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.VoltageTier;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CryoTankTest extends McTestBase {
    private static final double RATE = CryoTank.DEFAULT_BOIL_OFF_PERMILLE_PER_SECOND;

    private static CryoTank tank(long m3) {
        return new CryoTank(CryoTank.capacityOf(m3), RATE);
    }

    private static TemperedFluid fluid(long amount, int temp, PurityGrade purity) {
        return new TemperedFluid(Fluids.WATER, amount, temp, Units.ATMOSPHERE_PA, purity);
    }

    @Test
    void capacityClampsVolumeAndConvertsCubicMeters() {
        assertEquals(200 * Units.CUBIC_METER_MB, CryoTank.capacityOf(1), "低于下限夹到 200 m³");
        assertEquals(500 * Units.CUBIC_METER_MB, CryoTank.capacityOf(500));
        assertEquals(2000 * Units.CUBIC_METER_MB, CryoTank.capacityOf(9000), "高于上限夹到 2000 m³");
        assertEquals(1_000_000L, CryoTank.capacityOf(1000), "1 m³ = 1000 mB");
    }

    @Test
    void receiveStoresSingleFluidAndWeightsTemperatureAndPurity() {
        CryoTank tank = tank(500);
        assertEquals(4000, tank.receive(fluid(4000, Temperature.AMBIENT, PurityGrade.HIGH), false));
        int cold = Temperature.ofCelsius(-100.0);
        assertEquals(4000, tank.receive(fluid(4000, cold, PurityGrade.INDUSTRIAL), false),
                "同种流体可继续进料");
        assertEquals(8000, tank.amount());
        assertEquals(PurityGrade.INDUSTRIAL, tank.purity(), "纯度取低");
        int expectedTemp = (int) Math.round((Temperature.AMBIENT + (double) cold) / 2.0);
        assertEquals(expectedTemp, tank.temperature(), "温度按存量加权");
        assertEquals(Units.ATMOSPHERE_PA, tank.stored().pressure(), "罐内按常压输出");

        assertEquals(0, tank.receive(new TemperedFluid(Fluids.LAVA, 100, cold,
                Units.ATMOSPHERE_PA, PurityGrade.HIGH), false), "不同流体拒收");
        assertEquals(8000, tank.amount());
    }

    @Test
    void overflowIsCountedAndNotStored() {
        CryoTank tank = new CryoTank(4000, RATE);
        long cap = tank.capacity();
        assertEquals(1000, tank.receive(fluid(1000, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false));
        long excess = 5000;
        long accepted = tank.receive(fluid(excess, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false);
        assertEquals(cap - 1000, accepted, "只收到容量上限");
        assertEquals(cap, tank.amount());
        assertEquals(excess - accepted, tank.overflowed(), "超出部分计入 overflowed");

        long overflowedBefore = tank.overflowed();
        assertEquals(0, tank.receive(fluid(10, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), true),
                "满罐模拟入库接收 0");
        assertEquals(overflowedBefore, tank.overflowed(), "模拟不改变溢出计数");
    }

    @Test
    void tickEvaporatesProportionalAmountAndAccumulatesCounter() {
        CryoTank tank = tank(500);
        tank.receive(fluid(100_000, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false);
        // 1.0 ‰/s：100,000 mB 每 tick 约蒸发 5 mB（按当前存量比例，逐 tick 略减）
        long evaporated = 0;
        for (int i = 0; i < 20; i++) {
            evaporated += tank.tick();
        }
        assertTrue(evaporated >= 95 && evaporated <= 100, "1 秒（20 tick）应蒸发约 100 mB，实际=" + evaporated);
        assertEquals(100_000 - evaporated, tank.amount(), "存量 = 初始 - 蒸发量");
        assertEquals(evaporated, tank.boiledOff(), "蒸发计数与损耗一致");

        long beforeSecond = tank.amount();
        for (int i = 0; i < 20; i++) {
            tank.tick();
        }
        assertTrue(tank.amount() < beforeSecond, "继续蒸发按当前存量计算");
        assertEquals(100_000 - tank.amount(), tank.boiledOff(), "累计蒸发 = 初始 - 当前存量");
    }

    @Test
    void smallAmountsUseAccumulatorAndNeverGoNegative() {
        CryoTank tank = new CryoTank(CryoTank.capacityOf(200), 1.0);
        tank.receive(fluid(1, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false);
        // 1 mB 每 tick 蒸发 1 * 1000 / 20,000,000 = 0.00005 mB → 需要 20,000 tick 才蒸发完
        for (int i = 0; i < 100; i++) {
            assertEquals(0, tank.tick(), "不足 1 mB 的损耗先记在累加器");
        }
        assertEquals(1, tank.amount(), "存量不应被取整抹掉");
        long total = 0;
        for (int i = 0; i < 20_000; i++) {
            total += tank.tick();
        }
        assertEquals(1, total, "累加器最终把 1 mB 蒸发掉");
        assertTrue(tank.isEmpty(), "蒸发完存量归零后罐体清空");
        assertEquals(0, tank.tick(), "空罐 tick 返回 0");
    }

    @Test
    void zeroBoilOffPreservesContents() {
        CryoTank tank = new CryoTank(CryoTank.capacityOf(200), 0.0);
        tank.receive(fluid(5000, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false);
        for (int i = 0; i < 100; i++) {
            assertEquals(0, tank.tick());
        }
        assertEquals(5000, tank.amount());
        assertEquals(0, tank.boiledOff());
    }

    @Test
    void drainRespectsMaxAndResetsWhenEmpty() {
        CryoTank tank = tank(500);
        tank.receive(fluid(1000, Temperature.AMBIENT, TemperedFluid.DEFAULT_PURITY), false);
        TemperedFluid preview = tank.drain(400, true);
        assertEquals(400, preview.amount(), "模拟抽取不改存量");
        assertEquals(1000, tank.amount());

        TemperedFluid taken = tank.take(400);
        assertEquals(400, taken.amount());
        assertEquals(600, tank.amount());
        assertEquals(600, tank.take(10_000).amount(), "取尽剩余");
        assertTrue(tank.isEmpty());
        assertTrue(tank.take(100).isEmpty(), "空罐取不出");
        assertEquals(0, tank.tick(), "空罐无蒸发");
    }

    @Test
    void saveLoadRoundTripsContentsCountersAndAccumulator() {
        CryoTank tank = tank(500);
        tank.receive(fluid(10_000, Temperature.ofCelsius(-120.0), PurityGrade.HIGH), false);
        for (int i = 0; i < 7; i++) {
            tank.tick();
        }
        CompoundTag saved = tank.save();

        CryoTank loaded = tank(500);
        loaded.load(saved);
        assertEquals(tank.amount(), loaded.amount());
        assertEquals(tank.temperature(), loaded.temperature());
        assertEquals(tank.purity(), loaded.purity());
        assertEquals(tank.boiledOff(), loaded.boiledOff());
        assertEquals(tank.overflowed(), loaded.overflowed());
        for (int i = 0; i < 10; i++) {
            assertEquals(tank.tick(), loaded.tick(), "读档后蒸发轨迹一致（累加器一并恢复）");
        }
        assertEquals(tank.amount(), loaded.amount());
        assertEquals(tank.boiledOff(), loaded.boiledOff());
    }

    @Test
    void loadKeepingOverflowPreservesContentsAndBlocksInput() {
        CryoTank big = tank(500);
        big.receive(fluid(400_000, Temperature.ofCelsius(-120.0), PurityGrade.HIGH), false);
        CompoundTag tag = big.save();

        CryoTank small = tank(200);
        small.loadKeepingOverflow(tag);
        assertEquals(400_000, small.amount(), "容量调小后读档保留全部存量");
        assertEquals(0, small.receive(fluid(1000, Temperature.AMBIENT, PurityGrade.HIGH), false),
                "超容量期间拒收新料");
        assertEquals(400_000, small.amount(), "拒收后存量不变");
        assertEquals(400_000, small.drain(500_000, false).amount(), "超容量存量可全部抽出");
        assertTrue(small.isEmpty());
        assertEquals(1000, small.receive(fluid(1000, Temperature.AMBIENT, PurityGrade.HIGH), false),
                "清空后按新容量收料");
    }

    @Test
    void invalidArgumentsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new CryoTank(0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> new CryoTank(1000, -0.1));
        assertThrows(IllegalArgumentException.class, () -> new CryoTank(1000, 1.0, -1L, 2000L));
        assertThrows(IllegalArgumentException.class, () -> new CryoTank(1000, 1.0, 25000L, -1L));
    }

    @Test
    void activeCoolingSuppressesBoilOffAndConsumesJoulesViaEnergyPort() {
        // 默认常量核对：25 kJ 缓冲、LV 2 kW（100 J/tick）
        CryoTank defaults = tank(200);
        assertEquals(25000L, CryoTank.DEFAULT_ENERGY_CAPACITY_JOULES);
        assertEquals(2000L, CryoTank.DEFAULT_COOLING_POWER_WATTS);
        assertEquals(25000L, defaults.energyCapacityJoules());
        assertEquals(2000L, defaults.coolingPowerWatts());
        assertEquals(Units.energyFor(2000L, 1L), defaults.coolingEnergyPerTick());
        assertEquals(100L, defaults.coolingEnergyPerTick());

        // 小功率（1..19 W）不会退化为 0 J/tick 免费保冷
        CryoTank tinyPower = new CryoTank(CryoTank.capacityOf(200), RATE, 1000L, 10L);
        assertEquals(1L, tinyPower.coolingEnergyPerTick(), "10 W 应向上夹至至少 1 J/tick");

        CryoTank tank = new CryoTank(CryoTank.capacityOf(200), RATE, 1000L, 2000L);
        assertEquals(EnergyMedium.ELECTRIC, tank.medium());
        assertEquals(VoltageTier.LV, tank.tier());
        assertEquals(CurrentType.ANY, tank.currentType());
        assertEquals(1000L, tank.energyCapacityJoules());
        assertEquals(1000L, tank.acceptable());
        assertEquals(0L, tank.available());
        assertEquals(0L, tank.extract(100L, false), "低温储罐能源端口仅接收不输出");
        assertEquals(100L, tank.coolingEnergyPerTick());
        assertEquals(0L, tank.energyStoredJoules());
        assertFalse(tank.activeCooling());

        // insert 容量与 simulate 校验
        assertEquals(0L, tank.insert(0L, false));
        assertEquals(0L, tank.insert(-50L, false));
        assertEquals(600L, tank.insert(600L, true), "模拟充能不改焦耳缓冲");
        assertEquals(0L, tank.energyStoredJoules());
        assertEquals(1000L, tank.acceptable());
        assertEquals(600L, tank.insert(600L, false));
        assertEquals(400L, tank.acceptable());
        assertEquals(400L, tank.insert(600L, false), "超出能量上限部分截断");
        assertEquals(1000L, tank.energyStoredJoules());
        assertEquals(0L, tank.acceptable());
        assertEquals(0L, tank.insert(10L, false), "满电不再接收");

        // 空罐有电也不耗能，且 activeCooling == false
        tank.setEnergyStoredJoules(250L);
        assertEquals(0L, tank.tick());
        assertEquals(250L, tank.energyStoredJoules(), "空罐保冷耗能为 0");
        assertFalse(tank.activeCooling());

        // 非空罐能量足够时每 tick 耗 coolingEnergyPerTick (100 J) 并完全抑制蒸发
        assertEquals(100_000L, tank.receive(fluid(100_000, Temperature.ofCelsius(-150.0), PurityGrade.HIGH), false));
        assertEquals(0L, tank.tick());
        assertEquals(150L, tank.energyStoredJoules());
        assertTrue(tank.activeCooling());
        assertEquals(0L, tank.boiledOff());
        assertEquals(100_000L, tank.amount());

        assertEquals(0L, tank.tick());
        assertEquals(50L, tank.energyStoredJoules());
        assertTrue(tank.activeCooling());
        assertEquals(0L, tank.boiledOff());

        // 能量跌破 coolingEnergyPerTick 后停止主动保冷并恢复蒸发
        long boiledAfterPowerLoss = 0;
        for (int i = 0; i < 20; i++) {
            boiledAfterPowerLoss += tank.tick();
        }
        assertFalse(tank.activeCooling(), "能量不足时关闭主动保冷");
        assertEquals(50L, tank.energyStoredJoules(), "不足单 tick 耗能时不扣能");
        assertTrue(boiledAfterPowerLoss > 0, "断电后恢复蒸发");
        assertEquals(boiledAfterPowerLoss, tank.boiledOff());
        assertEquals(100_000 - boiledAfterPowerLoss, tank.amount());

        // coolingPowerWatts == 0 禁用主动保冷
        CryoTank disabled = new CryoTank(CryoTank.capacityOf(200), RATE, 1000L, 0L);
        assertEquals(0L, disabled.coolingEnergyPerTick());
        assertEquals(1000L, disabled.insert(1000L, false));
        assertEquals(100_000L, disabled.receive(fluid(100_000, Temperature.ofCelsius(-150.0), PurityGrade.HIGH), false));
        long disabledBoiled = 0;
        for (int i = 0; i < 20; i++) {
            disabledBoiled += disabled.tick();
        }
        assertFalse(disabled.activeCooling());
        assertEquals(1000L, disabled.energyStoredJoules(), "保冷功率配置为 0 时不耗能");
        assertTrue(disabledBoiled > 0, "保冷功率为 0 时按正常蒸发率损耗");
    }

    @Test
    void saveLoadRoundTripsEnergyAndActiveCooling() {
        CryoTank tank = new CryoTank(CryoTank.capacityOf(500), RATE, 1000L, 2000L);
        assertEquals(400_000L, tank.receive(fluid(400_000, Temperature.ofCelsius(-160.0), PurityGrade.HIGH), false));
        assertEquals(500L, tank.insert(500L, false));
        assertEquals(0L, tank.tick());
        assertEquals(400L, tank.energyStoredJoules());
        assertTrue(tank.activeCooling());

        CompoundTag saved = tank.save();

        // 普通读档保留焦耳与主动保冷状态
        CryoTank loaded = new CryoTank(CryoTank.capacityOf(500), RATE, 1000L, 2000L);
        loaded.load(saved);
        assertEquals(400L, loaded.energyStoredJoules());
        assertTrue(loaded.activeCooling());
        assertEquals(400_000L, loaded.amount());

        // 兼容旧 IntTag 存档键 "energy"
        CompoundTag legacyIntTag = new CompoundTag();
        legacyIntTag.putInt("energy", 320);
        CryoTank legacyLoaded = new CryoTank(CryoTank.capacityOf(500), RATE, 1000L, 2000L);
        legacyLoaded.load(legacyIntTag);
        assertEquals(320L, legacyLoaded.energyStoredJoules(), "应兼容旧 IntTag 的 energy 字段");

        // loadKeepingOverflow 保留超容量流体且将焦耳夹到更小容量
        CryoTank smaller = new CryoTank(CryoTank.capacityOf(200), RATE, 200L, 2000L);
        smaller.loadKeepingOverflow(saved);
        assertEquals(400_000L, smaller.amount());
        assertEquals(200L, smaller.energyStoredJoules(), "焦耳缓冲按新容量上限夹紧");
        assertTrue(smaller.activeCooling());

        // coolingPowerWatts == 0 时读档清除 activeCooling
        CryoTank coolingDisabled = new CryoTank(CryoTank.capacityOf(500), RATE, 1000L, 0L);
        coolingDisabled.load(saved);
        assertEquals(400L, coolingDisabled.energyStoredJoules());
        assertFalse(coolingDisabled.activeCooling(), "禁用保冷时读档应清除 activeCooling");

        CryoTank coolingDisabledOverflow = new CryoTank(CryoTank.capacityOf(200), RATE, 200L, 0L);
        coolingDisabledOverflow.loadKeepingOverflow(saved);
        assertEquals(200L, coolingDisabledOverflow.energyStoredJoules());
        assertFalse(coolingDisabledOverflow.activeCooling());

        // 空罐读档即使旧 tag 带有 active_cooling=true 也应清除
        CompoundTag staleEmpty = new CompoundTag();
        staleEmpty.putLong("energy", 300L);
        staleEmpty.putBoolean("active_cooling", true);
        CryoTank emptyLoaded = new CryoTank(CryoTank.capacityOf(500), RATE, 1000L, 2000L);
        emptyLoaded.load(staleEmpty);
        assertTrue(emptyLoaded.isEmpty());
        assertEquals(300L, emptyLoaded.energyStoredJoules());
        assertFalse(emptyLoaded.activeCooling(), "空罐读档应清除 activeCooling");

        CryoTank emptyOverflowLoaded = new CryoTank(CryoTank.capacityOf(500), RATE, 1000L, 2000L);
        emptyOverflowLoaded.loadKeepingOverflow(staleEmpty);
        assertTrue(emptyOverflowLoaded.isEmpty());
        assertEquals(300L, emptyOverflowLoaded.energyStoredJoules());
        assertFalse(emptyOverflowLoaded.activeCooling());
    }

    @Test
    void drainToEmptyResetsActiveCoolingButKeepsEnergyBuffer() {
        CryoTank tank = new CryoTank(CryoTank.capacityOf(200), RATE, 1000L, 2000L);
        tank.receive(fluid(1000, Temperature.ofCelsius(-140.0), PurityGrade.HIGH), false);
        tank.insert(500L, false);
        assertEquals(0L, tank.tick());
        assertEquals(400L, tank.energyStoredJoules());
        assertTrue(tank.activeCooling());

        assertEquals(1000, tank.drain(1000, true).amount(), "模拟抽空不改状态");
        assertTrue(tank.activeCooling());
        assertEquals(400L, tank.energyStoredJoules());

        assertEquals(1000, tank.drain(1000, false).amount());
        assertTrue(tank.isEmpty());
        assertFalse(tank.activeCooling(), "抽空后关闭主动保冷");
        assertEquals(400L, tank.energyStoredJoules(), "抽空流体保留能量缓冲");
        assertEquals(0L, tank.tick());
        assertEquals(400L, tank.energyStoredJoules(), "空罐后续 tick 也不消耗能量缓冲");
    }
}
