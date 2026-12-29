package io.github.muxue1230.mi.storage.neoforge.rack;

import io.github.muxue1230.mi.storage.port.StorageControl;
import io.github.muxue1230.mi.storage.port.StorageEvents;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.data.WarehouseDirectory;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.port.RackHost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * 货架控制器方块实体 —— <b>interim 宿主</b>。
 *
 * <p><b>interim：</b>容量写死 128 库位（16 段 × 8），与多方块成型无关。
 * 终态是 C1 的多方块薄替换：容量由结构段数决定，掉落改走 {@code DropSink.itemQueued}
 * 分 tick 生成。本轮的偏差都在下面单列，换 C1 时逐条消掉。</p>
 *
 * <p>它持有一个 {@link RackStorage}，是整库状态在 neoforge 侧的宿主；
 * 通过 {@link RackHost} 被 {@code StorageInventoryProvider} 识别，
 * 通过 {@link DataPointProvider} 把库存暴露到 Core 的数据网络。</p>
 */
public class RackControllerBlockEntity extends BlockEntity
        implements ControlPoint, DataPointProvider, RackHost {

    /** interim 段数（pending-C1：改由结构 segmentCount 决定）。 */
    public static final int INTERIM_SEGMENTS = 16;
    /** 每段库位数，与 {@code pallet_rack.json} 的 slots_per_segment 一致。 */
    public static final int INTERIM_SLOTS_PER_SEGMENT = 8;
    /** interim 容量 128（pending-C1）。 */
    public static final int INTERIM_SLOTS = INTERIM_SEGMENTS * INTERIM_SLOTS_PER_SEGMENT;

    private static final String TAG_RACK = "Rack";
    private static final String TAG_LABEL = "Label";

    private RackStorage storage;
    /** load 可能发生在挂上 level 之前，先存着等首次访问再解析登记簿。 */
    private CompoundTag pendingRack;
    private String label = "";
    /** 内容是否已掉落，避免 playerWillDestroy 与 onRemove 双掉。 */
    private boolean contentsDropped;

    public RackControllerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public RackStorage storage() {
        if (storage == null) {
            RackStorage.PalletStore store = getLevel() instanceof ServerLevel serverLevel
                    ? PalletRegistry.get(serverLevel)
                    : null;
            if (store == null) {
                throw new IllegalStateException(
                        "货架控制器尚未挂到服务端世界，取不到托盘登记簿: " + worldPosition);
            }
            int slots = pendingRack != null && pendingRack.contains("size")
                    ? pendingRack.getInt("size")
                    : INTERIM_SLOTS;
            storage = new RackStorage(Math.max(1, slots), store);
            if (pendingRack != null) {
                storage.load(pendingRack);
                pendingRack = null;
            }
        }
        return storage;
    }

    /**
     * 按存档 tag 重建库位状态，不碰世界。
     *
     * <p>给「新实例还原」验收用：宿主被拆掉/换 loader 之后，
     * 只凭 {@code Rack} 子 tag + 登记簿就能把三表恢复出来。</p>
     */
    public static RackStorage storageFromTag(CompoundTag rackTag, RackStorage.PalletStore store) {
        if (rackTag == null) {
            throw new IllegalArgumentException("rackTag 不能为 null");
        }
        int slots = rackTag.contains("size") ? rackTag.getInt("size") : INTERIM_SLOTS;
        RackStorage restored = new RackStorage(Math.max(1, slots), store);
        restored.load(rackTag);
        return restored;
    }

    // ---------------- StorageHost / ItemEndpoint ----------------

    /** 入库：真实入库时置脏并推 STORE 事件；返回放不下的余量。 */
    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        int before = stack.getCount();
        ItemStack leftover = storage().insert(stack, simulate);
        int left = leftover == null ? 0 : leftover.getCount();
        int accepted = before - left;
        if (!simulate && accepted > 0) {
            setChanged();
            fireEvent(StorageEvent.Kind.STORE, stack.copyWithCount(accepted));
        }
        return leftover == null ? ItemStack.EMPTY : leftover;
    }

    /** 出库：真实出库时置脏并推 RETRIEVE 事件。 */
    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        ItemStack out = storage().extract(filter, maxCount, simulate);
        if (!simulate && out != null && !out.isEmpty()) {
            setChanged();
            fireEvent(StorageEvent.Kind.RETRIEVE, out.copy());
        }
        return out == null ? ItemStack.EMPTY : out;
    }

    /** 整托取货（叉车人工上下架）：真实取货时置脏并推 RETRIEVE 事件。 */
    public PalletRecord extractPallet(int loc) {
        PalletRecord taken = storage().extractPallet(loc);
        if (taken != null) {
            setChanged();
            fireEvent(StorageEvent.Kind.RETRIEVE, PalletItem.withPallet(taken));
        }
        return taken;
    }

    /** 整托上架（叉车人工上下架）：真实上架时置脏并推 STORE 事件；满架返回 -1。 */
    public int insertPallet(PalletRecord record) {
        int loc = storage().insertPallet(record);
        if (loc >= 0) {
            setChanged();
            fireEvent(StorageEvent.Kind.STORE, PalletItem.withPallet(record));
        }
        return loc;
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        long total = 0L;
        for (ItemStack stack : snapshot()) {
            if (!stack.isEmpty() && (filter == null || filter.test(stack))) {
                total += stack.getCount();
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    @Override
    public int slots() {
        return storage().slots();
    }

    @Override
    public int occupied() {
        return storage().index().occupied();
    }

    @Override
    public long totalCount() {
        return storage().totalCount();
    }

    /** 走增量汇总表 O(1)，避免控制点 COUNT 读全库快照。 */
    @Override
    public long countItem(Item item) {
        return item == null ? 0L : storage().summary().count(item);
    }

    /** 走增量汇总表 O(种类数)。 */
    @Override
    public int kinds() {
        return storage().summary().itemKinds();
    }

    /** 库位索引对齐的快照（空位为 EMPTY，长度 = {@link #slots()}）。 */
    @Override
    public List<ItemStack> snapshot() {
        RackStorage rack = storage();
        List<ItemStack> stacks = new ArrayList<>(rack.slots());
        for (int loc = 0; loc < rack.slots(); loc++) {
            UUID id = rack.index().get(loc);
            PalletRecord record = id == null ? null : rack.store().get(id);
            stacks.add(record == null ? ItemStack.EMPTY : new ItemStack(record.item(), record.count()));
        }
        return stacks;
    }

    private void fireEvent(StorageEvent.Kind kind, ItemStack stack) {
        if (getLevel() instanceof ServerLevel serverLevel) {
            StorageEvents.fire(serverLevel, worldPosition, kind, stack);
        }
    }

    // ---------------- 掉落（沿用 crate 模式） ----------------

    /** 标记内容已处理（创造模式破坏不掉内容时调用，避免 onRemove 兜底再掉）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    /**
     * 掉落全部托盘并打标记；返回是否真的掉过东西。
     *
     * <p>掉落进每维度的 {@link QueuedDrops} 队列，由服务端 tick 按
     * {@code drops.stacksPerTick}（默认 8）分批生成，避免 128 托一次性喷出卡顿；
     * 登记簿记录保留，托盘物品靠 UUID 回查内容（守恒）。</p>
     */
    public boolean dropContents(Level level, BlockPos pos) {
        if (contentsDropped) {
            return false;
        }
        contentsDropped = true;
        List<PalletRecord> records = storage().drain();
        boolean any = false;
        for (PalletRecord record : records) {
            ItemStack stack = PalletItem.withPallet(record);
            if (level instanceof ServerLevel serverLevel) {
                QueuedDrops.get(serverLevel).enqueue(pos, stack);
            } else {
                Block.popResource(level, pos, stack);
            }
            any = true;
        }
        setChanged();
        return any;
    }

    // ---------------- ControlPoint / DataLabeled ----------------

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

    /**
     * PLC 读控制点（{@code read("标签.键")}）：与数据点同口径，
     * 另支持 {@code COUNT:<物品id>} 直接读汇总表里某物品的总量。
     */
    @Override
    public double readControl(String key) {
        RackStorage rack = storage();
        String name = key == null ? "" : key.toUpperCase(Locale.ROOT);
        switch (name) {
            case "OCCUPIED":
                return rack.index().occupied();
            case "FREE":
                return rack.index().free();
            case "SLOTS":
                return rack.slots();
            case "TOTAL":
                return rack.totalCount();
            case "KINDS":
                return rack.summary().itemKinds();
            default:
                break;
        }
        return StorageControl.read(this, key);
    }

    /** 把本控制器登记到本维度的库位数据库（标签 → 坐标），供 LOC_* 指令按标签解析目标。 */
    private void syncDirectory() {
        if (isRemoved() || !(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        int slots = storage != null ? storage.slots()
                : (pendingRack != null && pendingRack.contains("size")
                ? pendingRack.getInt("size") : INTERIM_SLOTS);
        WarehouseDirectory.get(serverLevel).register(worldPosition, label, slots);
    }

    // ---------------- DataPointProvider ----------------

    @Override
    public void writeDataPoints(DataPointSink sink) {
        RackStorage rack = storage();
        sink.put("occupied", (long) rack.index().occupied());
        sink.put("free", (long) rack.index().free());
        sink.put("slots", (long) rack.slots());
        sink.put("total", rack.totalCount());
        sink.put("kinds", (long) rack.summary().itemKinds());
    }

    // ---------------- 存读档 ----------------

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        syncDirectory();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (storage != null) {
            tag.put(TAG_RACK, storage.save());
        } else if (pendingRack != null) {
            tag.put(TAG_RACK, pendingRack.copy());
        }
        tag.putString(TAG_LABEL, label);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        label = tag.getString(TAG_LABEL);
        if (tag.contains(TAG_RACK)) {
            pendingRack = tag.getCompound(TAG_RACK).copy();
            storage = null;
        }
        syncDirectory();
    }
}
