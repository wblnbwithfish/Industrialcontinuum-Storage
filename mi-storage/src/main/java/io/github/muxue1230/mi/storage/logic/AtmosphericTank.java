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
 * 常压立式储罐（S2a）的纯逻辑：容量、单液储存、常压限制、溢流与防火堤拦截统计。
 *
 * <ul>
 *   <li><b>容量</b>：{@code volumeM3 × 1000 mB}，体积限制 100–3000 m³；</li>
 *   <li><b>单罐单液</b>：不同流体来料拒收（返回 0）；</li>
 *   <li><b>常压</b>：储存压力恒定为 1 atm；来料压力高于额定压力时拒收并记一次超压；</li>
 *   <li><b>满罐溢流</b>：超出容量的部分记入 {@code overflowed}；有有效防火堤围护时
 *       计入 {@code containedSpills}（被堤拦下），否则计入 {@code spilled}（由方块外溢到世界）。</li>
 * </ul>
 *
 * <p>本类只做数值与状态，不碰世界；外溢落方块与防火堤扫描由加载器侧的方块实体负责。</p>
 */
public final class AtmosphericTank implements FluidEndpoint {
    public static final long MIN_VOLUME_M3 = 100;
    public static final long MAX_VOLUME_M3 = 3000;
    public static final long DEFAULT_VOLUME_M3 = 500;
    public static final double DEFAULT_MAX_PRESSURE_BAR = 1.2;

    private final long capacity;
    private final long pressureRatingPa;

    private Fluid fluid = Fluids.EMPTY;
    private long amount;
    private int temperature = Temperature.AMBIENT;
    private PurityGrade purity = TemperedFluid.DEFAULT_PURITY;

    private boolean contained;
    private long overflowed;
    private long containedSpills;
    private long spilled;
    private long overpressureRejects;

    public AtmosphericTank(long capacityMb, long pressureRatingPa) {
        if (capacityMb <= 0) {
            throw new IllegalArgumentException("容量必须为正: " + capacityMb);
        }
        if (pressureRatingPa <= 0) {
            throw new IllegalArgumentException("额定压力必须为正: " + pressureRatingPa);
        }
        this.capacity = capacityMb;
        this.pressureRatingPa = pressureRatingPa;
    }

    /** 把体积（m³）夹到 100–3000 并换算成 mB。 */
    public static long capacityOf(long volumeM3) {
        long clamped = Math.max(MIN_VOLUME_M3, Math.min(MAX_VOLUME_M3, volumeM3));
        return clamped * Units.CUBIC_METER_MB;
    }

    public long capacity() {
        return capacity;
    }

    public long pressureRatingPa() {
        return pressureRatingPa;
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

    /** 当前罐内流体（常压 1 atm）；空罐返回 {@link TemperedFluid#EMPTY}。 */
    public TemperedFluid stored() {
        if (isEmpty()) {
            return TemperedFluid.EMPTY;
        }
        return new TemperedFluid(fluid, amount, temperature, Units.ATMOSPHERE_PA, purity);
    }

    public boolean contained() {
        return contained;
    }

    /** 更新防火堤围护状态（成型/变动校验时由方块实体调用）。 */
    public void setContained(boolean value) {
        this.contained = value;
    }

    public long overflowed() {
        return overflowed;
    }

    public long containedSpills() {
        return containedSpills;
    }

    public long spilled() {
        return spilled;
    }

    public long overpressureRejects() {
        return overpressureRejects;
    }

    /** 外溢已被方块实体落到世界后清账。 */
    public void clearSpilled() {
        spilled = 0;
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
        if (incoming.pressure() > pressureRatingPa) {
            if (!simulate) {
                overpressureRejects++;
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
            overflowed += excess;
            if (contained) {
                containedSpills += excess;
            } else {
                spilled += excess;
            }
        }
        return accepted;
    }

    /** 抽出至多 {@code maxAmount}；模拟模式不改变状态。 */
    public TemperedFluid drain(long maxAmount, boolean simulate) {
        if (isEmpty() || maxAmount <= 0) {
            return TemperedFluid.EMPTY;
        }
        long taken = Math.min(amount, maxAmount);
        TemperedFluid out = new TemperedFluid(fluid, taken, temperature, Units.ATMOSPHERE_PA, purity);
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

    /** 拆罐时整份移交流体（保留温度、压力与纯度）并清空罐内库存。 */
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
        tag.putBoolean("contained", contained);
        tag.putLong("overflowed", overflowed);
        tag.putLong("contained_spills", containedSpills);
        tag.putLong("spilled", spilled);
        tag.putLong("overpressure_rejects", overpressureRejects);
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
        contained = tag.getBoolean("contained");
        overflowed = Math.max(0, tag.getLong("overflowed"));
        containedSpills = Math.max(0, tag.getLong("contained_spills"));
        spilled = Math.max(0, tag.getLong("spilled"));
        overpressureRejects = Math.max(0, tag.getLong("overpressure_rejects"));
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
