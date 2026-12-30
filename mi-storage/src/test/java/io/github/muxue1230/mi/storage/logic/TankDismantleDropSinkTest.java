package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.fluid.VesselSafety;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.multiblock.DropSink;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 覆盖 mi-api 0.9.0 两项流体契约：
 * 1) 四类储罐 dismantle(DropSink) 走 {@link DropSink#fluid(TemperedFluid)} 完整保留温/压/纯度并清空库存；
 * 2) {@link SphereTank} 与 {@link VesselSafety}（FixedValve 1.6 / 1.3 bar / 100‰）随机多步结果完全一致。
 */
class TankDismantleDropSinkTest extends McTestBase {

    private static final class CapturingDropSink implements DropSink {
        final List<TemperedFluid> tempered = new ArrayList<>();
        int legacyFluidCalls;

        @Override
        public void item(ItemStack stack) {}

        @Override
        public void fluid(Fluid fluid, long amount, int temperature) {
            legacyFluidCalls++;
        }

        @Override
        public void fluid(TemperedFluid portion) {
            if (portion != null && !portion.isEmpty()) {
                tempered.add(portion);
            }
        }
    }

    @Test
    void allFourTanksDismantleViaTemperedFluidOverload() {
        int cold = Temperature.ofCelsius(-45.0);

        // 1. 常压储罐
        AtmosphericTank atm = new AtmosphericTank(AtmosphericTank.capacityOf(100), Units.bar(1.2));
        atm.receive(new TemperedFluid(Fluids.WATER, 4500, cold, Units.ATMOSPHERE_PA, PurityGrade.HIGH), false);
        CapturingDropSink atmSink = new CapturingDropSink();
        atm.dismantle(atmSink);
        assertEquals(0, atmSink.legacyFluidCalls, "应调用 TemperedFluid 重载而非旧三参数重载");
        assertEquals(1, atmSink.tempered.size());
        assertEquals(new TemperedFluid(Fluids.WATER, 4500, cold, Units.ATMOSPHERE_PA, PurityGrade.HIGH),
                atmSink.tempered.get(0));
        assertTrue(atm.isEmpty(), "拆罐后常压罐应清空");
        atm.dismantle(atmSink);
        assertEquals(1, atmSink.tempered.size(), "空罐拆罐不应再次发流体");

        // 2. 气柜（保留恒压设定与纯度）
        long holderPa = Units.bar(1.5);
        GasHolder gas = new GasHolder(GasHolder.capacityOf(500), holderPa);
        gas.receive(new TemperedFluid(Fluids.WATER, 3200, Temperature.ofCelsius(60.0), Units.bar(2.0),
                PurityGrade.ELECTRONIC), false);
        CapturingDropSink gasSink = new CapturingDropSink();
        gas.dismantle(gasSink);
        assertEquals(0, gasSink.legacyFluidCalls);
        assertEquals(1, gasSink.tempered.size());
        assertEquals(new TemperedFluid(Fluids.WATER, 3200, Temperature.ofCelsius(60.0), holderPa,
                PurityGrade.ELECTRONIC), gasSink.tempered.get(0));
        assertTrue(gas.isEmpty(), "拆罐后气柜应清空");

        // 3. 低温储罐（保留低温与纯度）
        int cryoTemp = Temperature.ofCelsius(-196.0);
        CryoTank cryo = new CryoTank(CryoTank.capacityOf(200), 1.0);
        cryo.receive(new TemperedFluid(Fluids.WATER, 7000, cryoTemp, Units.ATMOSPHERE_PA, PurityGrade.CRUDE), false);
        CapturingDropSink cryoSink = new CapturingDropSink();
        cryo.dismantle(cryoSink);
        assertEquals(0, cryoSink.legacyFluidCalls);
        assertEquals(1, cryoSink.tempered.size());
        assertEquals(new TemperedFluid(Fluids.WATER, 7000, cryoTemp, Units.ATMOSPHERE_PA, PurityGrade.CRUDE),
                cryoSink.tempered.get(0));
        assertTrue(cryo.isEmpty(), "拆罐后低温罐应清空");

        // 4. 球罐（保留经安全阀封顶后的罐压 1.3 bar 与纯度）
        SphereTank sphere = new SphereTank(SphereTank.capacityOf(9));
        sphere.receive(new TemperedFluid(Fluids.WATER, 5000, cold, Units.bar(1.45), PurityGrade.HIGH), false);
        CapturingDropSink sphereSink = new CapturingDropSink();
        sphere.dismantle(sphereSink);
        assertEquals(0, sphereSink.legacyFluidCalls);
        assertEquals(1, sphereSink.tempered.size());
        assertEquals(new TemperedFluid(Fluids.WATER, 4500, cold, Units.bar(SphereTank.SAFETY_VALVE_BAR),
                PurityGrade.HIGH), sphereSink.tempered.get(0));
        assertTrue(sphere.isEmpty(), "拆罐后球罐应清空");
    }

    @Test
    void sphereTankMatchesVesselSafetyAcrossRandomSteps() {
        long cap = 10_000L;
        SphereTank tank = new SphereTank(cap);
        VesselSafety refSafety = new VesselSafety();
        VesselSafety.FixedValve valve = new VesselSafety.FixedValve(
                Units.bar(SphereTank.MAX_PRESSURE_BAR), Units.bar(SphereTank.SAFETY_VALVE_BAR),
                SphereTank.VENT_PERMILLE);
        TemperedFluid refStock = TemperedFluid.EMPTY;

        Random rng = new Random(20261230L);
        double[] pressures = {0.9, 1.1, 1.3, 1.4, 1.6, 1.75};
        PurityGrade[] purities = PurityGrade.values();

        for (int step = 0; step < 1024; step++) {
            int op = rng.nextInt(10);
            if (op < 6) {
                long amt = 1 + rng.nextInt(4000);
                double bar = pressures[rng.nextInt(pressures.length)];
                int temp = Temperature.ofCelsius(-50 + rng.nextInt(150));
                PurityGrade purity = purities[rng.nextInt(purities.length)];
                boolean sim = rng.nextBoolean();
                TemperedFluid feed = new TemperedFluid(Fluids.WATER, amt, temp, Units.bar(bar), purity);

                long got = tank.receive(feed, sim);
                VesselSafety.Intake intake = refSafety.receive(valve, feed, refStock.amount(), cap, sim);
                if (!sim) {
                    if (intake.action() == VesselSafety.Action.RUPTURE) {
                        refStock = TemperedFluid.EMPTY;
                    } else {
                        refStock = refStock.mix(intake.retained());
                    }
                }
                assertEquals(intake.consumed(), got, "step " + step + " consumed mismatch");
            } else if (op < 8) {
                long want = 1 + rng.nextInt(3000);
                boolean sim = rng.nextBoolean();
                TemperedFluid got = tank.drain(want, sim);
                TemperedFluid expected = (refSafety.ruptured() || refStock.isEmpty())
                        ? TemperedFluid.EMPTY
                        : refStock.withAmount(Math.min(want, refStock.amount()));
                if (!sim && !expected.isEmpty()) {
                    refStock = refStock.withAmount(refStock.amount() - expected.amount());
                }
                assertEquals(expected, got, "step " + step + " drain mismatch");
            } else {
                assertEquals(refSafety.repair(), tank.repair(), "step " + step + " repair mismatch");
            }

            assertEquals(refSafety.ruptured(), tank.ruptured(), "step " + step + " ruptured");
            assertEquals(refSafety.vented(), tank.vented(), "step " + step + " vented");
            assertEquals(refStock.amount(), tank.amount(), "step " + step + " amount");
            if (!refStock.isEmpty()) {
                assertEquals(refStock.pressure(), tank.pressurePa(), "step " + step + " pressure");
                assertEquals(refStock.purity(), tank.purity(), "step " + step + " purity");
                assertEquals(refStock.temperature(), tank.temperature(), "step " + step + " temperature");
            }
        }
    }
}
