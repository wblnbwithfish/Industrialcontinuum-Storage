package io.github.muxue1230.mi.storage.neoforge.silo;

import io.github.muxue1230.mi.storage.port.StorageControl;
import io.github.muxue1230.mi.storage.port.StorageEvents;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.bulk.ArchState;
import io.github.muxue1230.mi.storage.bulk.BulkMaterial;
import io.github.muxue1230.mi.storage.bulk.BulkMaterialRegistry;
import io.github.muxue1230.mi.storage.bulk.SiloStore;
import io.github.muxue1230.mi.storage.data.WarehouseDirectory;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageConfig;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import io.github.muxue1230.mi.storage.port.StorageHost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * 料仓方块实体：单一散料 + 容量上限 + 结拱状态机。
 *
 * <p>只收已登记的散料（{@link BulkMaterialRegistry}），且一仓一料（换料需先清空）。
 * 容量按体积换算：{@code 容量堆数 = silo.capacityCubicMeters × 每 m³ 堆数}，
 * 1 堆 = 64 个物品。</p>
 *
 * <p>结拱后出料返回空且存量不变（守恒）；邻接的通电振动器会调用 {@link #vibrate()}
 * 清除堵塞；若进料瞬间邻接振动器已通电，进料后立即疏通。</p>
 */
public class SiloBlockEntity extends BlockEntity implements StorageHost, ControlPoint, DataPointProvider {
    private static final String TAG_ITEM = "item";
    private static final String TAG_ITEMS = "items";
    private static final String TAG_ARCH = "arch";
    private static final String TAG_LABEL = "label";

    /** 当前散料与存量；null 表示空仓、尚未确定物料。 */
    @Nullable
    private SiloStore store;

    /** 数据网络标签（PLC 用 {@code READ 标签.ITEMS} 之类读取控制点）。 */
    private String label = "";
    /** 内容是否已处理，避免 playerWillDestroy 与 onRemove 双掉（或创造模式误掉）。 */
    private boolean contentsDropped;

    public SiloBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.SILO.get(), pos, state);
    }

    private static long capacityStacks(BulkMaterial material) {
        long volumeM3 = Math.max(1L, MiStorageConfig.siloCapacityCubicMeters());
        return Math.max(1L, volumeM3 * material.stacksPerCubicMeter());
    }

    // ---------------- 查询 ----------------

    @Nullable
    public Item storedItem() {
        return store == null ? null : store.material().item();
    }

    public long items() {
        return store == null ? 0L : store.items();
    }

    public long stacks() {
        return store == null ? 0L : store.stacks();
    }

    /** 容量（个）；空仓按默认 4 堆/m³ 估算。 */
    public long capacityItems() {
        int stacksPerM3 = BulkMaterial.DEFAULT_STACKS_PER_M3;
        Item item = storedItem();
        BulkMaterial material = item == null ? null : BulkMaterialRegistry.get(item);
        if (material != null) {
            stacksPerM3 = material.stacksPerCubicMeter();
        }
        long volumeM3 = Math.max(1L, MiStorageConfig.siloCapacityCubicMeters());
        return volumeM3 * stacksPerM3 * SiloStore.ITEMS_PER_STACK;
    }

    public boolean jammed() {
        return store != null && store.jammed();
    }

    @Nullable
    public ArchState.Cause archCause() {
        return store == null ? null : store.arch().cause();
    }

    // ---------------- 结拱 / 振动器 ----------------

    /** 振动器疏通；返回 true 表示本次真的解开了堵塞。 */
    public boolean vibrate() {
        if (store == null) {
            return false;
        }
        boolean cleared = store.vibrate();
        if (cleared) {
            if (store.items() <= 0L) {
                store = null;
            }
            setChanged();
        }
        return cleared;
    }

    /** 进料后若邻接已有通电振动器，立即疏通。 */
    private void vibrateFromNeighbors() {
        if (level == null || level.isClientSide) {
            return;
        }
        for (Direction dir : Direction.values()) {
            BlockPos neighborPos = worldPosition.relative(dir);
            if (!level.isLoaded(neighborPos)) {
                continue;
            }
            BlockState neighborState = level.getBlockState(neighborPos);
            if (neighborState.getBlock() instanceof VibratorBlock
                    && neighborState.getValue(VibratorBlock.POWERED)) {
                vibrate();
            }
        }
    }

    // ---------------- ItemEndpoint ----------------

    /** 只收散料、一仓一料；容量满只收一部分，余量退回。 */
    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) {
            return stack;
        }
        BulkMaterial material = BulkMaterialRegistry.get(stack.getItem());
        if (material == null) {
            return stack;
        }
        if (store != null && store.material().item() != stack.getItem()) {
            return stack;
        }
        long accepted = store != null
                ? store.accepted(stack.getCount())
                : new SiloStore(material, capacityStacks(material)).accepted(stack.getCount());
        if (accepted <= 0) {
            return stack;
        }
        if (!simulate) {
            if (store == null) {
                store = new SiloStore(material, capacityStacks(material));
            }
            store.fill(accepted, MiStorageConfig.siloHumidityPercent());
            if (store.jammed()) {
                vibrateFromNeighbors();
            }
            setChanged();
            if (getLevel() instanceof ServerLevel serverLevel) {
                StorageEvents.fire(serverLevel, worldPosition, StorageEvent.Kind.STORE, material.item(), accepted);
            }
        }
        ItemStack leftover = stack.copy();
        leftover.shrink((int) accepted);
        return leftover;
    }

    /** 结拱期间恒返回空（不出料、不丢货）。 */
    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        if (store == null || maxCount <= 0 || store.items() <= 0) {
            return ItemStack.EMPTY;
        }
        Item item = store.material().item();
        if (!filter.test(new ItemStack(item))) {
            return ItemStack.EMPTY;
        }
        if (!store.arch().canDischarge()) {
            return ItemStack.EMPTY;
        }
        long want = Math.min(maxCount, store.items());
        if (simulate) {
            return new ItemStack(item, (int) want);
        }
        long taken = store.discharge(want);
        if (taken <= 0) {
            return ItemStack.EMPTY;
        }
        if (store.items() <= 0L) {
            store = null;
        }
        setChanged();
        ItemStack out = new ItemStack(item, (int) taken);
        if (getLevel() instanceof ServerLevel serverLevel) {
            StorageEvents.fire(serverLevel, worldPosition, StorageEvent.Kind.RETRIEVE, out);
        }
        return out;
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        if (store == null) {
            return 0;
        }
        if (!filter.test(new ItemStack(store.material().item()))) {
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, store.items());
    }

    // ---------------- StorageHost ----------------

    /** 散料仓按 1 个库位计。 */
    @Override
    public int slots() {
        return 1;
    }

    @Override
    public int occupied() {
        return items() > 0L ? 1 : 0;
    }

    @Override
    public long totalCount() {
        return items();
    }

    @Override
    public long countItem(Item item) {
        return item != null && storedItem() == item ? items() : 0L;
    }

    @Override
    public List<ItemStack> snapshot() {
        Item item = storedItem();
        long count = items();
        if (item == null || count <= 0L) {
            return List.of(ItemStack.EMPTY);
        }
        return List.of(new ItemStack(item, (int) Math.min(Integer.MAX_VALUE, count)));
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
        WarehouseDirectory.get(serverLevel).register(worldPosition, label, slots());
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        syncDirectory();
    }

    /** PLC 读控制点：ITEMS / STACKS / JAMMED / CAPACITY（未知键返回 0）。 */
    @Override
    public double readControl(String key) {
        String name = key == null ? "" : key.toUpperCase(java.util.Locale.ROOT);
        switch (name) {
            case "ITEMS":
                return items();
            case "STACKS":
                return stacks();
            case "JAMMED":
                return jammed() ? 1.0 : 0.0;
            case "CAPACITY":
                return capacityItems();
            default:
                return StorageControl.read(this, key);
        }
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        sink.put("items", items());
        sink.put("stacks", stacks());
        sink.put("capacity", capacityItems());
        sink.put("jammed", jammed());
    }

    // ---------------- 拆除掉落 ----------------

    /** 料仓拆除时掉落仓内全部散料（满堆拆分，经 {@link QueuedDrops} 分 tick 生成，守恒）。 */
    /** 标记内容已处理（创造模式破坏不掉内容时调用，避免 onRemove 兜底再掉）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    public void dropContents(Level level, BlockPos pos) {
        if (contentsDropped) {
            return;
        }
        contentsDropped = true;
        Item item = storedItem();
        long remaining = items();
        if (item != null && remaining > 0L) {
            int maxStack = Math.max(1, new ItemStack(item).getMaxStackSize());
            while (remaining > 0L) {
                int count = (int) Math.min(maxStack, remaining);
                ItemStack stack = new ItemStack(item, count);
                if (level instanceof ServerLevel serverLevel) {
                    QueuedDrops.get(serverLevel).enqueue(pos, stack);
                } else {
                    net.minecraft.world.level.block.Block.popResource(level, pos, stack);
                }
                remaining -= count;
            }
        }
        store = null;
        setChanged();
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!label.isEmpty()) {
            tag.putString(TAG_LABEL, label);
        }
        if (store != null) {
            tag.putString(TAG_ITEM, BuiltInRegistries.ITEM.getKey(store.material().item()).toString());
            tag.putLong(TAG_ITEMS, store.items());
            tag.putString(TAG_ARCH, store.arch().cause().name());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        label = tag.getString(TAG_LABEL);
        store = null;
        if (!tag.contains(TAG_ITEM)) {
            syncDirectory();
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(tag.getString(TAG_ITEM));
        if (id == null) {
            syncDirectory();
            return;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        BulkMaterial material = BulkMaterialRegistry.get(item);
        if (material == null) {
            syncDirectory();
            return;
        }
        ArchState.Cause cause = ArchState.Cause.NONE;
        try {
            cause = ArchState.Cause.valueOf(tag.getString(TAG_ARCH));
        } catch (IllegalArgumentException ignored) {
            // 未知原因按未堵塞处理
        }
        long loadedItems = Math.max(0L, tag.getLong(TAG_ITEMS));
        if (loadedItems <= 0L && cause == ArchState.Cause.NONE) {
            syncDirectory();
            return;
        }
        SiloStore restored = new SiloStore(material, capacityStacks(material));
        // 容量配置调小后读档不得吞掉超出新容量的存量：保留全部，只出不进直到回落
        restored.restoreKeepingOverflow(loadedItems, cause);
        store = restored;
        syncDirectory();
    }
}
