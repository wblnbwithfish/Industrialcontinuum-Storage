package io.github.muxue1230.mi.storage.neoforge.tank;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/**
 * 常压储罐的 NeoForge {@link IFluidHandler} 适配：与 Core 管道/泵等按能力对接。
 *
 * <p>进入的 {@link FluidStack} 按常温常压、默认纯度包装成 {@link TemperedFluid}；
 * 流出时还原为 {@link FluidStack}（压力/温度/纯度留在罐内状态里）。</p>
 */
public final class AtmTankFluidHandler implements IFluidHandler {
    private final AtmTankBlockEntity tank;

    public AtmTankFluidHandler(AtmTankBlockEntity tank) {
        this.tank = tank;
    }

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public FluidStack getFluidInTank(int tankIndex) {
        TemperedFluid stored = tank.offer();
        if (stored.isEmpty()) {
            return FluidStack.EMPTY;
        }
        return new FluidStack(stored.fluid(), (int) Math.min(Integer.MAX_VALUE, stored.amount()));
    }

    @Override
    public int getTankCapacity(int tankIndex) {
        return (int) Math.min(Integer.MAX_VALUE, tank.tank().capacity());
    }

    @Override
    public boolean isFluidValid(int tankIndex, FluidStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        TemperedFluid stored = tank.offer();
        return stored.isEmpty() || stored.fluid() == stack.getFluid();
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty()) {
            return 0;
        }
        boolean simulate = action == FluidAction.SIMULATE;
        TemperedFluid incoming = new TemperedFluid(resource.getFluid(), resource.getAmount(),
                Temperature.AMBIENT, Units.ATMOSPHERE_PA, TemperedFluid.DEFAULT_PURITY);
        long accepted = tank.receive(incoming, simulate);
        return (int) Math.min(Integer.MAX_VALUE, accepted);
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty()) {
            return FluidStack.EMPTY;
        }
        TemperedFluid stored = tank.offer();
        if (stored.isEmpty() || stored.fluid() != resource.getFluid()) {
            return FluidStack.EMPTY;
        }
        return drain(resource.getAmount(), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        if (maxDrain <= 0) {
            return FluidStack.EMPTY;
        }
        TemperedFluid out = action == FluidAction.SIMULATE
                ? tank.tank().drain(maxDrain, true)
                : tank.take(maxDrain);
        if (out.isEmpty()) {
            return FluidStack.EMPTY;
        }
        return new FluidStack(out.fluid(), (int) Math.min(Integer.MAX_VALUE, out.amount()));
    }
}
