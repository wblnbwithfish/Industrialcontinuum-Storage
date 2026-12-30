package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.fluid.VesselSafety;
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
 * 球罐（S3）的纯逻辑：球形外壳容积 + 设计压力上限 + 安全阀起跳泄压。
 *
 * <ul>
 *   <li><b>容量</b>：由球罐几何净容积决定（{@link SphereGeometry#interiorVolumeM3} m³ × 1000 mB）；</li>
 *   <li><b>单罐单液</b>：不同流体拒收；满罐超出记 {@code overflowed}；</li>
 *   <li><b>设计压力上限</b>：来料压力 &gt; {@link #MAX_PRESSURE_BAR} 直接拒收（返回 0）；</li>
 *   <li><b>安全阀</b>：来料压力 &gt; {@link #SAFETY_VALVE_BAR} 时安全阀起跳，
 *       按 {@link #VENT_PERMILLE}（10%）泄放本次进料量并累计到 {@code vented}，
 *       罐内压力封顶在安全阀设定压力；</li>
 *   <li><b>输出</b>：按罐内记录压力抽出；温度按存量加权、纯度取低。</li>
 * </ul>
 */
public final class SphereTank implements FluidEndpoint {
    public static final double MAX_PRESSURE_BAR = 1.6;
    public static final double SAFETY_VALVE_BAR = 1.3;
    public static final int VENT_PERMILLE = 100;
    private static final VesselSafety.FixedValve VALVE =
            new VesselSafety.FixedValve(Units.bar(MAX_PRESSURE_BAR), Units.bar(SAFETY_VALVE_BAR), VENT_PERMILLE);

    private final long capacity;
    private final VesselSafety safety = new VesselSafety();

    private Fluid fluid = Fluids.EMPTY;
    private long amount;
    private int temperature = Temperature.AMBIENT;
    private long pressurePa = Units.ATMOSPHERE_PA;
    private PurityGrade purity = TemperedFluid.DEFAULT_PURITY;

    private long overflowed;

    public SphereTank(long capacityMb) {
        if (capacityMb <= 0) {
            throw new IllegalArgumentException("容量必须为正: " + capacityMb);
        }
        this.capacity = capacityMb;
    }

    /** 外径 → 容量（mB）：净容积 m³ × 1000。 */
    public static long capacityOf(int diameter) {
        return (long) SphereGeometry.interiorVolumeM3(diameter) * Units.CUBIC_METER_MB;
    }

    public static long maxPressurePa() {
        return Units.bar(MAX_PRESSURE_BAR);
    }

    public static long safetyValvePa() {
        return Units.bar(SAFETY_VALVE_BAR);
    }

    public long capacity() {
        return capacity;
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

    public long pressurePa() {
        return pressurePa;
    }

    public double pressureBar() {
        return pressurePa / (double) Units.bar(1.0);
    }

    public double fillPercent() {
        return capacity <= 0 ? 0.0 : amount * 100.0 / capacity;
    }

    public long vented() {
        return safety.vented();
    }

    public long overflowed() {
        return overflowed;
    }

    /** 超压损毁状态：罐内已全部泄放，拒收一切来料，需 {@link #repair()} 修复。 */
    public boolean ruptured() {
        return safety.ruptured();
    }

    /** 修复损毁状态；仅损毁时可修复，返回是否发生修复。 */
    public boolean repair() {
        return safety.repair();
    }

    public TemperedFluid stored() {
        if (isEmpty()) {
            return TemperedFluid.EMPTY;
        }
        return new TemperedFluid(fluid, amount, temperature, pressurePa, purity);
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
        if (safety.ruptured()) {
            return 0;
        }
        if (fluid != Fluids.EMPTY && fluid != incoming.fluid()) {
            return 0;
        }
        VesselSafety.Intake intake = safety.receive(VALVE, incoming, amount, capacity, simulate);
        if (intake.action() == VesselSafety.Action.LOCKED) {
            return 0;
        }
        if (intake.action() == VesselSafety.Action.RUPTURE) {
            // 超压损毁：本次来料拒收（留在来源侧），原库存由宿主排空（累计泄放已由 VesselSafety 记账）
            if (!simulate) {
                resetContents();
            }
            return 0;
        }
        long consumed = intake.consumed();
        long excess = incoming.amount() - consumed;
        if (simulate) {
            return consumed;
        }
        TemperedFluid retained = intake.retained();
        if (!retained.isEmpty()) {
            TemperedFluid next = isEmpty() ? retained : stored().mix(retained);
            fluid = next.fluid();
            amount = next.amount();
            temperature = next.temperature();
            pressurePa = next.pressure();
            purity = next.purity();
        }
        if (excess > 0) {
            overflowed += excess;
        }
        return consumed;
    }

    /** 按罐内记录压力抽出至多 {@code maxAmount}；模拟模式不改变状态。 */
    public TemperedFluid drain(long maxAmount, boolean simulate) {
        if (safety.ruptured() || isEmpty() || maxAmount <= 0) {
            return TemperedFluid.EMPTY;
        }
        long taken = Math.min(amount, maxAmount);
        TemperedFluid out = new TemperedFluid(fluid, taken, temperature, pressurePa, purity);
        if (!simulate) {
            amount -= taken;
            if (amount <= 0) {
                resetContents();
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
        resetContents();
        sink.fluid(portion);
    }

    private void resetContents() {
        fluid = Fluids.EMPTY;
        amount = 0;
        temperature = Temperature.AMBIENT;
        pressurePa = Units.ATMOSPHERE_PA;
        purity = TemperedFluid.DEFAULT_PURITY;
    }

    // ---------------- 存读档 ----------------

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (!isEmpty()) {
            tag.putString("fluid", BuiltInRegistries.FLUID.getKey(fluid).toString());
            tag.putLong("amount", amount);
            tag.putInt("temperature", temperature);
            tag.putLong("pressure", pressurePa);
            tag.putString("purity", purity.getSerializedName());
        }
        safety.save(tag);
        tag.putLong("overflowed", overflowed);
        return tag;
    }

    public void load(CompoundTag tag) {
        loadInternal(tag, false);
    }

    /**
     * 容量缩小（拆外层球壳）后重建罐体用：保留全部存量（可暂时超过新容量），
     * 只出不进，直到存量回落到容量以下。
     */
    public void loadKeepingOverflow(CompoundTag tag) {
        loadInternal(tag, true);
    }

    private void loadInternal(CompoundTag tag, boolean keepOverflow) {
        fluid = Fluids.EMPTY;
        amount = 0;
        temperature = Temperature.AMBIENT;
        pressurePa = Units.ATMOSPHERE_PA;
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
                    pressurePa = Math.min(maxPressurePa(), Math.max(Units.ATMOSPHERE_PA, tag.getLong("pressure")));
                    purity = parsePurity(tag.getString("purity"));
                }
            }
        }
        safety.load(tag);
        overflowed = Math.max(0, tag.getLong("overflowed"));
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
