package io.github.muxue1230.mi.storage.neoforge.tank;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.storage.logic.AtmosphericTank;
import io.github.muxue1230.mi.storage.logic.BermCheck;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.MiStorageConfig;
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
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 常压立式储罐方块实体（S2a）。
 *
 * <p>纯数值在 {@link AtmosphericTank}；本类负责：</p>
 * <ul>
 *   <li>防火堤成型/变动校验（{@link BermCheck}，放置/邻居变化/堤方块变化时触发，不每 tick 扫描）；</li>
 *   <li>满罐溢流且无堤时把待外泄量落到罐周围空气（每格 1000 mB 源，最多 8 格）；</li>
 *   <li>对外暴露 {@link FluidEndpoint}（Core 管网经能力调用）、{@link ControlPoint} 与数据点。</li>
 * </ul>
 */
public class AtmTankBlockEntity extends BlockEntity implements FluidEndpoint, ControlPoint, DataPointProvider {
    private static final String TAG_TANK = "tank";
    private static final String TAG_LABEL = "label";
    private static final String TAG_DISPLAY_FLUID = "DisplayFluid";
    private static final String TAG_DISPLAY_FILL = "DisplayFill";
    private static final int MAX_SPILL_BLOCKS = 8;
    private static final long MB_PER_SPILL_BLOCK = Units.BUCKET_MB;

    private final AtmosphericTank tank;
    private String label = "";
    /** 上次堤校验碰到未加载区块：保留原状态，待区块加载后按退避重试（20→40→…→400 tick 封顶）。 */
    private boolean awaitingChunks;
    private int retryDelay = 10;
    private long nextRetryTick;
    private boolean contentsDropped;

    /** 仅客户端渲染用的瞬态显示字段（永不写入磁盘存档）。 */
    @Nullable
    private ResourceLocation displayFluidId;
    private float displayFill;

    public AtmTankBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.ATM_TANK.get(), pos, state);
        long capacity = AtmosphericTank.capacityOf(MiStorageConfig.atmTankCapacityCubicMeters());
        long rating = Math.max(1L, Units.bar(MiStorageConfig.atmTankMaxPressureBar()));
        this.tank = new AtmosphericTank(capacity, rating);
    }

    public AtmosphericTank tank() {
        return tank;
    }

    @Nullable
    public ResourceLocation displayFluidId() {
        return displayFluidId;
    }

    public float displayFill() {
        return displayFill;
    }

    private void syncToClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    /** 标记内容已处理（创造模式破坏不外泄流体时调用）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    /** 拆除储罐时按 {@link TankDropSink} 外泄剩余液体并清空罐内库存。 */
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
        syncToClient();
        return true;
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
            syncToClient();
        }
        return out;
    }

    @Override
    public long receive(TemperedFluid incoming, boolean simulate) {
        long beforeOverflow = tank.overflowed();
        long beforeRejects = tank.overpressureRejects();
        long accepted = tank.receive(incoming, simulate);
        boolean counted = tank.overflowed() != beforeOverflow || tank.overpressureRejects() != beforeRejects;
        if (!simulate && (accepted > 0 || counted || tank.spilled() > 0)) {
            spillToWorld();
            setChanged();
            if (accepted > 0) {
                syncToClient();
            }
        }
        return accepted;
    }

    // ---------------- 防火堤校验与外溢 ----------------

    /** 重新校验防火堤围护（仅成型/变动时调用）。 */
    public void revalidateBerm() {
        revalidateBerm(true);
    }

    private void revalidateBerm(boolean notifyClient) {
        if (isRemoved() || !(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        boolean[] sawUnloaded = {false};
        BermCheck.Enclosure enclosure = BermCheck.check(worldPosition, BermCheck.MAX_RADIUS, pos -> {
            if (!serverLevel.isLoaded(pos)) {
                sawUnloaded[0] = true;
                return false;
            }
            return serverLevel.getBlockState(pos).is(MiStorageBlocks.BERM.get());
        });
        // 堤环未在已加载区域内成环且扫到了未加载区块：可能只是区块还没加载，退避重试而不是直接判无堤
        awaitingChunks = sawUnloaded[0] && !enclosure.valid();
        if (awaitingChunks) {
            retryDelay = Math.min(400, retryDelay * 2);
            nextRetryTick = serverLevel.getGameTime() + retryDelay;
        } else {
            retryDelay = 10;
        }
        // 扫描不完整（堤环可能在未加载区块里）时不改动围护状态：保留存档/上次的判定，等重试后再定
        if (!awaitingChunks && tank.contained() != enclosure.valid()) {
            tank.setContained(enclosure.valid());
            setChanged();
            if (notifyClient) {
                syncToClient();
            }
        }
    }

    private void spillToWorld() {
        if (tank.spilled() <= 0 || !(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        TemperedFluid stored = tank.stored();
        if (stored.isEmpty()) {
            tank.clearSpilled();
            return;
        }
        FluidState fluidState = stored.fluid().defaultFluidState();
        if (fluidState.isEmpty() || fluidState.createLegacyBlock().isAir()) {
            tank.clearSpilled();
            return;
        }
        int budget = (int) Math.min(MAX_SPILL_BLOCKS,
                Math.max(1L, (tank.spilled() + MB_PER_SPILL_BLOCK - 1) / MB_PER_SPILL_BLOCK));
        int placed = 0;
        for (int dy = 0; dy <= 1 && placed < budget; dy++) {
            for (int dx = -1; dx <= 1 && placed < budget; dx++) {
                for (int dz = -1; dz <= 1 && placed < budget; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockPos spillPos = worldPosition.offset(dx, dy, dz);
                    if (!serverLevel.isInWorldBounds(spillPos) || !serverLevel.isLoaded(spillPos)) {
                        continue;
                    }
                    if (serverLevel.getBlockState(spillPos).canBeReplaced()) {
                        serverLevel.setBlockAndUpdate(spillPos, fluidState.createLegacyBlock());
                        placed++;
                    }
                }
            }
        }
        tank.clearSpilled();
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
            case "CONTAINED":
                return tank.contained() ? 1.0 : 0.0;
            case "SPILLED":
                return tank.spilled();
            case "OVERFLOW":
                return tank.overflowed();
            case "OVERPRESSURE":
                return tank.overpressureRejects();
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
        sink.put("contained", tank.contained());
        sink.put("spilled", tank.spilled());
        sink.put("overflow", tank.overflowed());
        sink.put("overpressure", tank.overpressureRejects());
    }

    // ---------------- 存读档 ----------------

    public static void serverTick(Level level, BlockPos pos, BlockState state, AtmTankBlockEntity be) {
        if (be.awaitingChunks && level.getGameTime() >= be.nextRetryTick) {
            be.revalidateBerm();
        }
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        revalidateBerm(false);
    }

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
        revalidateBerm(false);
    }

    // ---------------- 客户端同步（仅轻量液位摘要） ----------------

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
        float fill = tank.capacity() <= 0 ? 0.0F
                : Math.min(1.0F, Math.max(0.0F, tank.amount() / (float) tank.capacity()));
        tag.putFloat(TAG_DISPLAY_FILL, fill);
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
    }
}
