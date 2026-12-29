package io.github.muxue1230.mi.storage.neoforge.sphere;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/**
 * 球罐的 NeoForge {@link IFluidHandler} 适配。
 *
 * <p>进入的 {@link FluidStack} 按常温常压、默认纯度包装成 {@link TemperedFluid}；
 * 出库按罐内记录压力返回。未成型时拒收进料，但仍可抽出存量。</p>
 */
public final class SphereTankFluidHandler implements IFluidHandler {
    private final SphereTankBlockEntity holder;

    public SphereTankFluidHandler(SphereTankBlockEntity holder) {
        this.holder = holder;
    }

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public FluidStack getFluidInTank(int tankIndex) {
        TemperedFluid stored = holder.offer();
        if (stored.isEmpty()) {
            return FluidStack.EMPTY;
        }
        return new FluidStack(stored.fluid(), (int) Math.min(Integer.MAX_VALUE, stored.amount()));
    }

    @Override
    public int getTankCapacity(int tankIndex) {
        return (int) Math.min(Integer.MAX_VALUE, holder.capacityMb());
    }

    @Override
    public boolean isFluidValid(int tankIndex, FluidStack stack) {
        if (stack == null || stack.isEmpty() || !holder.formed()) {
            return false;
        }
        TemperedFluid stored = holder.offer();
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
        long accepted = holder.receive(incoming, simulate);
        return (int) Math.min(Integer.MAX_VALUE, accepted);
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty()) {
            return FluidStack.EMPTY;
        }
        TemperedFluid stored = holder.offer();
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
        TemperedFluid out = holder.drain(maxDrain, action == FluidAction.SIMULATE);
        if (out.isEmpty()) {
            return FluidStack.EMPTY;
        }
        return new FluidStack(out.fluid(), (int) Math.min(Integer.MAX_VALUE, out.amount()));
    }
}
