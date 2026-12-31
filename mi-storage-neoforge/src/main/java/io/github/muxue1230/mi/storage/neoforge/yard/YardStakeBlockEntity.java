package io.github.muxue1230.mi.storage.neoforge.yard;

import io.github.muxue1230.mi.storage.port.StorageControl;
import io.github.muxue1230.mi.storage.port.StorageEvents;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.bulk.ArchState;
import io.github.muxue1230.mi.storage.bulk.BulkMaterial;
import io.github.muxue1230.mi.storage.bulk.BulkMaterialRegistry;
import io.github.muxue1230.mi.storage.bulk.YardGeometry;
import io.github.muxue1230.mi.storage.bulk.YardStore;
import io.github.muxue1230.mi.storage.data.WarehouseDirectory;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageConfig;
import io.github.muxue1230.mi.storage.port.StorageHost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * 堆场标桩方块实体：成对圈地 + 单一散料堆场存量。
 *
 * <p>两根标桩各自记录 {@code partner}；坐标（先 x 后 z）较小的一根为**主桩**，
 * 存量 {@link YardStore} 只保存在主桩的 NBT 里，从桩经 {@link #masterStake()} 委托。
 * 未配对的单桩按 1×1 格（1 m³）独立工作。</p>
 *
 * <p>雨淋受潮：配置 {@code yard.rainHumidityPercent} 默认 0（关）；开启后露天的堆场
 * 按该湿度更新受潮结块状态（只在读写操作时判定，不 tick）。</p>
 */
public class YardStakeBlockEntity extends BlockEntity implements StorageHost, ControlPoint, DataPointProvider {
    private static final String TAG_ITEM = "item";
    private static final String TAG_ITEMS = "items";
    private static final String TAG_ARCH = "arch";
    private static final String TAG_PARTNER = "partner";
    private static final String TAG_LABEL = "label";

    /** 数据网络标签（PLC 用 {@code READ 标签.ITEMS} 之类读取控制点）。 */
    private String label = "";
    /** 内容是否已处理，避免 playerWillDestroy 与 onRemove 双掉（或创造模式误掉）。 */
    private boolean contentsDropped;

    @Nullable
    private BlockPos partner;
    /** 仅主桩持有。 */
    @Nullable
    private YardStore store;

    public YardStakeBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.YARD_STAKE.get(), pos, state);
    }

    // ---------------- 配对 ----------------

    @Nullable
    public BlockPos partner() {
        return partner;
    }

    public boolean isPaired() {
        return partnerStake() != null;
    }

    /** 双向确认的有效搭档；未配对、搭档缺失或已不是标桩时返回 null（过期配对会被清掉）。 */
    @Nullable
    public YardStakeBlockEntity partnerStake() {
        if (partner == null || level == null || level.isClientSide) {
            return null;
        }
        if (!level.hasChunk(partner.getX() >> 4, partner.getZ() >> 4)) {
            return null;
        }
        if (level.getBlockEntity(partner) instanceof YardStakeBlockEntity other) {
            return worldPosition.equals(other.partner) ? other : null;
        }
        partner = null; // 搭档位置已不是标桩
        setChanged();
        return null;
    }

    /** 规范主桩；未配对即自身；从桩且主桩缺失时返回 null（拒绝读写，避免数据落到从桩上）。 */
    @Nullable
    public YardStakeBlockEntity masterStake() {
        BlockPos p = partner;
        if (p == null) {
            return this;
        }
        YardStakeBlockEntity other = partnerStake();
        if (other != null) {
            return comparePos(worldPosition, p) < 0 ? this : other;
        }
        if (partner == null) {
            return this; // 过期配对已清除 → 视为独立单桩
        }
        return comparePos(worldPosition, p) < 0 ? this : null;
    }

    private static int comparePos(BlockPos a, BlockPos b) {
        int c = Integer.compare(a.getX(), b.getX());
        if (c != 0) {
            return c;
        }
        c = Integer.compare(a.getZ(), b.getZ());
        return c != 0 ? c : Integer.compare(a.getY(), b.getY());
    }

    /** 放置时自动与附近最近的未配对标桩配对（同高、单边 ≤ {@link YardGeometry#MAX_SIDE}）。 */
    public void tryPair(Level level, BlockPos pos) {
        if (level.isClientSide || partnerStake() != null) {
            return;
        }
        YardStakeBlockEntity best = null;
        double bestDist = Double.MAX_VALUE;
        int span = YardGeometry.MAX_SIDE - 1;
        for (int dx = -span; dx <= span; dx++) {
            for (int dz = -span; dz <= span; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos cand = pos.offset(dx, 0, dz);
                if (!level.hasChunk(cand.getX() >> 4, cand.getZ() >> 4)) {
                    continue;
                }
                if (!(level.getBlockEntity(cand) instanceof YardStakeBlockEntity other) || other == this) {
                    continue;
                }
                if (other.partnerStake() != null) {
                    continue;
                }
                double dist = (double) dx * dx + (double) dz * dz;
                if (dist < bestDist) {
                    bestDist = dist;
                    best = other;
                }
            }
        }
        if (best != null) {
            pair(level, this, best);
        }
    }

    /** 合并两根标桩：存量归到规范主桩；不同散料都非空时拒绝配对。 */
    private static boolean pair(Level level, YardStakeBlockEntity a, YardStakeBlockEntity b) {
        YardStore sa = a.store;
        YardStore sb = b.store;
        boolean aHas = sa != null && sa.items() > 0;
        boolean bHas = sb != null && sb.items() > 0;
        if (aHas && bHas && sa.material().item() != sb.material().item()) {
            return false;
        }
        BulkMaterial material = null;
        if (aHas) {
            material = sa.material();
        } else if (bHas) {
            material = sb.material();
        } else if (sa != null) {
            material = sa.material();
        } else if (sb != null) {
            material = sb.material();
        }
        YardStore merged = null;
        if (material != null) {
            long items = (sa == null ? 0L : sa.items()) + (sb == null ? 0L : sb.items());
            ArchState.Cause cause = ArchState.Cause.NONE;
            if (sa != null && sa.cause() != ArchState.Cause.NONE) {
                cause = sa.cause();
            } else if (sb != null && sb.cause() != ArchState.Cause.NONE) {
                cause = sb.cause();
            }
            merged = new YardStore(material);
            merged.restore(items, cause);
        }
        YardStakeBlockEntity master = comparePos(a.worldPosition, b.worldPosition) < 0 ? a : b;
        YardStakeBlockEntity slave = master == a ? b : a;
        master.store = merged;
        slave.store = null;
        master.partner = slave.worldPosition;
        slave.partner = master.worldPosition;
        master.setChanged();
        slave.setChanged();
        return true;
    }

    // ---------------- 查询 ----------------

    @Nullable
    public YardStore store() {
        YardStakeBlockEntity master = masterStake();
        return master == null ? null : master.store;
    }

    @Nullable
    public Item storedItem() {
        YardStore s = store();
        return s == null ? null : s.material().item();
    }

    public long items() {
        YardStore s = store();
        return s == null ? 0L : s.items();
    }

    public long stacks() {
        YardStore s = store();
        return s == null ? 0L : s.stacks();
    }

    public boolean jammed() {
        YardStore s = store();
        return s != null && s.jammed();
    }

    @Nullable
    public ArchState.Cause archCause() {
        YardStore s = store();
        return s == null ? null : s.cause();
    }

    public YardGeometry geometry() {
        YardStakeBlockEntity other = partnerStake();
        if (other != null && other.worldPosition.getY() == worldPosition.getY()) {
            try {
                return YardGeometry.between(worldPosition, other.worldPosition);
            } catch (IllegalArgumentException ignored) {
                // 超出单边上限按单桩处理
            }
        }
        return YardGeometry.single(worldPosition);
    }

    public long areaCubicMeters() {
        return geometry().volumeCubicMeters();
    }

    /** 容量（个）；空堆场按默认 4 堆/m³ 估算。 */
    public long capacityItems() {
        YardStakeBlockEntity master = masterStake();
        if (master == null) {
            return 0L;
        }
        BulkMaterial material = master.store == null ? null : master.store.material();
        if (material != null) {
            return YardStore.capacityItems(material, master.areaCubicMeters());
        }
        return master.areaCubicMeters() * BulkMaterial.DEFAULT_STACKS_PER_M3 * YardStore.ITEMS_PER_STACK;
    }

    /** 当前雨淋湿度（%）：配置关闭、未下雨或堆场上方有遮挡时均为 0。 */
    private int currentHumidity() {
        int configured = MiStorageConfig.yardRainHumidityPercent();
        if (configured <= 0 || level == null || level.isClientSide) {
            return 0;
        }
        YardGeometry g = geometry();
        BlockPos center = new BlockPos((g.minX() + g.maxX()) / 2, g.y() + 1, (g.minZ() + g.maxZ()) / 2);
        return level.isRainingAt(center) ? configured : 0;
    }

    // ---------------- 存取 ----------------

    /** 只收散料、一堆场一料；容量满只收一部分，余量退回。真实入库推 STORE 事件。 */
    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) {
            return stack;
        }
        BulkMaterial material = BulkMaterialRegistry.get(stack.getItem());
        if (material == null) {
            return stack;
        }
        YardStakeBlockEntity master = masterStake();
        if (master == null) {
            return stack;
        }
        if (master.store != null && master.store.material().item() != stack.getItem()) {
            return stack;
        }
        long area = master.areaCubicMeters();
        long accepted = master.store != null
                ? master.store.accepted(stack.getCount(), area)
                : Math.min(stack.getCount(), YardStore.capacityItems(material, area));
        if (accepted <= 0) {
            return stack;
        }
        if (!simulate) {
            if (master.store == null) {
                master.store = new YardStore(material);
            }
            master.store.fill(accepted, area, master.currentHumidity());
            master.setChanged();
            master.fireEvent(StorageEvent.Kind.STORE, new ItemStack(material.item(), (int) accepted));
        }
        ItemStack leftover = stack.copy();
        leftover.shrink((int) accepted);
        return leftover;
    }

    /** 受潮结块期间恒返回空（不出料、不丢货）。真实出料推 RETRIEVE 事件。 */
    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        YardStakeBlockEntity master = masterStake();
        if (master == null || master.store == null || maxCount <= 0 || master.store.items() <= 0) {
            return ItemStack.EMPTY;
        }
        boolean wasJammed = master.store.jammed();
        if (!simulate) {
            master.store.updateMoisture(master.currentHumidity());
            if (master.store.jammed() != wasJammed) {
                master.setChanged();
            }
        }
        Item item = master.store.material().item();
        if (!filter.test(new ItemStack(item))) {
            return ItemStack.EMPTY;
        }
        long want = Math.min(maxCount, master.store.items());
        if (simulate) {
            // 模拟只读：按当前湿度预测是否堵塞，不改动 store 的受潮态
            ArchState.Cause predicted = master.store.arch().predictMoisture(
                    master.store.material(), master.currentHumidity());
            if (predicted != ArchState.Cause.NONE) {
                return ItemStack.EMPTY;
            }
            return new ItemStack(item, (int) want);
        }
        long taken = master.store.discharge(want);
        if (taken <= 0) {
            return ItemStack.EMPTY;
        }
        if (master.store.items() <= 0L) {
            master.store = null;
        }
        master.setChanged();
        ItemStack out = new ItemStack(item, (int) taken);
        master.fireEvent(StorageEvent.Kind.RETRIEVE, out.copy());
        return out;
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        YardStore s = store();
        if (s == null) {
            return 0;
        }
        if (!filter.test(new ItemStack(s.material().item()))) {
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, s.items());
    }

    /** 存储事件以主桩坐标为仓库位置（存量归主桩）。 */
    private void fireEvent(StorageEvent.Kind kind, ItemStack stack) {
        if (getLevel() instanceof ServerLevel serverLevel) {
            StorageEvents.fire(serverLevel, worldPosition, kind, stack);
        }
    }

    // ---------------- StorageHost ----------------

    /** 散料堆场按 1 个库位计（容量由圈地面积决定）。 */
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

    // ---------------- 破坏 ----------------

    /** 标记内容已处理（创造模式破坏不掉内容时调用，避免 onRemove 兜底再掉）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    /** 标桩被破坏：堆场内存量全部掉落（守恒），另一根解除配对。 */
    public void onBroken(Level level, BlockPos dropPos) {
        boolean drop = !contentsDropped;
        contentsDropped = true;
        YardStakeBlockEntity master = masterStake();
        if (master != null && master.store != null) {
            YardStore s = master.store;
            if (drop && s.items() > 0) {
                Item item = s.material().item();
                long remaining = s.items();
                int maxStack = Math.max(1, item.getDefaultMaxStackSize());
                while (remaining > 0) {
                    int n = (int) Math.min(maxStack, remaining);
                    ItemStack stack = new ItemStack(item, n);
                    if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                        io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops.get(serverLevel).enqueue(dropPos, stack);
                    } else {
                        Block.popResource(level, dropPos, stack);
                    }
                    remaining -= n;
                }
            }
            master.store = null;
            master.setChanged();
        }
        YardStakeBlockEntity other = partnerStake();
        if (other != null) {
            other.partner = null;
            other.setChanged();
        }
        partner = null;
        setChanged();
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

    /** 把本标桩登记到本维度的库位数据库（标签 → 坐标），供 LOC_* 指令按标签解析目标。 */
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

    /** PLC 读控制点：ITEMS / STACKS / AREA / JAMMED / CAPACITY（未知键返回 0）。 */
    @Override
    public double readControl(String key) {
        String name = key == null ? "" : key.toUpperCase(java.util.Locale.ROOT);
        switch (name) {
            case "ITEMS":
                return items();
            case "STACKS":
                return stacks();
            case "AREA":
                return areaCubicMeters();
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
        sink.put("area", areaCubicMeters());
        sink.put("capacity", capacityItems());
        sink.put("jammed", jammed());
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!label.isEmpty()) {
            tag.putString(TAG_LABEL, label);
        }
        if (partner != null) {
            tag.putLong(TAG_PARTNER, partner.asLong());
        }
        if (store != null) {
            tag.putString(TAG_ITEM, BuiltInRegistries.ITEM.getKey(store.material().item()).toString());
            tag.putLong(TAG_ITEMS, store.items());
            tag.putString(TAG_ARCH, store.cause().name());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        label = tag.getString(TAG_LABEL);
        partner = tag.contains(TAG_PARTNER) ? BlockPos.of(tag.getLong(TAG_PARTNER)) : null;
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
        YardStore restored = new YardStore(material);
        restored.restore(loadedItems, cause);
        store = restored;
        syncDirectory();
    }
}
