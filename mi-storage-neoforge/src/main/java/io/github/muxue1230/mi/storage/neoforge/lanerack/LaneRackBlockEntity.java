package io.github.muxue1230.mi.storage.neoforge.lanerack;

import io.github.muxue1230.mi.storage.port.StorageControl;
import io.github.muxue1230.mi.storage.port.StorageEvents;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.data.WarehouseDirectory;
import io.github.muxue1230.mi.storage.logic.LaneRack;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import io.github.muxue1230.mi.storage.port.StorageHost;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * 驶入式 / 重力货架方块实体（S2a）：FIFO/LIFO 巷道存取。
 *
 * <p>纯逻辑在 {@link LaneRack}；本类暴露 {@link ItemEndpoint}（Core 物流经能力调用）、
 * {@link ControlPoint} 与数据点，并负责标签、存读档与拆除掉落。</p>
 */
public class LaneRackBlockEntity extends BlockEntity implements StorageHost, ControlPoint, DataPointProvider {
    private static final String TAG_LABEL = "label";
    private static final String TAG_LANES = "lanes";

    private final LaneRack rack;
    private String label = "";
    /** 内容是否已处理，避免 playerWillDestroy 与 onRemove 双掉（或创造模式误掉）。 */
    private boolean contentsDropped;

    public LaneRackBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.LANE_RACK.get(), pos, state);
        LaneRack.Mode mode = state.getBlock() instanceof LaneRackBlock block ? block.mode() : LaneRack.Mode.LIFO;
        this.rack = new LaneRack(mode, LaneRack.DEFAULT_LANES, LaneRack.DEFAULT_DEPTH);
    }

    public LaneRack rack() {
        return rack;
    }

    // ---------------- ItemEndpoint ----------------

    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack leftover = rack.insert(stack, simulate);
        int accepted = stack.getCount() - (leftover == null ? 0 : leftover.getCount());
        if (!simulate && accepted > 0) {
            setChanged();
            fireEvent(StorageEvent.Kind.STORE, stack.copyWithCount(accepted));
        }
        return leftover == null ? ItemStack.EMPTY : leftover;
    }

    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        ItemStack out = rack.extract(filter, maxCount, simulate);
        if (!simulate && !out.isEmpty()) {
            setChanged();
            fireEvent(StorageEvent.Kind.RETRIEVE, out.copy());
        }
        return out;
    }

    /** 从指定巷道队首出库（ItemHandler 按槽位取货用）。 */
    public ItemStack extractLane(int lane, int maxCount, boolean simulate) {
        ItemStack out = rack.extractFromLane(lane, s -> true, maxCount, simulate);
        if (!simulate && !out.isEmpty()) {
            setChanged();
            fireEvent(StorageEvent.Kind.RETRIEVE, out.copy());
        }
        return out;
    }

    private void fireEvent(StorageEvent.Kind kind, ItemStack stack) {
        if (getLevel() instanceof ServerLevel serverLevel) {
            StorageEvents.fire(serverLevel, worldPosition, kind, stack);
        }
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        return rack.count(filter);
    }

    // ---------------- StorageHost ----------------

    @Override
    public int slots() {
        return rack.slots();
    }

    @Override
    public int occupied() {
        return rack.occupied();
    }

    @Override
    public long totalCount() {
        return rack.count(null);
    }

    /** 按「巷道 × 深度」展开成库位索引快照：第 lane 条巷道第 i 个托盘落在 lane*depth + i。 */
    @Override
    public List<ItemStack> snapshot() {
        int total = rack.slots();
        List<ItemStack> out = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            out.add(ItemStack.EMPTY);
        }
        for (int lane = 0; lane < rack.lanes(); lane++) {
            List<ItemStack> row = rack.laneSnapshot(lane);
            int base = lane * rack.depth();
            for (int i = 0; i < row.size() && base + i < total; i++) {
                out.set(base + i, row.get(i));
            }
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
        syncDirectory();
    }

    /** 把本控制器登记到本维度的库位数据库（标签 → 坐标），供 LOC_* 指令按标签解析目标。 */
    private void syncDirectory() {
        if (isRemoved() || !(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        WarehouseDirectory.get(serverLevel).register(worldPosition, label, rack.slots());
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        syncDirectory();
    }

    @Override
    public double readControl(String key) {
        String name = key == null ? "" : key.toUpperCase(Locale.ROOT);
        switch (name) {
            case "SLOTS":
                return rack.slots();
            case "OCCUPIED":
                return rack.occupied();
            case "FREE":
                return rack.free();
            case "MODE":
                return rack.mode() == LaneRack.Mode.FIFO ? 1.0 : 0.0;
            case "LANES":
                return rack.lanes();
            case "DEPTH":
                return rack.depth();
            default:
                return StorageControl.read(this, key);
        }
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        sink.put("slots", rack.slots());
        sink.put("occupied", rack.occupied());
        sink.put("free", rack.free());
        sink.put("mode", rack.mode() == LaneRack.Mode.FIFO ? 1 : 0);
        sink.put("lanes", rack.lanes());
        sink.put("depth", rack.depth());
    }

    // ---------------- 拆除掉落 / 存读档 ----------------

    /** 标记内容已处理（创造模式破坏不掉内容时调用，避免 onRemove 兜底再掉）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    public void dropContents(Level level, BlockPos pos) {
        if (contentsDropped) {
            return;
        }
        contentsDropped = true;
        for (int lane = 0; lane < rack.lanes(); lane++) {
            for (ItemStack stack : rack.laneSnapshot(lane)) {
                if (!stack.isEmpty()) {
                    if (level instanceof ServerLevel serverLevel) {
                        QueuedDrops.get(serverLevel).enqueue(pos, stack.copy());
                    } else {
                        Block.popResource(level, pos, stack);
                    }
                }
            }
        }
        rack.clear();
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!label.isEmpty()) {
            tag.putString(TAG_LABEL, label);
        }
        ListTag lanesTag = new ListTag();
        for (int lane = 0; lane < rack.lanes(); lane++) {
            ListTag rowTag = new ListTag();
            for (ItemStack stack : rack.laneSnapshot(lane)) {
                if (!stack.isEmpty()) {
                    rowTag.add(stack.save(registries));
                }
            }
            lanesTag.add(rowTag);
        }
        tag.put(TAG_LANES, lanesTag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        label = tag.getString(TAG_LABEL);
        rack.clear();
        ListTag lanesTag = tag.getList(TAG_LANES, Tag.TAG_LIST);
        int limit = Math.min(rack.lanes(), lanesTag.size());
        for (int lane = 0; lane < limit; lane++) {
            ListTag rowTag = lanesTag.getList(lane);
            List<ItemStack> stacks = new ArrayList<>();
            for (int i = 0; i < rowTag.size(); i++) {
                ItemStack stack = ItemStack.parseOptional(registries, rowTag.getCompound(i));
                if (stack != null && !stack.isEmpty()) {
                    stacks.add(stack);
                }
            }
            rack.restoreLane(lane, stacks);
        }
        syncDirectory();
    }
}
