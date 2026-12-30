package io.github.muxue1230.mi.storage.neoforge.asrs;

import io.github.muxue1230.mi.storage.port.StorageControl;
import io.github.muxue1230.mi.storage.port.StorageEvents;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.machine.WearView;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.data.WarehouseDirectory;
import io.github.muxue1230.mi.storage.logic.Asrs;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import io.github.muxue1230.mi.storage.port.StorageHost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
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
 * 立体仓库方块实体（S3）：堆垛机调度与单/双深库位存取。
 *
 * <p>纯逻辑在 {@link Asrs}；本类暴露 {@link ItemEndpoint}、{@link ControlPoint}
 * （{@code SLOTS / OCCUPIED / FREE / LANES / BAYS / LEVELS / DEEP / STEPS}）、
 * {@link DataPointProvider} 与标签，负责存读档、拆除掉落与存储事件。</p>
 */
public class AsrsBlockEntity extends BlockEntity implements StorageHost, ControlPoint, DataPointProvider,
        WearView.Provider {
    private static final String TAG_LABEL = "label";
    private static final String TAG_SLOTS = "slots";
    private static final String TAG_WEAR = "wear";
    private static final String TAG_QUEUE = "queue";
    private static final String TAG_OUTPUT = "output";
    private static final String TAG_DONE = "tasks_done";
    private static final String TAG_FAILED = "tasks_failed";
    private static final String TAG_DISPLAY_FILL = "DisplayFill";
    private static final String TAG_DISPLAY_QUEUE = "DisplayQueue";
    private static final String TAG_DISPLAY_WORN = "DisplayWorn";
    private static final String TAG_DISPLAY_STEP = "DisplayStep";
    private static final String TAG_DISPLAY_REPAIRABLE = "DisplayRepairable";

    private final Asrs asrs;
    private String label = "";
    /** 内容是否已处理，避免 playerWillDestroy 与 onRemove 双掉（或创造模式误掉）。 */
    private boolean contentsDropped;

    /** 仅客户端渲染用的瞬态显示字段（永不写入磁盘存档）。 */
    private float displayFill;
    private int displayQueue;
    private boolean displayWorn;
    private long displayStep;
    private boolean displayRepairable;

    /** 服务端变化检测缓存：仅在摘要变化时才发包同步。 */
    private int lastSyncedOccupied = -1;
    private int lastSyncedQueueSize = -1;
    private boolean lastSyncedWornOut;
    private long lastSyncedSteps = -1L;
    private boolean lastSyncedRepairable;

    public AsrsBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.ASRS.get(), pos, state);
        Asrs.Deep mode = state.getBlock() instanceof AsrsBlock block ? block.mode() : Asrs.Deep.SINGLE;
        this.asrs = new Asrs(mode);
    }

    public Asrs asrs() {
        return asrs;
    }

    public float displayFill() {
        return displayFill;
    }

    public int displayQueue() {
        return displayQueue;
    }

    public boolean displayWorn() {
        return displayWorn;
    }

    public long displayStep() {
        return displayStep;
    }

    public boolean displayRepairable() {
        return displayRepairable;
    }

    private void snapshotSyncedState() {
        lastSyncedOccupied = asrs.occupied();
        lastSyncedQueueSize = asrs.queueSize();
        lastSyncedWornOut = asrs.wornOut();
        lastSyncedSteps = asrs.totalSteps();
        lastSyncedRepairable = asrs.wearSteps() > 0L;
    }

    private void syncIfChanged() {
        int occ = asrs.occupied();
        int q = asrs.queueSize();
        boolean worn = asrs.wornOut();
        long steps = asrs.totalSteps();
        boolean repairable = asrs.wearSteps() > 0L;
        if (occ != lastSyncedOccupied || q != lastSyncedQueueSize
                || worn != lastSyncedWornOut || steps != lastSyncedSteps
                || repairable != lastSyncedRepairable) {
            lastSyncedOccupied = occ;
            lastSyncedQueueSize = q;
            lastSyncedWornOut = worn;
            lastSyncedSteps = steps;
            lastSyncedRepairable = repairable;
            if (level != null && !level.isClientSide) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
    }

    // ---------------- ItemEndpoint ----------------

    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack leftover = asrs.insert(stack, simulate);
        int accepted = stack.getCount() - (leftover == null ? 0 : leftover.getCount());
        if (!simulate && accepted > 0) {
            setChanged();
            fireEvent(StorageEvent.Kind.STORE, stack.copyWithCount(accepted));
            syncIfChanged();
        }
        return leftover == null ? ItemStack.EMPTY : leftover;
    }

    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        // 先取出队列出库暂存，再取库位
        ItemStack cached = asrs.output();
        if (!cached.isEmpty() && (filter == null || filter.test(cached))) {
            ItemStack out = asrs.takeOutput(maxCount, simulate);
            if (!simulate && !out.isEmpty()) {
                setChanged();
                fireEvent(StorageEvent.Kind.RETRIEVE, out.copy());
                syncIfChanged();
            }
            return out;
        }
        ItemStack out = asrs.extract(filter, maxCount, simulate);
        if (!simulate && !out.isEmpty()) {
            setChanged();
            fireEvent(StorageEvent.Kind.RETRIEVE, out.copy());
            syncIfChanged();
        }
        return out;
    }

    /** 入队入库任务（FIFO，≤16）。 */
    public boolean queueStore(ItemStack stack) {
        boolean queued = asrs.queueStore(stack);
        if (queued) {
            setChanged();
            syncIfChanged();
        }
        return queued;
    }

    /** 入队出库任务（FIFO，≤16；产物进暂存，经 {@link #extract} 取出）。 */
    public boolean queueExtract(ItemStack template, int maxCount) {
        boolean queued = asrs.queueExtract(template, maxCount);
        if (queued) {
            setChanged();
            syncIfChanged();
        }
        return queued;
    }

    /** 任务取消：清空队列与出库暂存并返回其中持有的货物（守恒由调用方负责返还/掉落）。 */
    public List<ItemStack> cancelQueue() {
        List<ItemStack> held = asrs.cancelQueue();
        setChanged();
        syncIfChanged();
        return held;
    }

    /** 维护修复堆垛机磨损；无磨损返回 {@code false}。 */
    public boolean repair() {
        if (!asrs.repair()) {
            return false;
        }
        setChanged();
        syncIfChanged();
        return true;
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        return asrs.count(filter);
    }

    private void fireEvent(StorageEvent.Kind kind, ItemStack stack) {
        if (getLevel() instanceof ServerLevel serverLevel) {
            StorageEvents.fire(serverLevel, worldPosition, kind, stack);
        }
    }

    // ---------------- StorageHost ----------------

    @Override
    public int slots() {
        return asrs.slots();
    }

    @Override
    public int occupied() {
        return asrs.occupied();
    }

    @Override
    public long totalCount() {
        return asrs.totalCount();
    }

    @Override
    public long countItem(net.minecraft.world.item.Item item) {
        return asrs.countItem(item);
    }

    @Override
    public long extractableCount(net.minecraft.world.item.Item item) {
        if (item == null) {
            return 0L;
        }
        ItemStack cached = asrs.output();
        long stagedCount = (!cached.isEmpty() && cached.is(item)) ? cached.getCount() : 0L;
        if (asrs.wornOut()) {
            return stagedCount;
        }
        return stagedCount + asrs.countItem(item);
    }

    @Override
    public int kinds() {
        return asrs.kinds();
    }

    @Override
    public List<ItemStack> snapshot() {
        return asrs.snapshot();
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
        WarehouseDirectory.get(serverLevel).register(worldPosition, label, asrs.slots());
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
                return asrs.slots();
            case "OCCUPIED":
                return asrs.occupied();
            case "FREE":
                return asrs.free();
            case "LANES":
                return asrs.lanes();
            case "BAYS":
                return asrs.bays();
            case "LEVELS":
                return asrs.levels();
            case "DEEP":
                return asrs.deep();
            case "STEPS":
                return asrs.totalSteps();
            case "WEAR_STEPS":
                return asrs.wearSteps();
            case "WEAR_REMAINING":
                return asrs.wearRemaining();
            case "WORN_OUT":
                return asrs.wornOut() ? 1.0 : 0.0;
            case "QUEUE":
                return asrs.queueSize();
            case "QUEUE_CAPACITY":
                return Asrs.MAX_QUEUE;
            case "TASKS_DONE":
                return asrs.completedTasks();
            case "TASKS_FAILED":
                return asrs.failedTasks();
            case "OUTPUT":
                return asrs.output().getCount();
            default:
                return StorageControl.read(this, key);
        }
    }

    /** 每 tick 推进队首任务（队列空时立即返回，无扫描）。 */
    public static void serverTick(Level level, BlockPos pos, BlockState state, AsrsBlockEntity be) {
        if (be.asrs.tickTasks()) {
            be.setChanged();
            for (ItemStack stored : be.asrs.drainPendingStores()) {
                be.fireEvent(StorageEvent.Kind.STORE, stored);
            }
            be.syncIfChanged();
        }
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        sink.put("slots", asrs.slots());
        sink.put("occupied", asrs.occupied());
        sink.put("free", asrs.free());
        sink.put("lanes", asrs.lanes());
        sink.put("bays", asrs.bays());
        sink.put("levels", asrs.levels());
        sink.put("deep", asrs.deep());
        sink.put("steps", asrs.totalSteps());
        sink.put("wear_steps", asrs.wearSteps());
        sink.put("wear_remaining", asrs.wearRemaining());
        sink.put("worn_out", asrs.wornOut());
        sink.put("queue", asrs.queueSize());
        sink.put("queue_capacity", Asrs.MAX_QUEUE);
        sink.put("tasks_done", asrs.completedTasks());
        sink.put("tasks_failed", asrs.failedTasks());
        sink.put("output", asrs.output().getCount());
    }

    /** 堆垛机磨损（按存取次数）：容量来自 {@link Asrs#WEAR_CAPACITY_STEPS}，损坏值随操作累计并持久化。 */
    @Override
    public List<? extends WearView> wearParts() {
        return List.of(new WearView() {
            @Override
            public String name() {
                return "stacker";
            }

            @Override
            public long capacity() {
                return asrs.wearCapacity();
            }

            @Override
            public long damage() {
                return asrs.wearSteps();
            }
        });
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
        for (ItemStack stack : asrs.snapshot()) {
            if (!stack.isEmpty()) {
                dropOne(level, pos, stack);
            }
        }
        // 出库暂存与队列中尚未入库的货物同样掉落，保证拆除守恒
        for (ItemStack held : asrs.cancelQueue()) {
            dropOne(level, pos, held);
        }
        asrs.clear();
        setChanged();
        syncIfChanged();
    }

    private static void dropOne(Level level, BlockPos pos, ItemStack stack) {
        if (level instanceof ServerLevel serverLevel) {
            QueuedDrops.get(serverLevel).enqueue(pos, stack.copy());
        } else {
            Block.popResource(level, pos, stack);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!label.isEmpty()) {
            tag.putString(TAG_LABEL, label);
        }
        ListTag list = new ListTag();
        for (ItemStack stack : asrs.snapshot()) {
            list.add(stack.isEmpty() ? new CompoundTag() : stack.save(registries));
        }
        tag.put(TAG_SLOTS, list);
        if (asrs.wearSteps() > 0L) {
            tag.putLong(TAG_WEAR, asrs.wearSteps());
        }
        ListTag queueTag = new ListTag();
        for (Asrs.Task task : asrs.queueSnapshot()) {
            CompoundTag entry = new CompoundTag();
            entry.putString("kind", task.kind().name());
            entry.put("stack", task.stack().save(registries));
            queueTag.add(entry);
        }
        if (!queueTag.isEmpty()) {
            tag.put(TAG_QUEUE, queueTag);
        }
        ItemStack pendingOut = asrs.output();
        if (!pendingOut.isEmpty()) {
            tag.put(TAG_OUTPUT, pendingOut.save(registries));
        }
        if (asrs.completedTasks() > 0L) {
            tag.putLong(TAG_DONE, asrs.completedTasks());
        }
        if (asrs.failedTasks() > 0L) {
            tag.putLong(TAG_FAILED, asrs.failedTasks());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains(TAG_LABEL)) {
            label = tag.getString(TAG_LABEL);
        } else if (tag.contains(TAG_SLOTS)) {
            label = "";
        }
        if (tag.contains(TAG_SLOTS, Tag.TAG_LIST)) {
            ListTag list = tag.getList(TAG_SLOTS, Tag.TAG_COMPOUND);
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
            asrs.restore(stacks);
        }
        if (tag.contains(TAG_WEAR)) {
            asrs.setWearSteps(tag.getLong(TAG_WEAR));
        } else if (tag.contains(TAG_SLOTS)) {
            asrs.setWearSteps(0L);
        }
        if (tag.contains(TAG_SLOTS) || tag.contains(TAG_QUEUE) || tag.contains(TAG_OUTPUT)) {
            asrs.clearQueueAndOutput();
            if (tag.contains(TAG_QUEUE, Tag.TAG_LIST)) {
                ListTag queueTag = tag.getList(TAG_QUEUE, Tag.TAG_COMPOUND);
                List<Asrs.Task> tasks = new ArrayList<>();
                for (int i = 0; i < queueTag.size(); i++) {
                    CompoundTag entry = queueTag.getCompound(i);
                    ItemStack stack = ItemStack.parseOptional(registries, entry.getCompound("stack"));
                    if (stack == null || stack.isEmpty()) {
                        continue;
                    }
                    Asrs.TaskKind kind = "EXTRACT".equals(entry.getString("kind"))
                            ? Asrs.TaskKind.EXTRACT : Asrs.TaskKind.STORE;
                    tasks.add(new Asrs.Task(kind, stack));
                }
                asrs.restoreQueue(tasks);
            }
            if (tag.contains(TAG_OUTPUT)) {
                ItemStack loadedOut = ItemStack.parseOptional(registries, tag.getCompound(TAG_OUTPUT));
                asrs.restoreOutput(loadedOut);
            }
        }
        if (tag.contains(TAG_DONE) || tag.contains(TAG_FAILED)) {
            asrs.setTaskCounters(tag.getLong(TAG_DONE), tag.getLong(TAG_FAILED));
        }
        snapshotSyncedState();
        syncDirectory();
    }

    // ---------------- 客户端同步（仅轻量显示摘要，不发库位数组） ----------------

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
        float fill = asrs.slots() <= 0 ? 0.0F
                : Math.min(1.0F, Math.max(0.0F, asrs.occupied() / (float) asrs.slots()));
        tag.putFloat(TAG_DISPLAY_FILL, fill);
        tag.putInt(TAG_DISPLAY_QUEUE, asrs.queueSize());
        tag.putBoolean(TAG_DISPLAY_WORN, asrs.wornOut());
        tag.putLong(TAG_DISPLAY_STEP, asrs.totalSteps());
        if (asrs.wearSteps() > 0L) {
            tag.putBoolean(TAG_DISPLAY_REPAIRABLE, true);
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider lookupProvider) {
        displayFill = tag.contains(TAG_DISPLAY_FILL)
                ? Math.min(1.0F, Math.max(0.0F, tag.getFloat(TAG_DISPLAY_FILL)))
                : 0.0F;
        displayQueue = Math.max(0, tag.getInt(TAG_DISPLAY_QUEUE));
        displayWorn = tag.getBoolean(TAG_DISPLAY_WORN);
        displayStep = Math.max(0L, tag.getLong(TAG_DISPLAY_STEP));
        displayRepairable = tag.getBoolean(TAG_DISPLAY_REPAIRABLE);
    }
}
