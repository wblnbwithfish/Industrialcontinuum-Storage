package io.github.muxue1230.mi.storage.neoforge.sphere;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.storage.logic.SphereGeometry;
import io.github.muxue1230.mi.storage.logic.SphereTank;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.tank.TankDropSink;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;

/**
 * 球罐方块实体（S3）：球形外壳几何成型 + 设计压力上限 + 安全阀泄压。
 *
 * <p>几何在 {@link SphereGeometry}（外径 9–15，控制器在球心），容量 = 净容积 m³ × 1000 mB；
 * 数值在 {@link SphereTank}。外壳增删/邻居变化时重校验；未成型拒收新料、保留存量且可出料。</p>
 */
public class SphereTankBlockEntity extends BlockEntity implements FluidEndpoint, ControlPoint, DataPointProvider {
    private static final String TAG_TANK = "tank";
    private static final String TAG_LABEL = "label";
    private static final String TAG_DISPLAY_FLUID = "DisplayFluid";
    private static final String TAG_DISPLAY_FILL = "DisplayFill";
    private static final String TAG_DISPLAY_FORMED = "DisplayFormed";
    private static final String TAG_DISPLAY_RUPTURED = "DisplayRuptured";

    @Nullable
    private SphereTank tank;
    /** 尚未按几何容量建罐的读档暂存（原样保存的 SphereTank tag）。 */
    @Nullable
    private CompoundTag pending;
    @Nullable
    private SphereGeometry.Shape shape;
    private String label = "";
    /** 上次几何扫描碰到未加载区块：保留原状态，待区块加载后按退避重试（20→40→…→400 tick 封顶）。 */
    private boolean awaitingChunks;
    private int retryDelay = 10;
    private long nextRetryTick;
    private boolean contentsDropped;

    /** 仅客户端渲染用的瞬态显示字段（永不写入磁盘存档）。 */
    @Nullable
    private ResourceLocation displayFluidId;
    private float displayFill;
    private boolean displayFormed;
    private boolean displayRuptured;

    public SphereTankBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.SPHERE_TANK.get(), pos, state);
    }

    /** 标记内容已处理（创造模式破坏不外泄流体时调用）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    /** 拆除球罐时外泄剩余液体（含尚未成型的 pending NBT 存量）并清空库存。 */
    public boolean dropContents(Level level, BlockPos pos) {
        if (contentsDropped) {
            return false;
        }
        contentsDropped = true;
        if (tank == null && pending != null) {
            long cap = Math.max(1L, shape != null ? shape.capacityMb() : 1L);
            SphereTank materialized = new SphereTank(cap);
            materialized.loadKeepingOverflow(pending);
            pending = null;
            if (materialized.isEmpty()) {
                setChanged();
                return false;
            }
            materialized.dismantle(TankDropSink.liquid(level, pos));
            setChanged();
            syncToClient();
            return true;
        }
        pending = null;
        if (tank == null || tank.isEmpty()) {
            return false;
        }
        tank.dismantle(TankDropSink.liquid(level, pos));
        setChanged();
        syncToClient();
        return true;
    }

    @Nullable
    public ResourceLocation displayFluidId() {
        return displayFluidId;
    }

    public float displayFill() {
        return displayFill;
    }

    public boolean displayFormed() {
        return displayFormed;
    }

    public boolean displayRuptured() {
        return displayRuptured;
    }

    private void syncToClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    // ---------------- 几何 / 成型 ----------------

    public boolean formed() {
        return shape != null;
    }

    @Nullable
    public SphereGeometry.Shape shape() {
        return shape;
    }

    public int diameter() {
        return shape == null ? 0 : shape.diameter();
    }

    public int volumeM3() {
        return shape == null ? 0 : shape.interiorVolumeM3();
    }

    public long capacityMb() {
        if (shape == null) {
            return 0L;
        }
        return tank != null ? tank.capacity() : shape.capacityMb();
    }

    @Nullable
    public SphereTank tank() {
        return tank;
    }

    public long amount() {
        return tank == null ? 0L : tank.amount();
    }

    public long vented() {
        return tank == null ? 0L : tank.vented();
    }

    /** 仅成型/成员变动时调用：重新扫描球壳并按新容积重建罐体（保留存量）。 */
    public void revalidateShape() {
        revalidateShape(true);
    }

    private void revalidateShape(boolean notifyClient) {
        if (isRemoved() || !(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        boolean[] sawUnloaded = {false};
        SphereGeometry.Shape next = SphereGeometry.detect(offset -> {
            BlockPos p = worldPosition.offset(offset);
            if (!serverLevel.isLoaded(p)) {
                sawUnloaded[0] = true;
                return false;
            }
            return serverLevel.getBlockState(p).is(MiStorageBlocks.SPHERE_SHELL.get());
        });
        // 区块未加载时本次按未成型处理，但记下待重试并指数退避；外壳方块变化会立即触发重算
        awaitingChunks = sawUnloaded[0];
        if (awaitingChunks) {
            retryDelay = Math.min(400, retryDelay * 2);
            nextRetryTick = serverLevel.getGameTime() + retryDelay;
        } else {
            retryDelay = 10;
        }
        boolean changed = !Objects.equals(shape, next);
        shape = next;
        if (next != null) {
            if (pending != null) {
                SphereTank rebuilt = new SphereTank(next.capacityMb());
                rebuilt.loadKeepingOverflow(pending);
                tank = rebuilt;
                pending = null;
            } else if (tank != null && tank.capacity() != next.capacityMb()) {
                CompoundTag saved = tank.save();
                SphereTank rebuilt = new SphereTank(next.capacityMb());
                rebuilt.loadKeepingOverflow(saved);
                tank = rebuilt;
            }
        }
        if (changed) {
            setChanged();
            if (notifyClient && !awaitingChunks) {
                syncToClient();
            }
        }
    }

    // ---------------- FluidEndpoint ----------------

    @Override
    public TemperedFluid offer() {
        return tank == null ? TemperedFluid.EMPTY : tank.offer();
    }

    @Override
    public TemperedFluid take(long maxAmount) {
        return drain(maxAmount, false);
    }

    @Override
    public long receive(TemperedFluid incoming, boolean simulate) {
        if (!formed() || incoming == null || incoming.isEmpty()) {
            return 0;
        }
        if (tank == null) {
            if (simulate) {
                return new SphereTank(shape.capacityMb()).receive(incoming, true);
            }
            tank = new SphereTank(shape.capacityMb());
        }
        boolean beforeRuptured = tank.ruptured();
        long beforeAmount = tank.amount();
        long beforeVented = tank.vented();
        long beforeOverflow = tank.overflowed();
        long accepted = tank.receive(incoming, simulate);
        if (!simulate && (accepted > 0 || beforeRuptured != tank.ruptured()
                || beforeAmount != tank.amount() || beforeVented != tank.vented()
                || beforeOverflow != tank.overflowed())) {
            setChanged();
            if (accepted > 0 || beforeRuptured != tank.ruptured() || beforeAmount != tank.amount()) {
                syncToClient();
            }
        }
        return accepted;
    }

    /** 超压损毁状态。 */
    public boolean ruptured() {
        return tank != null && tank.ruptured();
    }

    /** 修复损毁（清空后恢复可用）；返回是否发生修复。 */
    public boolean repair() {
        if (tank != null && tank.repair()) {
            setChanged();
            syncToClient();
            return true;
        }
        return false;
    }

    /** 按罐内记录压力抽出至多 {@code maxAmount}；未成型时仍允许出料。 */
    public TemperedFluid drain(long maxAmount, boolean simulate) {
        if (tank == null) {
            return TemperedFluid.EMPTY;
        }
        TemperedFluid out = tank.drain(maxAmount, simulate);
        if (!simulate && !out.isEmpty()) {
            setChanged();
            syncToClient();
        }
        return out;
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
                return amount();
            case "CAPACITY":
                return capacityMb();
            case "FILL":
                return tank == null ? 0.0 : tank.fillPercent();
            case "PRESSURE_BAR":
                return tank == null ? 1.0 : tank.pressureBar();
            case "TEMPERATURE":
                return tank == null ? Temperature.toCelsius(Temperature.AMBIENT)
                        : Temperature.toCelsius(tank.temperature());
            case "VENTED":
                return vented();
            case "OVERFLOWED":
                return tank == null ? 0.0 : tank.overflowed();
            case "MAX_PRESSURE_BAR":
                return SphereTank.MAX_PRESSURE_BAR;
            case "SAFETY_VALVE_BAR":
                return SphereTank.SAFETY_VALVE_BAR;
            case "FORMED":
                return formed() ? 1.0 : 0.0;
            case "DIAMETER":
                return diameter();
            case "VOLUME":
                return volumeM3();
            case "RUPTURED":
                return ruptured() ? 1.0 : 0.0;
            default:
                return 0.0;
        }
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        sink.put("amount", amount());
        sink.put("capacity", capacityMb());
        sink.put("pressure_bar", tank == null ? 1.0 : tank.pressureBar());
        sink.put("temperature", tank == null ? Temperature.toCelsius(Temperature.AMBIENT)
                : Temperature.toCelsius(tank.temperature()));
        sink.put("max_pressure_bar", SphereTank.MAX_PRESSURE_BAR);
        sink.put("safety_valve_bar", SphereTank.SAFETY_VALVE_BAR);
        sink.put("formed", formed());
        sink.put("diameter", diameter());
        sink.put("volume", volumeM3());
        sink.put("vented", vented());
        sink.put("overflowed", tank == null ? 0L : tank.overflowed());
        sink.put("ruptured", ruptured());
    }

    // ---------------- 存读档 ----------------

    public static void serverTick(Level level, BlockPos pos, BlockState state, SphereTankBlockEntity be) {
        if (be.awaitingChunks && level.getGameTime() >= be.nextRetryTick) {
            be.revalidateShape();
        }
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        revalidateShape(false);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!label.isEmpty()) {
            tag.putString(TAG_LABEL, label);
        }
        if (tank != null) {
            tag.put(TAG_TANK, tank.save());
        } else if (pending != null) {
            tag.put(TAG_TANK, pending.copy());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        boolean displayOnly = (tag.contains(TAG_DISPLAY_FILL) || tag.contains(TAG_DISPLAY_FORMED)
                || tag.contains(TAG_DISPLAY_RUPTURED) || tag.contains(TAG_DISPLAY_FLUID))
                && !tag.contains(TAG_TANK) && !tag.contains(TAG_LABEL);
        if (displayOnly) {
            return;
        }
        label = tag.getString(TAG_LABEL);
        tank = null;
        pending = tag.contains(TAG_TANK) ? tag.getCompound(TAG_TANK).copy() : null;
        revalidateShape(false);
    }

    // ---------------- 客户端同步（仅轻量液位与状态摘要） ----------------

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
        TemperedFluid stored = tank == null ? TemperedFluid.EMPTY : tank.stored();
        if (!stored.isEmpty() && stored.fluid() != Fluids.EMPTY) {
            tag.putString(TAG_DISPLAY_FLUID, BuiltInRegistries.FLUID.getKey(stored.fluid()).toString());
        }
        long cap = capacityMb();
        float fill = cap <= 0 ? 0.0F : Math.min(1.0F, Math.max(0.0F, amount() / (float) cap));
        tag.putFloat(TAG_DISPLAY_FILL, fill);
        tag.putBoolean(TAG_DISPLAY_FORMED, formed());
        tag.putBoolean(TAG_DISPLAY_RUPTURED, ruptured());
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
        displayFormed = tag.getBoolean(TAG_DISPLAY_FORMED);
        displayRuptured = tag.getBoolean(TAG_DISPLAY_RUPTURED);
    }
}
