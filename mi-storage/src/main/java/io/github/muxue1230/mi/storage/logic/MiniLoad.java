package io.github.muxue1230.mi.storage.logic;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * 料箱穿梭库（miniload，S3）的纯逻辑：巷道 × 列（bay） × 层（level）库位，每库位一只料箱
 * （单物品、容量上限 {@link #DEFAULT_BIN_CAPACITY} 件）；每巷道一套穿梭车（水平）+ 提升机（垂直）。
 *
 * <ul>
 *   <li><b>调度</b>：穿梭车初始在 bay=0、提升机初始在 level=0；存取按
 *       {@code |Δbay| + |Δlevel|} 最小选库位，同分依次偏好巷道号小 → 列小 → 层低；</li>
 *   <li><b>入库</b>：可跨多只料箱拆分（先填同物品未满箱或空箱），每次放箱计 {@code 代价 + 1} 步；</li>
 *   <li><b>出库</b>：按过滤条件从代价最小的料箱开始取，可跨多只同物品料箱拼满请求数量，
 *       每取一箱计 {@code 代价 + 1} 步；</li>
 *   <li><b>模拟</b>：{@code simulate=true} 不改变库位、穿梭车/提升机位置与步数。</li>
 * </ul>
 *
 * <p>默认 2 巷道 × 20 列 × 15 层 = 600 只料箱（规格范围 500–5000 料箱），每箱 16 件。</p>
 */
public final class MiniLoad {
    public static final int DEFAULT_AISLES = 2;
    public static final int DEFAULT_BAYS = 20;
    public static final int DEFAULT_LEVELS = 15;
    public static final int DEFAULT_BIN_CAPACITY = 16;

    private final int aisles;
    private final int bays;
    private final int levels;
    private final int binCapacity;
    private final ItemStack[] bins;
    private final int[] shuttleBay;
    private final int[] liftLevel;
    private long totalSteps;

    public MiniLoad() {
        this(DEFAULT_AISLES, DEFAULT_BAYS, DEFAULT_LEVELS, DEFAULT_BIN_CAPACITY);
    }

    public MiniLoad(int aisles, int bays, int levels, int binCapacity) {
        if (aisles <= 0 || bays <= 0 || levels <= 0) {
            throw new IllegalArgumentException("巷道/列/层必须为正: " + aisles + "/" + bays + "/" + levels);
        }
        if (binCapacity <= 0) {
            throw new IllegalArgumentException("料箱容量必须为正: " + binCapacity);
        }
        this.aisles = aisles;
        this.bays = bays;
        this.levels = levels;
        this.binCapacity = binCapacity;
        this.bins = new ItemStack[aisles * bays * levels];
        for (int i = 0; i < bins.length; i++) {
            bins[i] = ItemStack.EMPTY;
        }
        this.shuttleBay = new int[aisles];
        this.liftLevel = new int[aisles];
    }

    public int aisles() {
        return aisles;
    }

    public int bays() {
        return bays;
    }

    public int levels() {
        return levels;
    }

    public int binCapacity() {
        return binCapacity;
    }

    public int slots() {
        return bins.length;
    }

    public int occupied() {
        int total = 0;
        for (ItemStack stack : bins) {
            if (!stack.isEmpty()) {
                total++;
            }
        }
        return total;
    }

    public int free() {
        return slots() - occupied();
    }

    public boolean isEmpty() {
        return occupied() == 0;
    }

    public int shuttleBay(int aisle) {
        checkAisle(aisle);
        return shuttleBay[aisle];
    }

    public int liftLevel(int aisle) {
        checkAisle(aisle);
        return liftLevel[aisle];
    }

    public long totalSteps() {
        return totalSteps;
    }

    private void checkAisle(int aisle) {
        if (aisle < 0 || aisle >= aisles) {
            throw new IllegalArgumentException("巷道越界: " + aisle);
        }
    }

    private int index(int aisle, int bay, int level) {
        return (aisle * bays + bay) * levels + level;
    }

    /** 第一只非空料箱的物品（空库返回 null）；供能力适配器计算单次出料上限，避免拷贝。 */
    public net.minecraft.world.item.Item firstStoredItem() {
        for (ItemStack stack : bins) {
            if (!stack.isEmpty()) {
                return stack.getItem();
            }
        }
        return null;
    }

    /** 指定料箱物品副本；越界返回空。 */
    public ItemStack bin(int aisle, int bay, int level) {
        if (aisle < 0 || aisle >= aisles || bay < 0 || bay >= bays || level < 0 || level >= levels) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = bins[index(aisle, bay, level)];
        return stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
    }

    private int travel(int aisle, int bay, int level, int[] sBay, int[] lLevel) {
        return Math.abs(bay - sBay[aisle]) + Math.abs(level - lLevel[aisle]);
    }

    /** 入库：可跨多只料箱拆分；返回未收下的剩余堆（全部收下返回空）。 */
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack[] workBins = simulate ? bins.clone() : bins;
        int[] workShuttle = simulate ? shuttleBay.clone() : shuttleBay;
        int[] workLift = simulate ? liftLevel.clone() : liftLevel;
        long addedSteps = 0;
        int remaining = stack.getCount();
        ItemStack template = stack.copyWithCount(1);
        int maxStack = Math.max(1, stack.getMaxStackSize());
        int capacity = Math.min(binCapacity, maxStack);
        while (remaining > 0) {
            int bestScore = Integer.MAX_VALUE;
            int bestAisle = -1;
            int bestBay = -1;
            int bestLevel = -1;
            for (int aisle = 0; aisle < aisles; aisle++) {
                for (int bay = 0; bay < bays; bay++) {
                    for (int level = 0; level < levels; level++) {
                        ItemStack cur = workBins[index(aisle, bay, level)];
                        boolean usable = cur.isEmpty()
                                || (ItemStack.isSameItemSameComponents(cur, template) && cur.getCount() < capacity);
                        if (!usable) {
                            continue;
                        }
                        int score = travel(aisle, bay, level, workShuttle, workLift);
                        if (score < bestScore) {
                            bestScore = score;
                            bestAisle = aisle;
                            bestBay = bay;
                            bestLevel = level;
                        }
                    }
                }
            }
            if (bestAisle < 0) {
                break;
            }
            int idx = index(bestAisle, bestBay, bestLevel);
            ItemStack cur = workBins[idx];
            int room = capacity - (cur.isEmpty() ? 0 : cur.getCount());
            int put = Math.min(room, remaining);
            workBins[idx] = cur.isEmpty() ? stack.copyWithCount(put) : cur.copyWithCount(cur.getCount() + put);
            workShuttle[bestAisle] = bestBay;
            workLift[bestAisle] = bestLevel;
            addedSteps += bestScore + 1L;
            remaining -= put;
        }
        if (!simulate) {
            totalSteps += addedSteps;
        }
        if (remaining <= 0) {
            return ItemStack.EMPTY;
        }
        return stack.copyWithCount(remaining);
    }

    /** 出库：按过滤条件跨料箱取至多 {@code maxCount}；只从最先选中的物品类型取。 */
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        if (maxCount <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack[] workBins = simulate ? bins.clone() : bins;
        int[] workShuttle = simulate ? shuttleBay.clone() : shuttleBay;
        int[] workLift = simulate ? liftLevel.clone() : liftLevel;
        long addedSteps = 0;
        int remaining = maxCount;
        ItemStack result = ItemStack.EMPTY;
        while (remaining > 0) {
            int bestScore = Integer.MAX_VALUE;
            int bestAisle = -1;
            int bestBay = -1;
            int bestLevel = -1;
            for (int aisle = 0; aisle < aisles; aisle++) {
                for (int bay = 0; bay < bays; bay++) {
                    for (int level = 0; level < levels; level++) {
                        ItemStack cur = workBins[index(aisle, bay, level)];
                        if (cur.isEmpty()) {
                            continue;
                        }
                        if (filter != null && !filter.test(cur.copy())) {
                            continue;
                        }
                        if (!result.isEmpty() && !ItemStack.isSameItemSameComponents(cur, result)) {
                            continue;
                        }
                        int score = travel(aisle, bay, level, workShuttle, workLift);
                        if (score < bestScore) {
                            bestScore = score;
                            bestAisle = aisle;
                            bestBay = bay;
                            bestLevel = level;
                        }
                    }
                }
            }
            if (bestAisle < 0) {
                break;
            }
            int idx = index(bestAisle, bestBay, bestLevel);
            ItemStack cur = workBins[idx];
            int take = Math.min(remaining, cur.getCount());
            if (result.isEmpty()) {
                result = cur.copyWithCount(take);
            } else {
                result = result.copyWithCount(result.getCount() + take);
            }
            if (take >= cur.getCount()) {
                workBins[idx] = ItemStack.EMPTY;
            } else {
                workBins[idx] = cur.copyWithCount(cur.getCount() - take);
            }
            workShuttle[bestAisle] = bestBay;
            workLift[bestAisle] = bestLevel;
            addedSteps += bestScore + 1L;
            remaining -= take;
        }
        if (!simulate) {
            totalSteps += addedSteps;
        }
        return result;
    }

    public int count(Predicate<ItemStack> filter) {
        int total = 0;
        for (ItemStack stack : bins) {
            if (!stack.isEmpty() && (filter == null || filter.test(stack.copy()))) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** 指定物品总数（直接扫描料箱，避免快照拷贝）。 */
    public long countItem(net.minecraft.world.item.Item item) {
        if (item == null) {
            return 0L;
        }
        long total = 0L;
        for (ItemStack stack : bins) {
            if (!stack.isEmpty() && stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** 料箱内物品种类数（直接扫描料箱，不构造快照）。 */
    public int kinds() {
        java.util.HashSet<net.minecraft.world.item.Item> kinds = new java.util.HashSet<>();
        for (ItemStack stack : bins) {
            if (!stack.isEmpty()) {
                kinds.add(stack.getItem());
            }
        }
        return kinds.size();
    }

    /** 库位快照（按内部索引顺序的副本）。 */
    public List<ItemStack> snapshot() {
        List<ItemStack> out = new ArrayList<>(bins.length);
        for (ItemStack stack : bins) {
            out.add(stack.isEmpty() ? ItemStack.EMPTY : stack.copy());
        }
        return out;
    }

    /** 读档恢复库位；穿梭车/提升机位置与步数归零。 */
    public void restore(List<ItemStack> stacks) {
        for (int i = 0; i < bins.length; i++) {
            bins[i] = ItemStack.EMPTY;
        }
        if (stacks != null) {
            int next = 0;
            for (ItemStack stack : stacks) {
                if (next >= bins.length) {
                    break;
                }
                if (stack == null || stack.isEmpty()) {
                    next++;
                    continue;
                }
                int capacity = Math.min(binCapacity, Math.max(1, stack.getMaxStackSize()));
                int remaining = stack.getCount();
                int target = next;
                while (remaining > 0 && target < bins.length) {
                    if (!bins[target].isEmpty()) {
                        target++;
                        continue;
                    }
                    int count = Math.min(capacity, remaining);
                    bins[target] = stack.copyWithCount(count);
                    remaining -= count;
                    target++;
                }
                next = target;
            }
        }
        for (int aisle = 0; aisle < aisles; aisle++) {
            shuttleBay[aisle] = 0;
            liftLevel[aisle] = 0;
        }
        totalSteps = 0;
    }

    public void clear() {
        for (int i = 0; i < bins.length; i++) {
            bins[i] = ItemStack.EMPTY;
        }
    }
}
