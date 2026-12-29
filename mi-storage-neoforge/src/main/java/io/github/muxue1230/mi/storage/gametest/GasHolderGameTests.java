package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.gas.GasHolderBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * S2a：气柜验收。
 *
 * <p>覆盖：FluidHandler 能力进出（单气、拒异气）；恒压储存/输出；低于设定压力拒收并计数；
 * 高压来气被稳到设定压力；满柜放散；ControlPoint 读控制点；存读档。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class GasHolderGameTests {
    private static final String TEMPLATE = "empty";

    public GasHolderGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void gas_holder_constant_pressure_and_peak_shaving(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(3, 1, 3);
        helper.setBlock(rel, MiStorageBlocks.GAS_HOLDER.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof GasHolderBlockEntity, "气柜方块实体应存在");
        GasHolderBlockEntity holder = (GasHolderBlockEntity) level.getBlockEntity(abs);

        long capacity = holder.holder().capacity();
        long setPressure = Units.bar(1.0);
        helper.assertValueEqual(1_000_000L, capacity, "默认 1000 m³ = 1000000 mB");
        helper.assertValueEqual(setPressure, holder.holder().holderPressurePa(), "默认恒压 1.0 bar");

        IFluidHandler handler = level.getCapability(Capabilities.FluidHandler.BLOCK, abs, null);
        helper.assertTrue(handler != null, "应通过 Capabilities.FluidHandler.BLOCK 暴露流体能力");
        helper.assertValueEqual(1, handler.getTanks(), "单柜 1 个流体槽");
        helper.assertValueEqual((int) capacity, handler.getTankCapacity(0), "槽容量与气柜容量一致");

        // 常温 1 atm（101325 Pa ≥ 1.0 bar）可进柜，进柜后压力稳到设定压力
        int simulated = handler.fill(new FluidStack(Fluids.WATER, 5000), IFluidHandler.FluidAction.SIMULATE);
        helper.assertValueEqual(5000, simulated, "模拟填充应返回可收量");
        helper.assertValueEqual(0L, holder.holder().amount(), "模拟填充不改变存量");

        int filled = handler.fill(new FluidStack(Fluids.WATER, 5000), IFluidHandler.FluidAction.EXECUTE);
        helper.assertValueEqual(5000, filled, "应注入 5000");
        helper.assertValueEqual(5000L, holder.holder().amount(), "柜内存量 5000");
        helper.assertValueEqual(setPressure, holder.holder().stored().pressure(), "进柜后稳到设定压力");
        helper.assertValueEqual(Fluids.WATER, handler.getFluidInTank(0).getFluid(), "槽内为水");
        helper.assertValueEqual(5000, handler.getFluidInTank(0).getAmount(), "槽内 5000 mB");

        int otherGas = handler.fill(new FluidStack(Fluids.LAVA, 1000), IFluidHandler.FluidAction.EXECUTE);
        helper.assertValueEqual(0, otherGas, "不同气体应拒收");
        helper.assertValueEqual(5000L, holder.holder().amount(), "拒收不改变存量");

        FluidStack drained = handler.drain(new FluidStack(Fluids.WATER, 2000), IFluidHandler.FluidAction.EXECUTE);
        helper.assertValueEqual(2000, drained.getAmount(), "应抽出 2000");
        helper.assertValueEqual(Fluids.WATER, drained.getFluid(), "抽出的是水");
        helper.assertValueEqual(3000L, holder.holder().amount(), "抽出后剩 3000");
        helper.assertTrue(handler.drain(new FluidStack(Fluids.LAVA, 1000), IFluidHandler.FluidAction.EXECUTE).isEmpty(),
                "抽不同气体应返回空");

        // 低于设定压力拒收并计数
        long low = holder.receive(new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT,
                setPressure - 1, TemperedFluid.DEFAULT_PURITY), false);
        helper.assertValueEqual(0L, low, "低于设定压力应拒收");
        helper.assertValueEqual(1L, holder.holder().lowPressureRejects(), "应记一次低压拒收");
        helper.assertValueEqual(3000L, holder.holder().amount(), "低压拒收不改变存量");

        // 高压来气：被削峰进柜，柜内压力仍恒定
        long high = Units.bar(3.0);
        long acceptedHigh = holder.receive(new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT,
                high, TemperedFluid.DEFAULT_PURITY), false);
        helper.assertValueEqual(1000L, acceptedHigh, "高压来气可进柜");
        helper.assertValueEqual(4000L, holder.holder().amount(), "存量 4000");
        helper.assertValueEqual(setPressure, holder.holder().offer().pressure(), "高压进柜后输出仍恒压");

        // 满柜放散：剩余容量 996000，来 1002000 → 放散 6000
        int overfilled = handler.fill(new FluidStack(Fluids.WATER, (int) capacity + 2000),
                IFluidHandler.FluidAction.EXECUTE);
        helper.assertValueEqual((int) capacity - 4000, overfilled, "只收下剩余容量");
        helper.assertValueEqual(capacity, holder.holder().amount(), "柜满");
        helper.assertValueEqual(6000L, holder.holder().vented(), "满柜超出 6000 放散");

        // ControlPoint / 标签
        holder.setLabel("gas-a");
        helper.assertValueEqual("gas-a", holder.label(), "标签");
        helper.assertTrue(Math.abs(holder.readControl("AMOUNT") - capacity) < 1e-9, "AMOUNT=容量");
        helper.assertTrue(Math.abs(holder.readControl("CAPACITY") - capacity) < 1e-9, "CAPACITY=容量");
        helper.assertTrue(Math.abs(holder.readControl("PRESSURE") - 1.0) < 1e-9, "PRESSURE=1.0 bar");
        helper.assertTrue(Math.abs(holder.readControl("PRESSURE_PA") - setPressure) < 1e-9, "PRESSURE_PA=设定 Pa");
        helper.assertTrue(Math.abs(holder.readControl("VENTED") - 6000.0) < 1e-9, "VENTED=6000");
        helper.assertTrue(Math.abs(holder.readControl("LOW_PRESSURE") - 1.0) < 1e-9, "LOW_PRESSURE=1");
        helper.assertTrue(Math.abs(holder.readControl("UNKNOWN")) < 1e-9, "未知键为 0");

        // 存读档
        CompoundTag saved = holder.saveWithFullMetadata(level.registryAccess());
        GasHolderBlockEntity copy = new GasHolderBlockEntity(abs, MiStorageBlocks.GAS_HOLDER.get().defaultBlockState());
        copy.loadWithComponents(saved, level.registryAccess());
        helper.assertValueEqual("gas-a", copy.label(), "读档保留标签");
        helper.assertValueEqual(capacity, copy.holder().amount(), "读档保留存量");
        helper.assertValueEqual(Fluids.WATER, copy.holder().stored().fluid(), "读档保留气体种类");
        helper.assertValueEqual(setPressure, copy.holder().stored().pressure(), "读档后仍恒压");
        helper.assertValueEqual(6000L, copy.holder().vented(), "读档保留放散统计");
        helper.assertValueEqual(1L, copy.holder().lowPressureRejects(), "读档保留低压拒收统计");

        helper.succeed();
    }
}
