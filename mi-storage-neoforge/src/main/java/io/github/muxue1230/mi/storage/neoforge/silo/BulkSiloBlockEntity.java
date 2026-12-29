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
import io.github.muxue1230.mi.storage.bulk.SiloGeometry;
import io.github.muxue1230.mi.storage.bulk.SiloStore;
import io.github.muxue1230.mi.storage.data.WarehouseDirectory;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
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
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * 大型筒仓方块实体（S2a）：由控制器 + 外壳方块围成圆柱形筒仓。
 *
 * <p>几何在 {@link SiloGeometry}：外径 5–9、高 8–24，容量 = 净截面 × 高度 × 每 m³ 堆数 × 64。
 * 外壳方块增删或控制器邻居变化时触发一次 {@link #revalidateShape()}（不每 tick 扫描）。
 * 未成型时拒收新料、保留存量且允许出料。</p>
 */
public class BulkSiloBlockEntity extends BlockEntity implements StorageHost, ControlPoint, DataPointProvider {
    private static final String TAG_ITEM = "item";
    private static final String TAG_ITEMS = "items";
    private static final String TAG_ARCH = "arch";
    private static final String TAG_LABEL = "label";

    /** 尚未按几何容量建仓的读档暂存。 */
    private record Pending(BulkMaterial material, long items, ArchState.Cause cause) {}

    @Nullable
    private SiloStore store;
    @Nullable
    private Pending pending;
    @Nullable
    private SiloGeometry.Shape shape;
    private String label = "";
    /** 内容是否已处理，避免 playerWillDestroy 与 onRemove 双掉（或创造模式误掉）。 */
    private boolean contentsDropped;
    /** 上次几何扫描碰到未加载区块：保留原状态，待区块加载后按退避重试（20→40→…→400 tick 封顶）。 */
    private boolean awaitingChunks;
    private int retryDelay = 10;
    private long nextRetryTick;

    public BulkSiloBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.BULK_SILO.get(), pos, state);
    }

    // ---------------- 几何 / 成型 ----------------

    public boolean formed() {
        return shape != null;
    }

    @Nullable
    public SiloGeometry.Shape shape() {
        return shape;
    }

    public int diameter() {
        return shape == null ? 0 : shape.diameter();
    }

    public int height() {
        return shape == null ? 0 : shape.height();
    }

    public long volumeM3() {
        return shape == null ? 0L : shape.volumeM3();
    }

    /** 仅成型/成员变动时调用：重新扫描外壳并同步容量。 */
    public void revalidateShape() {
        if (isRemoved() || !(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        boolean[] sawUnloaded = {false};
        SiloGeometry.Shape next = SiloGeometry.detect(offset -> {
            BlockPos p = worldPosition.offset(offset);
            if (!serverLevel.isLoaded(p)) {
                sawUnloaded[0] = true;
                return false;
            }
            return serverLevel.getBlockState(p).is(MiStorageBlocks.SILO_SHELL.get());
        }).orElse(null);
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
                BulkMaterial material = pending.material();
                SiloStore rebuilt = new SiloStore(material, capacityStacks(material));
                rebuilt.restoreKeepingOverflow(pending.items(), pending.cause());
                store = rebuilt;
                pending = null;
            } else if (store != null) {
                long cap = capacityStacks(store.material());
                if (store.capacityStacks() != cap) {
                    SiloStore rebuilt = new SiloStore(store.material(), cap);
                    rebuilt.restoreKeepingOverflow(store.items(), store.arch().cause());
                    store = rebuilt;
                }
            }
        }
        if (changed) {
            setChanged();
        }
    }

    private long capacityStacks(BulkMaterial material) {
        if (shape == null) {
            return 0L;
        }
        return Math.max(1L, shape.capacityStacks(material.stacksPerCubicMeter()));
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

    /** 当前容量（个）；未成型为 0。 */
    public long capacityItems() {
        if (shape == null) {
            return 0L;
        }
        int stacksPerM3 = store != null
                ? store.material().stacksPerCubicMeter()
                : BulkMaterial.DEFAULT_STACKS_PER_M3;
        return shape.capacityItems(stacksPerM3);
    }

    public boolean jammed() {
        return store != null && store.jammed();
    }

    // ---------------- 结拱 / 振动器 ----------------

    /** 振动器疏通；返回 true 表示本次真的解开了堵塞。 */
    public boolean vibrate() {
        if (store == null) {
            return false;
        }
        boolean cleared = store.vibrate();
        if (cleared) {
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
            BlockState neighborState = level.getBlockState(neighborPos);
            if (neighborState.getBlock() instanceof VibratorBlock
                    && neighborState.getValue(VibratorBlock.POWERED)) {
                vibrate();
            }
        }
    }

    /** 控制器拆除时掉落仓内全部散料（满堆拆分，经 {@link QueuedDrops} 分 tick 生成，守恒）。 */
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
        if (item == null || remaining <= 0L) {
            store = null;
            pending = null;
            return;
        }
        while (remaining > 0L) {
            int maxStack = Math.max(1, new ItemStack(item).getMaxStackSize());
            int count = (int) Math.min(maxStack, remaining);
            ItemStack stack = new ItemStack(item, count);
            if (level instanceof ServerLevel serverLevel) {
                QueuedDrops.get(serverLevel).enqueue(pos, stack);
            } else {
                net.minecraft.world.level.block.Block.popResource(level, pos, stack);
            }
            remaining -= count;
        }
        store = null;
        pending = null;
    }

    // ---------------- ItemEndpoint ----------------

    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || !formed()) {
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
    public double readControl(String key) {
        String name = key == null ? "" : key.toUpperCase(Locale.ROOT);
        switch (name) {
            case "ITEMS":
                return items();
            case "STACKS":
                return stacks();
            case "CAPACITY":
                return capacityItems();
            case "JAMMED":
                return jammed() ? 1.0 : 0.0;
            case "FORMED":
                return formed() ? 1.0 : 0.0;
            case "DIAMETER":
                return diameter();
            case "HEIGHT":
                return height();
            case "VOLUME":
                return volumeM3();
            default:
                return StorageControl.read(this, key);
        }
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        sink.put("items", items());
        sink.put("stacks", stacks());
        sink.put("capacity", capacityItems());
        sink.put("volume", volumeM3());
        sink.put("formed", formed());
        sink.put("diameter", diameter());
        sink.put("height", height());
        sink.put("jammed", jammed());
    }

    // ---------------- 存读档 ----------------

    public static void serverTick(Level level, BlockPos pos, BlockState state, BulkSiloBlockEntity be) {
        if (be.awaitingChunks && level.getGameTime() >= be.nextRetryTick) {
            be.revalidateShape();
        }
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        revalidateShape();
        syncDirectory();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!label.isEmpty()) {
            tag.putString(TAG_LABEL, label);
        }
        BulkMaterial material = store != null ? store.material() : (pending != null ? pending.material() : null);
        if (material != null) {
            long items = store != null ? store.items() : pending.items();
            ArchState.Cause cause = store != null ? store.arch().cause() : pending.cause();
            tag.putString(TAG_ITEM, BuiltInRegistries.ITEM.getKey(material.item()).toString());
            tag.putLong(TAG_ITEMS, items);
            tag.putString(TAG_ARCH, cause.name());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        label = tag.getString(TAG_LABEL);
        store = null;
        pending = null;
        if (tag.contains(TAG_ITEM)) {
            ResourceLocation id = ResourceLocation.tryParse(tag.getString(TAG_ITEM));
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                BulkMaterial material = BulkMaterialRegistry.get(BuiltInRegistries.ITEM.get(id));
                if (material != null) {
                    ArchState.Cause cause = ArchState.Cause.NONE;
                    try {
                        cause = ArchState.Cause.valueOf(tag.getString(TAG_ARCH));
                    } catch (IllegalArgumentException ignored) {
                        // 未知原因按未堵塞处理
                    }
                    pending = new Pending(material, Math.max(0L, tag.getLong(TAG_ITEMS)), cause);
                }
            }
        }
        revalidateShape();
        syncDirectory();
    }
}
