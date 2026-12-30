package io.github.muxue1230.mi.storage.neoforge.cryo;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.EnergyPort;
import io.github.muxue1230.mi.api.energy.VoltageTier;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 低温储罐方块实体（S3）：大容量储存 + 持续蒸发损耗。
 *
 * <p>纯数值在 {@link CryoTank}；本类暴露 {@link FluidEndpoint}（Core 管网经能力调用）、
 * {@link EnergyPort}（MI 原生焦耳/瓦特能源端口）、{@link ControlPoint} 与数据点，并负责每 tick 蒸发、标签与存读档。</p>
 */
public class CryoTankBlockEntity extends BlockEntity implements FluidEndpoint, EnergyPort, ControlPoint, DataPointProvider {
    private static final String TAG_TANK = "tank";
    private static final String TAG_LABEL = "label";
    private static final String TAG_DISPLAY_FLUID = "DisplayFluid";
    private static final String TAG_DISPLAY_FILL = "DisplayFill";
    private static final String TAG_DISPLAY_COOLING = "DisplayCooling";

    private final CryoTank tank;
    private String label = "";
    private boolean contentsDropped;

    /** 仅客户端渲染用的瞬态显示字段（永不写入磁盘存档）。 */
    @Nullable
    private ResourceLocation displayFluidId;
    private float displayFill;
    private boolean displayCooling;

    /** 服务端节流缓存：仅当清空、流体变化、主动保冷状态变化或 1% 液位桶变化时才同步客户端。 */
    private Fluid lastSyncedFluid = Fluids.EMPTY;
    private int lastSyncedFillBucket = -1;
    private boolean lastSyncedCooling;

    public CryoTankBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.CRYO_TANK.get(), pos, state);
        long capacity = CryoTank.capacityOf(MiStorageConfig.cryoTankCapacityCubicMeters());
        this.tank = new CryoTank(capacity, MiStorageConfig.cryoTankBoilOffPermillePerSecond(),
                CryoTank.DEFAULT_ENERGY_CAPACITY_JOULES, MiStorageConfig.cryoTankCoolingPowerWatts());
    }

    public CryoTank tank() {
        return tank;
    }

    @Nullable
    public ResourceLocation displayFluidId() {
        return displayFluidId;
    }

    public float displayFill() {
        return displayFill;
    }

    public boolean displayCooling() {
        return displayCooling;
    }

    private float currentFill() {
        return tank.capacity() <= 0 ? 0.0F
                : Math.min(1.0F, Math.max(0.0F, tank.amount() / (float) tank.capacity()));
    }

    private void snapshotSyncedState() {
        lastSyncedFluid = tank.isEmpty() ? Fluids.EMPTY : tank.stored().fluid();
        lastSyncedFillBucket = tank.isEmpty() ? -1 : Math.round(currentFill() * 100.0F);
        lastSyncedCooling = tank.activeCooling();
    }

    private void syncIfDisplayChanged() {
        Fluid currentFluid = tank.isEmpty() ? Fluids.EMPTY : tank.stored().fluid();
        int bucket = tank.isEmpty() ? -1 : Math.round(currentFill() * 100.0F);
        boolean cooling = tank.activeCooling();
        if (currentFluid != lastSyncedFluid || bucket != lastSyncedFillBucket || cooling != lastSyncedCooling) {
            lastSyncedFluid = currentFluid;
            lastSyncedFillBucket = bucket;
            lastSyncedCooling = cooling;
            if (level != null && !level.isClientSide) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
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
        syncIfDisplayChanged();
        return true;
    }

    // ---------------- EnergyPort（MI 原生焦耳/瓦特，仅接收） ----------------

    @Override
    public EnergyMedium medium() {
        return tank.medium();
    }

    @Override
    @Nullable
    public VoltageTier tier() {
        return tank.tier();
    }

    @Override
    public CurrentType currentType() {
        return tank.currentType();
    }

    @Override
    public long acceptable() {
        return tank.acceptable();
    }

    @Override
    public long available() {
        return tank.available();
    }

    /** 接收电能（焦耳 J）用于主动保冷；真实接收时标记存档变化并在状态变化时同步客户端。 */
    @Override
    public long insert(long joules, boolean simulate) {
        long accepted = tank.insert(joules, simulate);
        if (!simulate && accepted > 0L) {
            setChanged();
            syncIfDisplayChanged();
        }
        return accepted;
    }

    @Override
    public long extract(long joules, boolean simulate) {
        return tank.extract(joules, simulate);
    }

    /** 服务端每 tick 驱动保冷与蒸发损耗。 */
    public static void serverTick(Level level, BlockPos pos, BlockState state, CryoTankBlockEntity be) {
        long energyBefore = be.tank.energyStoredJoules();
        boolean coolingBefore = be.tank.activeCooling();
        long boiled = be.tank.tick();
        if (boiled > 0 || be.tank.energyStoredJoules() != energyBefore || be.tank.activeCooling() != coolingBefore) {
            be.setChanged();
            be.syncIfDisplayChanged();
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
            syncIfDisplayChanged();
        }
        return out;
    }

    @Override
    public long receive(TemperedFluid incoming, boolean simulate) {
        long beforeOverflow = tank.overflowed();
        long accepted = tank.receive(incoming, simulate);
        if (!simulate && (accepted > 0 || tank.overflowed() != beforeOverflow)) {
            setChanged();
            if (accepted > 0) {
                syncIfDisplayChanged();
            }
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
            case "ENERGY":
                return tank.energyStoredJoules();
            case "ENERGY_CAPACITY":
                return tank.energyCapacityJoules();
            case "COOLING_POWER":
                return tank.coolingPowerWatts();
            case "ACTIVE_COOLING":
                return tank.activeCooling() ? 1.0 : 0.0;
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
        sink.put("energy", tank.energyStoredJoules());
        sink.put("energy_capacity", tank.energyCapacityJoules());
        sink.put("cooling_power", tank.coolingPowerWatts());
        sink.put("active_cooling", tank.activeCooling());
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
        if (tag.contains(TAG_LABEL)) {
            label = tag.getString(TAG_LABEL);
        } else if (tag.contains(TAG_TANK)) {
            label = "";
        }
        if (tag.contains(TAG_TANK)) {
            tank.loadKeepingOverflow(tag.getCompound(TAG_TANK));
        }
        snapshotSyncedState();
    }

    // ---------------- 客户端同步（节流液位摘要） ----------------

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt,
                             HolderLookup.Provider lookupProvider) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag, lookupProvider);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        TemperedFluid stored = tank.stored();
        if (!stored.isEmpty() && stored.fluid() != Fluids.EMPTY) {
            tag.putString(TAG_DISPLAY_FLUID, BuiltInRegistries.FLUID.getKey(stored.fluid()).toString());
        }
        tag.putFloat(TAG_DISPLAY_FILL, currentFill());
        if (tank.activeCooling()) {
            tag.putBoolean(TAG_DISPLAY_COOLING, true);
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider lookupProvider) {
        displayFluidId = tag.contains(TAG_DISPLAY_FLUID)
                ? ResourceLocation.tryParse(tag.getString(TAG_DISPLAY_FLUID))
                : null;
        displayFill = tag.contains(TAG_DISPLAY_FILL)
                ? Math.min(1.0F, Math.max(0.0F, tag.getFloat(TAG_DISPLAY_FILL)))
                : 0.0F;
        displayCooling = tag.getBoolean(TAG_DISPLAY_COOLING);
    }
}
