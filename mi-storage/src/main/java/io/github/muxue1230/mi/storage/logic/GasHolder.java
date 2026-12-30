package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.multiblock.DropSink;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/**
 * 气柜（S2a）的纯逻辑：恒压储存与削峰放散。
 *
 * <ul>
 *   <li><b>容量</b>：{@code volumeM3 × 1000 mB}，体积限制 500–5000 m³；</li>
 *   <li><b>恒压</b>：无论存量多少，罐内/输出气体压力恒定为设定压力（默认 1.0 bar）；</li>
 *   <li><b>削峰</b>：来料压力低于设定压力时拒收（计数 {@code lowPressureRejects}），
 *       高于等于设定压力才进入气柜缓冲；用气时按恒定压力释放；</li>
 *   <li><b>放散</b>：满柜后继续来气，超出容量的部分记 {@code vented}（由方块侧放散/排空，不落地成液体）。</li>
 * </ul>
 *
 * <p>单柜单气：不同流体来料拒收。</p>
 */
public final class GasHolder implements FluidEndpoint {
    public static final long MIN_VOLUME_M3 = 500;
    public static final long MAX_VOLUME_M3 = 5000;
    public static final long DEFAULT_VOLUME_M3 = 1000;
    public static final double DEFAULT_PRESSURE_BAR = 1.0;

    private final long capacity;
    private final long holderPressurePa;

    private Fluid fluid = Fluids.EMPTY;
    private long amount;
    private int temperature = Temperature.AMBIENT;
    private PurityGrade purity = TemperedFluid.DEFAULT_PURITY;

    private long vented;
    private long lowPressureRejects;

    public GasHolder(long capacityMb, long holderPressurePa) {
        if (capacityMb <= 0) {
            throw new IllegalArgumentException("容量必须为正: " + capacityMb);
        }
        if (holderPressurePa <= 0) {
            throw new IllegalArgumentException("设定压力必须为正: " + holderPressurePa);
        }
        this.capacity = capacityMb;
        this.holderPressurePa = holderPressurePa;
    }

    /** 把体积（m³）夹到 500–5000 并换算成 mB。 */
    public static long capacityOf(long volumeM3) {
        long clamped = Math.max(MIN_VOLUME_M3, Math.min(MAX_VOLUME_M3, volumeM3));
        return clamped * Units.CUBIC_METER_MB;
    }

    public long capacity() {
        return capacity;
    }

    public long holderPressurePa() {
        return holderPressurePa;
    }

    public long amount() {
        return amount;
    }

    public boolean isEmpty() {
        return fluid == Fluids.EMPTY || amount <= 0;
    }

    public int temperature() {
        return temperature;
    }

    public PurityGrade purity() {
        return purity;
    }

    public double fillPercent() {
        return capacity <= 0 ? 0.0 : amount * 100.0 / capacity;
    }

    public long vented() {
        return vented;
    }

    public long lowPressureRejects() {
        return lowPressureRejects;
    }

    /** 柜内气体：压力恒定为设定压力；空柜返回 {@link TemperedFluid#EMPTY}。 */
    public TemperedFluid stored() {
        if (isEmpty()) {
            return TemperedFluid.EMPTY;
        }
        return new TemperedFluid(fluid, amount, temperature, holderPressurePa, purity);
    }

    @Override
    public TemperedFluid offer() {
        return stored();
    }

    @Override
    public TemperedFluid take(long maxAmount) {
        return drain(maxAmount, false);
    }

    @Override
    public long receive(TemperedFluid incoming, boolean simulate) {
        if (incoming == null || incoming.isEmpty() || incoming.amount() <= 0) {
            return 0;
        }
        if (incoming.pressure() < holderPressurePa) {
            if (!simulate) {
                lowPressureRejects++;
            }
            return 0;
        }
        if (fluid != Fluids.EMPTY && fluid != incoming.fluid()) {
            return 0;
        }
        long room = Math.max(0L, capacity - amount);
        long accepted = Math.min(room, incoming.amount());
        long excess = incoming.amount() - accepted;
        if (simulate) {
            return accepted;
        }
        if (accepted > 0) {
            if (fluid == Fluids.EMPTY) {
                fluid = incoming.fluid();
                temperature = incoming.temperature();
                purity = incoming.purity();
                amount = accepted;
            } else {
                long total = amount + accepted;
                double weighted = ((double) temperature * amount
                        + (double) incoming.temperature() * accepted) / total;
                temperature = (int) Math.round(weighted);
                purity = PurityGrade.min(purity, incoming.purity());
                amount = total;
            }
        }
        if (excess > 0) {
            vented += excess;
        }
        return accepted;
    }

    /** 按恒定设定压力抽出至多 {@code maxAmount}；模拟模式不改变状态。 */
    public TemperedFluid drain(long maxAmount, boolean simulate) {
        if (isEmpty() || maxAmount <= 0) {
            return TemperedFluid.EMPTY;
        }
        long taken = Math.min(amount, maxAmount);
        TemperedFluid out = new TemperedFluid(fluid, taken, temperature, holderPressurePa, purity);
        if (!simulate) {
            amount -= taken;
            if (amount <= 0) {
                fluid = Fluids.EMPTY;
                amount = 0;
                temperature = Temperature.AMBIENT;
                purity = TemperedFluid.DEFAULT_PURITY;
            }
        }
        return out;
    }

    /** 拆罐时整份移交气体（保留温度、恒压设定与纯度）并清空柜内库存。 */
    public void dismantle(DropSink sink) {
        if (sink == null || isEmpty()) {
            return;
        }
        TemperedFluid portion = stored();
        fluid = Fluids.EMPTY;
        amount = 0;
        temperature = Temperature.AMBIENT;
        purity = TemperedFluid.DEFAULT_PURITY;
        sink.fluid(portion);
    }

    // ---------------- 存读档 ----------------

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (!isEmpty()) {
            tag.putString("fluid", BuiltInRegistries.FLUID.getKey(fluid).toString());
            tag.putLong("amount", amount);
            tag.putInt("temperature", temperature);
            tag.putString("purity", purity.getSerializedName());
        }
        tag.putLong("vented", vented);
        tag.putLong("low_pressure_rejects", lowPressureRejects);
        return tag;
    }

    public void load(CompoundTag tag) {
        loadInternal(tag, false);
    }

    /**
     * 容量配置调小后读档用：保留全部存量（可暂时超过新容量），只出不进，
     * 直到存量回落到容量以下。
     */
    public void loadKeepingOverflow(CompoundTag tag) {
        loadInternal(tag, true);
    }

    private void loadInternal(CompoundTag tag, boolean keepOverflow) {
        fluid = Fluids.EMPTY;
        amount = 0;
        temperature = Temperature.AMBIENT;
        purity = TemperedFluid.DEFAULT_PURITY;
        if (tag.contains("fluid")) {
            ResourceLocation id = ResourceLocation.tryParse(tag.getString("fluid"));
            if (id != null && BuiltInRegistries.FLUID.containsKey(id)) {
                Fluid loaded = BuiltInRegistries.FLUID.get(id);
                long raw = Math.max(0, tag.getLong("amount"));
                long loadedAmount = keepOverflow ? raw : Math.min(capacity, raw);
                if (loaded != Fluids.EMPTY && loadedAmount > 0) {
                    fluid = loaded;
                    amount = loadedAmount;
                    temperature = tag.getInt("temperature");
                    purity = parsePurity(tag.getString("purity"));
                }
            }
        }
        vented = Math.max(0, tag.getLong("vented"));
        lowPressureRejects = Math.max(0, tag.getLong("low_pressure_rejects"));
    }

    private static PurityGrade parsePurity(String raw) {
        for (PurityGrade grade : PurityGrade.values()) {
            if (grade.getSerializedName().equals(raw)) {
                return grade;
            }
        }
        return TemperedFluid.DEFAULT_PURITY;
    }
}
