package io.github.muxue1230.mi.storage.data;

import io.github.muxue1230.mi.storage.logic.PalletPacking;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * 货架存储核心：库位索引 + 汇总表 + 托盘登记簿三者的唯一同步点。
 *
 * <p>不依赖多方块成型，也不碰世界——所有操作都是纯状态变更，
 * 因此可以脱离 GameTest 单独单测。库位顺序填充：从 0 开始找第一个空位。</p>
 */
public final class RackStorage {
    /** 托盘登记簿的最小契约，便于单测替换成内存实现。 */
    public interface PalletStore {
        PalletRecord get(UUID id);

        void update(UUID id, PalletRecord record);

        void remove(UUID id);

        UUID create(Item item, int count, Batch batch);
    }

    private final LocationIndex index;
    private final SummaryTable summary;
    private final PalletStore store;

    public RackStorage(int slots, PalletStore store) {
        if (slots <= 0) {
            throw new IllegalArgumentException("库位数必须为正: " + slots);
        }
        this.index = new LocationIndex(slots);
        this.summary = new SummaryTable();
        this.store = store;
    }

    public LocationIndex index() {
        return index;
    }

    public SummaryTable summary() {
        return summary;
    }

    public PalletStore store() {
        return store;
    }

    public int slots() {
        return index.size();
    }

    /** 三表口径下的托盘总量（按物品个数计）。 */
    public long totalCount() {
        long total = 0;
        for (int loc = 0; loc < index.size(); loc++) {
            UUID id = index.get(loc);
            if (id != null) {
                PalletRecord record = store.get(id);
                if (record != null) {
                    total += record.count();
                }
            }
        }
        return total;
    }

    // ---------------- 整托级 ----------------

    /** 顺序填充：放到第一个空库位。满架或该 UUID 已在架上返回 -1（一托一库位，防重复引用刷货）。 */
    public int insertPallet(PalletRecord record) {
        if (hasPallet(record.id())) {
            return -1;
        }
        int slot = firstFree();
        if (slot < 0) {
            return -1;
        }
        store.update(record.id(), record);
        index.set(slot, record.id());
        summary.add(record.item(), record.count(), slot);
        return slot;
    }

    /** 该 UUID 是否已占用某个库位。 */
    public boolean hasPallet(UUID id) {
        if (id == null) {
            return false;
        }
        for (int loc = 0; loc < index.size(); loc++) {
            if (id.equals(index.get(loc))) {
                return true;
            }
        }
        return false;
    }

    /** 整托取出；空位返回 null。 */
    public PalletRecord extractPallet(int loc) {
        UUID id = index.get(loc);
        if (id == null) {
            return null;
        }
        PalletRecord record = store.get(id);
        index.set(loc, null);
        if (record != null) {
            summary.remove(record.item(), record.count(), loc);
        }
        return record;
    }

    private int firstFree() {
        for (int loc = 0; loc < index.size(); loc++) {
            if (index.get(loc) == null) {
                return loc;
            }
        }
        return -1;
    }

    /**
     * 拆除用：按库位顺序取出全部托盘记录，并清空库位索引与汇总表。
     *
     * <p><b>不动登记簿</b>：拆下来的托盘物品只带 UUID 组件，内容仍要靠登记簿查。
     * 记录一旦删掉，掉落物就成了空托、内容凭空消失 —— 守恒不变量要求记录留着。</p>
     *
     * @return 按库位升序的记录快照；空架返回空列表
     */
    public java.util.List<PalletRecord> drain() {
        java.util.List<PalletRecord> drained = new java.util.ArrayList<>();
        for (int loc = 0; loc < index.size(); loc++) {
            UUID id = index.get(loc);
            if (id == null) {
                continue;
            }
            PalletRecord record = store.get(id);
            index.set(loc, null);
            if (record != null) {
                summary.remove(record.item(), record.count(), loc);
                drained.add(record);
            }
        }
        return drained;
    }

    // ---------------- 物品级（Core commit 走这条） ----------------

    /**
     * 取物品，最多 {@code max} 个；simulate 不改状态。
     *
     * <p><b>跨托累计</b>：一托一物，同一个物品可能散在多托里，而 Core 的
     * {@code commit} 是「全有或全无」——只从一托取会让它误判 SHORTAGE。
     * 所以这里沿库位顺序累加，直到凑够 {@code max} 或没有可取的托。</p>
     *
     * <p>过滤谓词可能匹配多种物品；为保证返回值是**一种**物品，
     * 一旦开始取就只继续取同种物品，遇到别的种类就跳过。</p>
     */
    public ItemStack extract(Predicate<ItemStack> filter, int max, boolean simulate) {
        if (max <= 0) {
            return ItemStack.EMPTY;
        }
        Item taken = null;
        int total = 0;
        for (int loc = 0; loc < index.size() && total < max; loc++) {
            UUID id = index.get(loc);
            if (id == null) {
                continue;
            }
            PalletRecord record = store.get(id);
            if (record == null) {
                continue;
            }
            if (taken != null && record.item() != taken) {
                continue;
            }
            if (!filter.test(new ItemStack(record.item()))) {
                continue;
            }
            int take = Math.min(max - total, record.count());
            if (take <= 0) {
                continue;
            }
            if (taken == null) {
                taken = record.item();
            }
            total += take;
            if (!simulate) {
                int left = record.count() - take;
                summary.remove(record.item(), record.count(), loc);
                if (left <= 0) {
                    index.set(loc, null);
                    store.remove(id);
                } else {
                    summary.add(record.item(), left, loc);
                    store.update(id, new PalletRecord(record.id(), record.item(), left,
                            record.label(), record.batch(), record.container(), record.capacityStacks()));
                }
            }
        }
        return taken == null ? ItemStack.EMPTY : new ItemStack(taken, total);
    }

    /** 一托可装该物品的数量：16 堆 × 物品单堆上限（普通物品 1024，末影珍珠等 16 堆叠物品为 256）。 */
    private static int palletCapacity(Item item) {
        return PalletPacking.PALLET_STACKS * Math.max(1, new ItemStack(item).getMaxStackSize());
    }

    /** 已有托/笼的满载件数：按记录上的承载容器堆数（托盘 16 / 物料笼 27）× 物品单堆上限。 */
    private static int palletCapacity(PalletRecord record) {
        return record.effectiveCapacityStacks() * Math.max(1, new ItemStack(record.item()).getMaxStackSize());
    }

    /** 放回物品：先塞同类托盘的剩余空间，再顺序开新托。返回放不进的余量。 */
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack remaining = stack.copy();
        int capacityPerPallet = palletCapacity(remaining.getItem());

        for (int loc = 0; loc < index.size() && !remaining.isEmpty(); loc++) {
            UUID id = index.get(loc);
            if (id == null) {
                continue;
            }
            PalletRecord record = store.get(id);
            if (record == null || record.item() != remaining.getItem()) {
                continue;
            }
            int room = palletCapacity(record) - record.count();
            if (room <= 0) {
                continue;
            }
            int moved = Math.min(room, remaining.getCount());
            if (!simulate) {
                summary.add(record.item(), moved, loc);
                store.update(id, new PalletRecord(record.id(), record.item(), record.count() + moved,
                        record.label(), record.batch(), record.container(), record.capacityStacks()));
            }
            remaining.shrink(moved);
        }

        int[] simulatedFreeSlots = null;
        int simulatedFreeIndex = 0;
        if (simulate) {
            int free = index.free();
            simulatedFreeSlots = new int[free];
            int n = 0;
            for (int loc = 0; loc < index.size() && n < free; loc++) {
                if (index.get(loc) == null) {
                    simulatedFreeSlots[n++] = loc;
                }
            }
        }
        while (!remaining.isEmpty()) {
            int slot;
            if (simulate) {
                if (simulatedFreeIndex >= simulatedFreeSlots.length) {
                    break;
                }
                slot = simulatedFreeSlots[simulatedFreeIndex++];
            } else {
                slot = firstFree();
                if (slot < 0) {
                    break;
                }
            }
            int moved = Math.min(capacityPerPallet, remaining.getCount());
            if (!simulate) {
                UUID id = store.create(remaining.getItem(), moved, null);
                PalletRecord record = store.get(id);
                index.set(slot, id);
                summary.add(record.item(), moved, slot);
            }
            remaining.shrink(moved);
        }
        return remaining;
    }

    /**
     * 只填**已有同种托盘**的空位，不新开托。
     *
     * <p>存取口收散件走这条路：散件不该凭空造出新的一托（那会绕过「整托入库」的语义），
     * 只能补进已经存在的同种托盘。没有可填的托 → 整份退回。</p>
     *
     * @return 放不进的余量
     */
    public ItemStack topUp(ItemStack stack, boolean simulate) {
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack remaining = stack.copy();
        int capacityPerPallet = palletCapacity(remaining.getItem());
        for (int loc = 0; loc < index.size() && !remaining.isEmpty(); loc++) {
            UUID id = index.get(loc);
            if (id == null) {
                continue;
            }
            PalletRecord record = store.get(id);
            if (record == null || record.item() != remaining.getItem()) {
                continue;
            }
            int room = palletCapacity(record) - record.count();
            if (room <= 0) {
                continue;
            }
            int moved = Math.min(room, remaining.getCount());
            if (!simulate) {
                summary.add(record.item(), moved, loc);
                store.update(id, new PalletRecord(record.id(), record.item(), record.count() + moved,
                        record.label(), record.batch(), record.container(), record.capacityStacks()));
            }
            remaining.shrink(moved);
        }
        return remaining;
    }
    // ---------------- 存档 ----------------

    public CompoundTag save() {
        return index.save();
    }

    public void load(CompoundTag tag) {
        index.load(tag);
        summary.clear();
        for (int loc = 0; loc < index.size(); loc++) {
            UUID id = index.get(loc);
            if (id != null) {
                PalletRecord record = store.get(id);
                if (record != null) {
                    summary.add(record.item(), record.count(), loc);
                }
            }
        }
    }
}