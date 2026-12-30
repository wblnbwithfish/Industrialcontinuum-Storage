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
 * 低温储罐（S3）的纯逻辑：大容量单液储存 + 持续蒸发损耗（boil-off）。
 *
 * <ul>
 *   <li><b>容量</b>：{@code volumeM3 × 1000 mB}，体积限制 200–2000 m³；</li>
 *   <li><b>单罐单液</b>：不同流体来料拒收（返回 0）；满罐超出部分记 {@code overflowed}；</li>
 *   <li><b>蒸发损耗</b>：每 tick 按存量 × 蒸发率损耗（蒸发率单位 ‰/秒，默认 1.0 ‰/s），
 *       累计记入 {@code boiledOff}；存量归零后罐体清空。低温流体需再液化或保冷来抵消损耗；</li>
 *   <li><b>输出</b>：按常压 {@link Units#ATMOSPHERE_PA} 抽出；温度按存量加权、纯度取低。</li>
 * </ul>
 *
 * <p>本类只做数值与状态，不碰世界；每 tick 驱动由加载器侧方块实体负责。</p>
 */
public final class CryoTank implements FluidEndpoint {
    public static final long MIN_VOLUME_M3 = 200;
    public static final long MAX_VOLUME_M3 = 2000;
    public static final long DEFAULT_VOLUME_M3 = 500;
    public static final double DEFAULT_BOIL_OFF_PERMILLE_PER_SECOND = 1.0;
    public static final int DEFAULT_ENERGY_CAPACITY = 10000;
    public static final int DEFAULT_COOLING_FE_PER_TICK = 40;

    /** 每 tick 蒸发量的定点分母：1e6（‰×1000）× 20 tick/秒。 */
    private static final long BOIL_OFF_DENOMINATOR_PER_TICK = 20L * 1_000_000L;

    private final long capacity;
    /** 每秒蒸发比例分子：‰/秒 × 1000，分母 1e6。 */
    private final long boilOffNumerator;
    private final int energyCapacity;
    private final int coolingFePerTick;

    private Fluid fluid = Fluids.EMPTY;
    private long amount;
    private int temperature = Temperature.AMBIENT;
    private PurityGrade purity = TemperedFluid.DEFAULT_PURITY;

    private long boiledOff;
    private long overflowed;
    private long boilOffAccumulator;
    private int energyStored;
    private boolean activeCooling;

    public CryoTank(long capacityMb, double boilOffPermillePerSecond) {
        this(capacityMb, boilOffPermillePerSecond, DEFAULT_ENERGY_CAPACITY, DEFAULT_COOLING_FE_PER_TICK);
    }

    public CryoTank(long capacityMb, double boilOffPermillePerSecond, int energyCapacity, int coolingFePerTick) {
        if (capacityMb <= 0) {
            throw new IllegalArgumentException("容量必须为正: " + capacityMb);
        }
        if (boilOffPermillePerSecond < 0.0) {
            throw new IllegalArgumentException("蒸发率不能为负: " + boilOffPermillePerSecond);
        }
        if (energyCapacity < 0) {
            throw new IllegalArgumentException("能量容量不能为负: " + energyCapacity);
        }
        if (coolingFePerTick < 0) {
            throw new IllegalArgumentException("保冷耗能不能为负: " + coolingFePerTick);
        }
        this.capacity = capacityMb;
        this.boilOffNumerator = Math.round(boilOffPermillePerSecond * 1000.0);
        this.energyCapacity = energyCapacity;
        this.coolingFePerTick = coolingFePerTick;
    }

    /** 把体积（m³）夹到 200–2000 并换算成 mB。 */
    public static long capacityOf(long volumeM3) {
        long clamped = Math.max(MIN_VOLUME_M3, Math.min(MAX_VOLUME_M3, volumeM3));
        return clamped * Units.CUBIC_METER_MB;
    }

    public long capacity() {
        return capacity;
    }

    /** 每秒蒸发比例（‰/s）。 */
    public double boilOffPermillePerSecond() {
        return boilOffNumerator / 1000.0;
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

    public long boiledOff() {
        return boiledOff;
    }

    public long overflowed() {
        return overflowed;
    }

    public int energyCapacity() {
        return energyCapacity;
    }

    public int energyStored() {
        return energyStored;
    }

    public int coolingFePerTick() {
        return coolingFePerTick;
    }

    public boolean activeCooling() {
        return activeCooling;
    }

    public void setEnergyStored(int energy) {
        this.energyStored = Math.max(0, Math.min(energyCapacity, energy));
    }

    /** 接收 FE 能量用于主动保冷；模拟模式不改变状态。 */
    public int receiveEnergy(int maxReceive, boolean simulate) {
        if (maxReceive <= 0 || energyCapacity <= 0) {
            return 0;
        }
        int accepted = Math.min(maxReceive, energyCapacity - energyStored);
        if (!simulate && accepted > 0) {
            energyStored += accepted;
        }
        return accepted;
    }

    /** 罐内流体（常压）；空罐返回 {@link TemperedFluid#EMPTY}。 */
    public TemperedFluid stored() {
        if (isEmpty()) {
            return TemperedFluid.EMPTY;
        }
        return new TemperedFluid(fluid, amount, temperature, Units.ATMOSPHERE_PA, purity);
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
        }
        return accepted;
    }

    /** 按常压抽出至多 {@code maxAmount}；模拟模式不改变状态。 */
    public TemperedFluid drain(long maxAmount, boolean simulate) {
        if (isEmpty() || maxAmount <= 0) {
            return TemperedFluid.EMPTY;
        }
        long taken = Math.min(amount, maxAmount);
        TemperedFluid out = new TemperedFluid(fluid, taken, temperature, Units.ATMOSPHERE_PA, purity);
        if (!simulate) {
            amount -= taken;
            if (amount <= 0) {
                resetContents();
            }
        }
        return out;
    }

    /**
     * 推进一 tick 的保冷与蒸发损耗，返回本 tick 蒸发掉的 mB（空罐或蒸发率为 0 返回 0）。
     *
     * <p>罐内有液且电量足够（{@code energyStored >= coolingFePerTick} 且 {@code coolingFePerTick > 0}）时
     * 消耗 FE 主动保冷，完全抑制蒸发；空罐不耗电；电量不足时停止保冷并按累加器计算蒸发。</p>
     */
    public long tick() {
        if (isEmpty()) {
            activeCooling = false;
            return 0;
        }
        if (coolingFePerTick > 0 && energyStored >= coolingFePerTick) {
            energyStored -= coolingFePerTick;
            activeCooling = true;
            return 0;
        }
        activeCooling = false;
        if (boilOffNumerator <= 0) {
            return 0;
        }
        boilOffAccumulator += amount * boilOffNumerator;
        long loss = boilOffAccumulator / BOIL_OFF_DENOMINATOR_PER_TICK;
        if (loss <= 0) {
            return 0;
        }
        boilOffAccumulator -= loss * BOIL_OFF_DENOMINATOR_PER_TICK;
        if (loss >= amount) {
            loss = amount;
            boilOffAccumulator = 0;
        }
        amount -= loss;
        boiledOff += loss;
        if (amount <= 0) {
            resetContents();
        }
        return loss;
    }

    /** 拆罐时整份移交流体（保留低温、压力与纯度）并清空罐内库存。 */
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
        purity = TemperedFluid.DEFAULT_PURITY;
        boilOffAccumulator = 0;
        activeCooling = false;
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
        tag.putLong("boiled_off", boiledOff);
        tag.putLong("overflowed", overflowed);
        tag.putLong("boil_off_acc", boilOffAccumulator);
        if (energyStored > 0) {
            tag.putInt("energy", energyStored);
        }
        if (activeCooling) {
            tag.putBoolean("active_cooling", true);
        }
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
        boiledOff = Math.max(0, tag.getLong("boiled_off"));
        overflowed = Math.max(0, tag.getLong("overflowed"));
        boilOffAccumulator = Math.max(0, tag.getLong("boil_off_acc"));
        energyStored = Math.max(0, Math.min(energyCapacity, tag.getInt("energy")));
        activeCooling = !isEmpty() && coolingFePerTick > 0 && tag.getBoolean("active_cooling");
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
