package io.github.muxue1230.mi.storage.neoforge.cryo;

import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * 低温储罐的 NeoForge {@link IEnergyStorage} 适配：接收外部 FE（含 Core 电网变流输出）用于主动保冷。
 */
public final class CryoTankEnergyStorage implements IEnergyStorage {
    private final CryoTankBlockEntity tank;

    public CryoTankEnergyStorage(CryoTankBlockEntity tank) {
        this.tank = tank;
    }

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        return tank.receiveEnergy(toReceive, simulate);
    }

    @Override
    public int extractEnergy(int maxExtract, boolean simulate) {
        return 0;
    }

    @Override
    public int getEnergyStored() {
        return tank.tank().energyStored();
    }

    @Override
    public int getMaxEnergyStored() {
        return tank.tank().energyCapacity();
    }

    @Override
    public boolean canExtract() {
        return false;
    }

    @Override
    public boolean canReceive() {
        return getMaxEnergyStored() > 0;
    }
}
