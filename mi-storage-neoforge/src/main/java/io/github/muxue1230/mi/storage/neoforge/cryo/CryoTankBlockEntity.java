package io.github.muxue1230.mi.storage.neoforge.cryo;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.storage.logic.CryoTank;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageConfig;
import io.github.muxue1230.mi.storage.neoforge.tank.TankDropSink;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Locale;

/**
 * 低温储罐方块实体（S3）：大容量储存 + 持续蒸发损耗。
 *
 * <p>纯数值在 {@link CryoTank}；本类暴露 {@link FluidEndpoint}（Core 管网经能力调用）、
 * {@link ControlPoint} 与数据点，并负责每 tick 蒸发、标签与存读档。</p>
 */
public class CryoTankBlockEntity extends BlockEntity implements FluidEndpoint, ControlPoint, DataPointProvider {
    private static final String TAG_TANK = "tank";
    private static final String TAG_LABEL = "label";

    private final CryoTank tank;
    private String label = "";
    private boolean contentsDropped;

    public CryoTankBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.CRYO_TANK.get(), pos, state);
        long capacity = CryoTank.capacityOf(MiStorageConfig.cryoTankCapacityCubicMeters());
        this.tank = new CryoTank(capacity, MiStorageConfig.cryoTankBoilOffPermillePerSecond());
    }

    public CryoTank tank() {
        return tank;
    }

    /** 标记内容已处理（创造模式破坏不外泄流体时调用）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    /** 拆除低温储罐时按 {@link TankDropSink} 外泄剩余液体并清空罐内库存。 */
    public boolean dropContents(Level level, BlockPos pos) {
        if (contentsDropped) {
            return false;
        }
        contentsDropped = true;
        if (tank.isEmpty()) {
            return false;
        }
        tank.dismantle(TankDropSink.liquid(level, pos));
        setChanged();
        return true;
    }

    /** 服务端每 tick 驱动蒸发损耗。 */
    public static void serverTick(Level level, BlockPos pos, BlockState state, CryoTankBlockEntity be) {
        if (be.tank.tick() > 0) {
            be.setChanged();
        }
    }

    // ---------------- FluidEndpoint ----------------

    @Override
    public TemperedFluid offer() {
        return tank.offer();
    }

    @Override
    public TemperedFluid take(long maxAmount) {
        TemperedFluid out = tank.take(maxAmount);
        if (!out.isEmpty()) {
            setChanged();
        }
        return out;
    }

    @Override
    public long receive(TemperedFluid incoming, boolean simulate) {
        long beforeOverflow = tank.overflowed();
        long accepted = tank.receive(incoming, simulate);
        if (!simulate && (accepted > 0 || tank.overflowed() != beforeOverflow)) {
            setChanged();
        }
        return accepted;
    }

    // ---------------- ControlPoint / DataPointProvider ----------------

    @Override
    public String label() {
        return label;
    }

    @Override
    public void setLabel(String value) {
        this.label = value == null ? "" : value;
        setChanged();
    }

    @Override
    public double readControl(String key) {
        String name = key == null ? "" : key.toUpperCase(Locale.ROOT);
        switch (name) {
            case "AMOUNT":
                return tank.amount();
            case "CAPACITY":
                return tank.capacity();
            case "FILL":
                return tank.fillPercent();
            case "TEMPERATURE":
                return Temperature.toCelsius(tank.temperature());
            case "BOILED_OFF":
                return tank.boiledOff();
            case "OVERFLOWED":
                return tank.overflowed();
            case "BOIL_RATE":
                return tank.boilOffPermillePerSecond();
            default:
                return 0.0;
        }
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        sink.put("amount", tank.amount());
        sink.put("capacity", tank.capacity());
        sink.put("fill", Math.round(tank.fillPercent()));
        sink.put("temperature", Temperature.toCelsius(tank.temperature()));
        sink.put("boil_rate", tank.boilOffPermillePerSecond());
        sink.put("boiled_off", tank.boiledOff());
        sink.put("overflowed", tank.overflowed());
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!label.isEmpty()) {
            tag.putString(TAG_LABEL, label);
        }
        tag.put(TAG_TANK, tank.save());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        label = tag.getString(TAG_LABEL);
        tank.loadKeepingOverflow(tag.getCompound(TAG_TANK));
    }
}
