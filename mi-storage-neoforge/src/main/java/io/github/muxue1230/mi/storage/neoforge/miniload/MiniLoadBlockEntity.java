package io.github.muxue1230.mi.storage.neoforge.miniload;

import io.github.muxue1230.mi.storage.port.StorageControl;
import io.github.muxue1230.mi.storage.port.StorageEvents;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.data.WarehouseDirectory;
import io.github.muxue1230.mi.storage.logic.MiniLoad;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import io.github.muxue1230.mi.storage.port.StorageHost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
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
 * 料箱穿梭库方块实体（S3）：穿梭车/提升机调度与料箱存取。
 *
 * <p>纯逻辑在 {@link MiniLoad}；本类暴露 {@link ItemEndpoint}、{@link ControlPoint}
 * （{@code SLOTS / OCCUPIED / FREE / AISLES / BAYS / LEVELS / BIN_CAPACITY / STEPS}）、
 * {@link DataPointProvider} 与标签，负责存读档、拆除掉落与存储事件。</p>
 */
public class MiniLoadBlockEntity extends BlockEntity implements StorageHost, ControlPoint, DataPointProvider {
    private static final String TAG_LABEL = "label";
    private static final String TAG_BINS = "bins";

    private final MiniLoad miniload = new MiniLoad();
    private String label = "";
    /** 内容是否已处理，避免 playerWillDestroy 与 onRemove 双掉（或创造模式误掉）。 */
    private boolean contentsDropped;

    public MiniLoadBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.MINILOAD.get(), pos, state);
    }

    public MiniLoad miniload() {
        return miniload;
    }

    // ---------------- ItemEndpoint ----------------

    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack leftover = miniload.insert(stack, simulate);
        int accepted = stack.getCount() - (leftover == null ? 0 : leftover.getCount());
        if (!simulate && accepted > 0) {
            setChanged();
            fireEvent(StorageEvent.Kind.STORE, stack.copyWithCount(accepted));
        }
        return leftover == null ? ItemStack.EMPTY : leftover;
    }

    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        ItemStack out = miniload.extract(filter, maxCount, simulate);
        if (!simulate && !out.isEmpty()) {
            setChanged();
            fireEvent(StorageEvent.Kind.RETRIEVE, out.copy());
        }
        return out;
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        return miniload.count(filter);
    }

    private void fireEvent(StorageEvent.Kind kind, ItemStack stack) {
        if (getLevel() instanceof ServerLevel serverLevel) {
            StorageEvents.fire(serverLevel, worldPosition, kind, stack);
        }
    }

    // ---------------- StorageHost ----------------

    @Override
    public int slots() {
        return miniload.slots();
    }

    @Override
    public int occupied() {
        return miniload.occupied();
    }

    @Override
    public long totalCount() {
        return miniload.count(null);
    }

    @Override
    public long countItem(net.minecraft.world.item.Item item) {
        return miniload.countItem(item);
    }

    @Override
    public int kinds() {
        return miniload.kinds();
    }

    @Override
    public List<ItemStack> snapshot() {
        return miniload.snapshot();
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
        WarehouseDirectory.get(serverLevel).register(worldPosition, label, miniload.slots());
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
                return miniload.slots();
            case "OCCUPIED":
                return miniload.occupied();
            case "FREE":
                return miniload.free();
            case "AISLES":
                return miniload.aisles();
            case "BAYS":
                return miniload.bays();
            case "LEVELS":
                return miniload.levels();
            case "BIN_CAPACITY":
                return miniload.binCapacity();
            case "STEPS":
                return miniload.totalSteps();
            default:
                return StorageControl.read(this, key);
        }
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        sink.put("slots", miniload.slots());
        sink.put("occupied", miniload.occupied());
        sink.put("free", miniload.free());
        sink.put("aisles", miniload.aisles());
        sink.put("bays", miniload.bays());
        sink.put("levels", miniload.levels());
        sink.put("bin_capacity", miniload.binCapacity());
        sink.put("steps", miniload.totalSteps());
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
        for (ItemStack stack : miniload.snapshot()) {
            if (!stack.isEmpty()) {
                if (level instanceof ServerLevel serverLevel) {
                    QueuedDrops.get(serverLevel).enqueue(pos, stack.copy());
                } else {
                    Block.popResource(level, pos, stack);
                }
            }
        }
        miniload.clear();
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!label.isEmpty()) {
            tag.putString(TAG_LABEL, label);
        }
        ListTag list = new ListTag();
        for (ItemStack stack : miniload.snapshot()) {
            list.add(stack.isEmpty() ? new CompoundTag() : stack.save(registries));
        }
        tag.put(TAG_BINS, list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        label = tag.getString(TAG_LABEL);
        ListTag list = tag.getList(TAG_BINS, Tag.TAG_COMPOUND);
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (entry.isEmpty()) {
                stacks.add(ItemStack.EMPTY);
                continue;
            }
            ItemStack stack = ItemStack.parseOptional(registries, entry);
            stacks.add(stack == null ? ItemStack.EMPTY : stack);
        }
        miniload.restore(stacks);
        syncDirectory();
    }
}
