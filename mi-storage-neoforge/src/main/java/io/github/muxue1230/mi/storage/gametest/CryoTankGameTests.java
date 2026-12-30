package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.storage.logic.CryoTank;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.Map;

/**
 * S3：低温储罐验收。
 *
 * <p>覆盖：方块/能力暴露；单液入库（容量 500 m³ = 500,000 mB）与不同流体拒收；
 * 每 tick 持续蒸发损耗（BOILED_OFF 增长、AMOUNT 减少）；出库按常压；ControlPoint 读数；
 * 存读档保留存量、蒸发计数与累加器。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class CryoTankGameTests {
    private static final String TEMPLATE = "empty";

    public CryoTankGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void cryo_tank_stores_boils_off_and_persists(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.CRYO_TANK.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof CryoTankBlockEntity, "低温储罐方块实体应存在");
        CryoTankBlockEntity be = (CryoTankBlockEntity) level.getBlockEntity(abs);
        IFluidHandler handler = level.getCapability(Capabilities.FluidHandler.BLOCK, abs, Direction.NORTH);
        helper.assertTrue(handler != null, "应暴露 FluidHandler 能力");

        helper.assertValueEqual(500_000, handler.getTankCapacity(0), "默认容积 500 m³ = 500000 mB");
        helper.assertTrue(Math.abs(be.readControl("CAPACITY") - 500_000.0) < 1e-9, "CAPACITY=500000");
        helper.assertTrue(Math.abs(be.readControl("BOIL_RATE") - 1.0) < 1e-9, "默认蒸发率 1.0 ‰/s");
        helper.assertTrue(Math.abs(be.readControl("AMOUNT")) < 1e-9, "初始空罐 AMOUNT=0");

        // 入库 10000 mB 水；不同流体拒收
        int filled = handler.fill(new FluidStack(Fluids.WATER, 10_000), IFluidHandler.FluidAction.EXECUTE);
        helper.assertValueEqual(10_000, filled, "水入库 10000 mB");
        int rejected = handler.fill(new FluidStack(Fluids.LAVA, 1000), IFluidHandler.FluidAction.EXECUTE);
        helper.assertValueEqual(0, rejected, "不同流体拒收");
        helper.assertTrue(Math.abs(be.readControl("FILL") - 2.0) < 1e-9, "FILL=2%");

        // 出库模拟不改存量
        FluidStack preview = handler.drain(1000, IFluidHandler.FluidAction.SIMULATE);
        helper.assertValueEqual(1000, preview.getAmount(), "模拟出库 1000 mB");
        helper.assertTrue(Math.abs(be.readControl("AMOUNT") - 10_000.0) < 1e-9, "模拟后 AMOUNT=10000");

        // 等 40 tick：蒸发损耗发生，AMOUNT 下降、BOILED_OFF 增长
        helper.runAfterDelay(40, () -> {
            long amount = be.tank().amount();
            long boiled = be.tank().boiledOff();
            helper.assertTrue(boiled > 0, "40 tick 后应有蒸发损耗，BOILED_OFF=" + boiled);
            helper.assertTrue(amount < 10_000, "蒸发后 AMOUNT 应小于 10000，实际=" + amount);
            helper.assertTrue(amount + boiled == 10_000, "存量 + 蒸发量守恒 = 10000，实际=" + (amount + boiled));
            helper.assertTrue(Math.abs(be.readControl("BOILED_OFF") - boiled) < 1e-9, "BOILED_OFF 读数一致");

            // 存读档：存量/计数/累加器往返
            CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
            CryoTankBlockEntity copy = new CryoTankBlockEntity(abs, MiStorageBlocks.CRYO_TANK.get().defaultBlockState());
            copy.loadWithComponents(saved, level.registryAccess());
            helper.assertValueEqual(amount, copy.tank().amount(), "读档保留存量");
            helper.assertValueEqual(boiled, copy.tank().boiledOff(), "读档保留蒸发计数");
            helper.assertValueEqual(be.tank().boiledOff(), copy.tank().boiledOff(), "读档后蒸发计数一致");
            helper.assertTrue(Math.abs(copy.readControl("CAPACITY") - 500_000.0) < 1e-9, "读档容量 500000");

            // 真实出库：取 1000 mB，存量减少
            FluidStack out = handler.drain(1000, IFluidHandler.FluidAction.EXECUTE);
            helper.assertValueEqual(1000, out.getAmount(), "出库 1000 mB");
            helper.assertValueEqual(Fluids.WATER, out.getFluid(), "出库为水");
            helper.assertTrue(be.tank().amount() < amount, "出库后存量继续减少");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void cryo_tank_active_cooling_uses_fe_and_suppresses_boil_off(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.CRYO_TANK.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof CryoTankBlockEntity, "低温储罐方块实体应存在");
        CryoTankBlockEntity be = (CryoTankBlockEntity) level.getBlockEntity(abs);

        IEnergyStorage energy = level.getCapability(Capabilities.EnergyStorage.BLOCK, abs, Direction.NORTH);
        helper.assertTrue(energy != null, "应暴露 EnergyStorage 能力");
        helper.assertTrue(energy.canReceive(), "EnergyStorage 应可接收 FE");
        helper.assertFalse(energy.canExtract(), "EnergyStorage 不应可抽出 FE");
        helper.assertValueEqual(CryoTank.DEFAULT_ENERGY_CAPACITY, energy.getMaxEnergyStored(), "FE 容量应为默认 10000");

        IFluidHandler fluidHandler = level.getCapability(Capabilities.FluidHandler.BLOCK, abs, Direction.NORTH);
        helper.assertTrue(fluidHandler != null, "应暴露 FluidHandler 能力");

        // 空罐充入 2000 FE 并等待 10 tick：空罐不耗电且不激活保冷
        helper.assertValueEqual(2000, energy.receiveEnergy(2000, false), "空罐充入 2000 FE");
        helper.runAfterDelay(10, () -> {
            helper.assertValueEqual(2000, energy.getEnergyStored(), "空罐等待后不耗电");
            helper.assertTrue(Math.abs(be.readControl("ACTIVE_COOLING")) < 1e-9, "空罐 ACTIVE_COOLING=0");
            helper.assertTrue(Math.abs(be.readControl("ENERGY") - 2000.0) < 1e-9, "ENERGY=2000");
            helper.assertTrue(Math.abs(be.readControl("ENERGY_CAPACITY") - CryoTank.DEFAULT_ENERGY_CAPACITY) < 1e-9,
                    "ENERGY_CAPACITY=10000");

            // 补足到 4000 FE 并注入 10000 mB 水，等 40 tick 校验零蒸发与耗电
            helper.assertValueEqual(2000, energy.receiveEnergy(2000, false), "再充入 2000 FE");
            int energyBefore = energy.getEnergyStored();
            int coolingPerTick = be.tank().coolingFePerTick();
            helper.assertTrue(coolingPerTick > 0, "默认保冷耗能应 > 0");
            helper.assertValueEqual(10_000,
                    fluidHandler.fill(new FluidStack(Fluids.WATER, 10_000), IFluidHandler.FluidAction.EXECUTE),
                    "注水 10000 mB");

            helper.runAfterDelay(40, () -> {
                int energyAfter = energy.getEnergyStored();
                int consumed = energyBefore - energyAfter;
                helper.assertValueEqual(10_000L, be.tank().amount(), "主动保冷期间应零蒸发");
                helper.assertValueEqual(0L, be.tank().boiledOff(), "主动保冷期间 boiledOff=0");
                helper.assertTrue(be.tank().activeCooling(), "主动保冷应激活");
                helper.assertTrue(consumed >= 39 * coolingPerTick && consumed <= 41 * coolingPerTick
                        && consumed % coolingPerTick == 0,
                        "40 tick 消耗 FE 应匹配 coolingFePerTick=" + coolingPerTick + ", consumed=" + consumed);
                helper.assertTrue(Math.abs(be.readControl("ACTIVE_COOLING") - 1.0) < 1e-9, "ACTIVE_COOLING=1");
                helper.assertTrue(Math.abs(be.readControl("ENERGY") - energyAfter) < 1e-9, "ControlPoint ENERGY 一致");
                helper.assertTrue(Math.abs(be.readControl("ENERGY_CAPACITY") - CryoTank.DEFAULT_ENERGY_CAPACITY) < 1e-9,
                        "ControlPoint ENERGY_CAPACITY 一致");

                Map<String, Object> points = new HashMap<>();
                be.writeDataPoints(new DataPointSink() {
                    @Override public void put(String key, long value) { points.put(key, value); }
                    @Override public void put(String key, double value) { points.put(key, value); }
                    @Override public void put(String key, boolean value) { points.put(key, value); }
                    @Override public void put(String key, String value) { points.put(key, value); }
                });
                helper.assertValueEqual(energyAfter, ((Number) points.get("energy")).intValue(), "DataPoint energy 一致");
                helper.assertValueEqual(CryoTank.DEFAULT_ENERGY_CAPACITY,
                        ((Number) points.get("energy_capacity")).intValue(), "DataPoint energy_capacity 一致");
                helper.assertValueEqual(Boolean.TRUE, points.get("active_cooling"), "DataPoint active_cooling=true");

                // 存读档往返：保留电量与主动保冷状态
                CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
                CryoTankBlockEntity copy = new CryoTankBlockEntity(abs,
                        MiStorageBlocks.CRYO_TANK.get().defaultBlockState());
                copy.loadWithComponents(saved, level.registryAccess());
                helper.assertValueEqual(energyAfter, copy.tank().energyStored(), "读档保留 energyStored");
                helper.assertTrue(copy.tank().activeCooling(), "读档保留 activeCooling");
                helper.assertValueEqual(10_000L, copy.tank().amount(), "读档保留存量");

                // 电量耗尽后恢复蒸发损耗
                be.tank().setEnergyStored(coolingPerTick);
                GametestWait.waitUntil(helper,
                        () -> !be.tank().activeCooling() && be.tank().boiledOff() > 0L,
                        60, () -> {
                            helper.assertValueEqual(0, be.tank().energyStored(), "电量应已耗尽");
                            helper.assertFalse(be.tank().activeCooling(), "断电后主动保冷关闭");
                            helper.assertTrue(Math.abs(be.readControl("ACTIVE_COOLING")) < 1e-9,
                                    "断电后 ACTIVE_COOLING=0");
                            helper.assertValueEqual(10_000L, be.tank().amount() + be.tank().boiledOff(),
                                    "恢复蒸发后存量 + 蒸发量守恒");
                            be.tank().drain(be.tank().amount(), false);
                            helper.setBlock(rel, Blocks.AIR.defaultBlockState());
                            helper.succeed();
                        });
            });
        });
    }
}
