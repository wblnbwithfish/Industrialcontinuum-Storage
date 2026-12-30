package io.github.muxue1230.mi.storage.neoforge.gas;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.storage.logic.GasHolder;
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
 * 气柜方块实体（S2a）：恒压削峰储存。
 *
 * <p>纯数值在 {@link GasHolder}；本类暴露 {@link FluidEndpoint}（Core 管网经能力调用）、
 * {@link ControlPoint} 与数据点，并负责标签与存读档。</p>
 */
public class GasHolderBlockEntity extends BlockEntity implements FluidEndpoint, ControlPoint, DataPointProvider {
    private static final String TAG_HOLDER = "holder";
    private static final String TAG_LABEL = "label";

    private final GasHolder holder;
    private String label = "";
    private boolean contentsDropped;

    public GasHolderBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.GAS_HOLDER.get(), pos, state);
        long capacity = GasHolder.capacityOf(MiStorageConfig.gasHolderCapacityCubicMeters());
        long pressure = Math.max(1L, Units.bar(MiStorageConfig.gasHolderPressureBar()));
        this.holder = new GasHolder(capacity, pressure);
    }

    public GasHolder holder() {
        return holder;
    }

    /** 标记内容已处理（创造模式破坏时调用）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    /** 拆除气柜时气体直接放散并清空柜内库存，不在世界放液体方块。 */
    public boolean dropContents(Level level, BlockPos pos) {
        if (contentsDropped) {
            return false;
        }
        contentsDropped = true;
        if (holder.isEmpty()) {
            return false;
        }
        holder.dismantle(TankDropSink.gasVenting());
        setChanged();
        return true;
    }

    // ---------------- FluidEndpoint ----------------

    @Override
    public TemperedFluid offer() {
        return holder.offer();
    }

    @Override
    public TemperedFluid take(long maxAmount) {
        TemperedFluid out = holder.take(maxAmount);
        if (!out.isEmpty()) {
            setChanged();
        }
        return out;
    }

    @Override
    public long receive(TemperedFluid incoming, boolean simulate) {
        long beforeVented = holder.vented();
        long beforeRejects = holder.lowPressureRejects();
        long accepted = holder.receive(incoming, simulate);
        boolean counted = holder.vented() != beforeVented || holder.lowPressureRejects() != beforeRejects;
        if (!simulate && (accepted > 0 || counted)) {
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
                return holder.amount();
            case "CAPACITY":
                return holder.capacity();
            case "FILL":
                return holder.fillPercent();
            case "PRESSURE":
                return Units.toBar(holder.holderPressurePa());
            case "PRESSURE_PA":
                return holder.holderPressurePa();
            case "TEMPERATURE":
                return Temperature.toCelsius(holder.temperature());
            case "VENTED":
                return holder.vented();
            case "LOW_PRESSURE":
                return holder.lowPressureRejects();
            default:
                return 0.0;
        }
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        sink.put("amount", holder.amount());
        sink.put("capacity", holder.capacity());
        sink.put("fill", Math.round(holder.fillPercent()));
        sink.put("pressure", holder.holderPressurePa());
        sink.put("temperature", Temperature.toCelsius(holder.temperature()));
        sink.put("vented", holder.vented());
        sink.put("low_pressure", holder.lowPressureRejects());
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!label.isEmpty()) {
            tag.putString(TAG_LABEL, label);
        }
        tag.put(TAG_HOLDER, holder.save());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        label = tag.getString(TAG_LABEL);
        holder.loadKeepingOverflow(tag.getCompound(TAG_HOLDER));
    }
}
