package io.github.muxue1230.mi.storage.logic;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * 立体仓库（AS/RS，S3）的纯逻辑：巷道 × 列（bay） × 层（level） × 深（单深/双深），
 * 每库位存一整堆物品，堆垛机按巷道独立运行并记录移动步数。
 *
 * <ul>
 *   <li><b>单深（deep=1）</b>：每库位单托盘，直接存取；</li>
 *   <li><b>双深（deep=2）</b>：每对库位分前（depth=0）/后（depth=1）；
 *       入库优先放后排以保持前排可用；取后排且前排有货时需把前排暂移缓冲（双伸位倒库），
 *       额外计 2 步并保持前排物品不变；</li>
 *   <li><b>堆垛机调度</b>：每巷道一台堆垛机，初始在 (bay=0, level=0)；
 *       入库/出库选择总代价（移动距离 + 倒库代价）最小的库位，
 *       同分时依次偏好：巷道号小 → 列小 → 层低 → 入库偏深/出库偏前；</li>
 *   <li><b>步数统计</b>：每次操作累计 {@code 移动距离 + 倒库代价 + 1（取放动作）} 到 {@code totalSteps}。</li>
 * </ul>
 *
 * <p>默认 2 巷道 × 20 列 × 25 层：单深 1000 库位、双深 2000 库位（规格范围 1000–20000 库位）；
 * 堆垛机按存取次数累计磨损（容量 {@link #WEAR_CAPACITY_STEPS}）。</p>
 */
public final class Asrs {
    public enum Deep {
        SINGLE(1),
        DOUBLE(2);

        private final int depth;

        Deep(int depth) {
            this.depth = depth;
        }

        public int depth() {
            return depth;
        }
    }

    public static final int DEFAULT_LANES = 2;
    public static final int DEFAULT_BAYS = 20;
    public static final int DEFAULT_LEVELS = 25;
    /** 堆垛机磨损容量（存取次数）：默认 2 巷道 × 20 列 × 25 层，单深 1000 / 双深 2000 库位。 */
    public static final long WEAR_CAPACITY_STEPS = 200000L;
    /** 任务 FIFO 队列上限（入库/出库请求），超出的请求直接拒绝。 */
    public static final int MAX_QUEUE = 16;

    public enum TaskKind {
        STORE,
        EXTRACT
    }

    /** FIFO 任务：STORE 的 stack 为待入库余量；EXTRACT 的 stack 为模板（count 为请求上限）。 */
    public static final class Task {
        private final TaskKind kind;
        private ItemStack stack;

        public Task(TaskKind kind, ItemStack stack) {
            this.kind = kind;
            this.stack = stack;
        }

        public TaskKind kind() {
            return kind;
        }

        public ItemStack stack() {
            return stack.copy();
        }
    }

    private final int lanes;
    private final int bays;
    private final int levels;
    private final int deep;
    private final ItemStack[] slots;
    private final int[] craneBay;
    private final int[] craneLevel;
    private long totalSteps;
    private long wearSteps;
    private final ArrayDeque<Task> taskQueue = new ArrayDeque<>();
    private ItemStack output = ItemStack.EMPTY;
    private final List<ItemStack> pendingStores = new ArrayList<>();
    private long completedTasks;
    private long failedTasks;

    public Asrs(Deep mode) {
        this(DEFAULT_LANES, DEFAULT_BAYS, DEFAULT_LEVELS, mode == null ? 1 : mode.depth());
    }

    public Asrs(int lanes, int bays, int levels, int deep) {
        if (lanes <= 0 || bays <= 0 || levels <= 0) {
            throw new IllegalArgumentException("巷道/列/层必须为正: " + lanes + "/" + bays + "/" + levels);
        }
        if (deep != 1 && deep != 2) {
            throw new IllegalArgumentException("深度只能是 1（单深）或 2（双深）: " + deep);
        }
        this.lanes = lanes;
        this.bays = bays;
        this.levels = levels;
        this.deep = deep;
        this.slots = new ItemStack[lanes * bays * levels * deep];
        for (int i = 0; i < slots.length; i++) {
            slots[i] = ItemStack.EMPTY;
        }
        this.craneBay = new int[lanes];
        this.craneLevel = new int[lanes];
    }

    public int lanes() {
        return lanes;
    }

    public int bays() {
        return bays;
    }

    public int levels() {
        return levels;
    }

    public int deep() {
        return deep;
    }

    public boolean isDoubleDeep() {
        return deep == 2;
    }

    public int slots() {
        return slots.length;
    }

    public int occupied() {
        int total = 0;
        for (ItemStack stack : slots) {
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

    public int craneBay(int lane) {
        checkLane(lane);
        return craneBay[lane];
    }

    public int craneLevel(int lane) {
        checkLane(lane);
        return craneLevel[lane];
    }

    public long totalSteps() {
        return totalSteps;
    }

    /** 堆垛机磨损累计（每次真实存取/移库操作 +1，模拟不计；读档保留）。 */
    public long wearSteps() {
        return wearSteps;
    }

    public void setWearSteps(long value) {
        this.wearSteps = Math.max(0L, value);
    }

    public long wearCapacity() {
        return WEAR_CAPACITY_STEPS;
    }

    public boolean wornOut() {
        return wearSteps >= WEAR_CAPACITY_STEPS;
    }

    /** 维护修复堆垛机磨损；无磨损返回 {@code false}。 */
    public boolean repair() {
        if (wearSteps <= 0L) {
            return false;
        }
        wearSteps = 0L;
        return true;
    }

    /** 磨损剩余比例（1.0 全新 → 0.0 磨完）。 */
    public double wearRemaining() {
        double remain = 1.0 - ((double) wearSteps / (double) WEAR_CAPACITY_STEPS);
        return Math.max(0.0, Math.min(1.0, remain));
    }

    private int index(int lane, int bay, int level, int depth) {
        return (((lane * bays + bay) * levels + level) * deep) + depth;
    }

    private void checkLane(int lane) {
        if (lane < 0 || lane >= lanes) {
            throw new IllegalArgumentException("巷道越界: " + lane);
        }
    }

    /** 指定库位物品副本；越界返回空。 */
    public ItemStack slot(int lane, int bay, int level, int depth) {
        if (lane < 0 || lane >= lanes || bay < 0 || bay >= bays || level < 0 || level >= levels
                || depth < 0 || depth >= deep) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slots[index(lane, bay, level, depth)];
        return stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
    }

    /** 入库一整堆；成功返回空（全部收下），无空位或已磨完返回原堆。 */
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (wornOut()) {
            return stack.copy();
        }
        int maxStack = Math.max(1, stack.getMaxStackSize());
        int remaining = stack.getCount();
        if (simulate) {
            int freeSlots = 0;
            for (ItemStack slot : slots) {
                if (slot.isEmpty()) {
                    freeSlots++;
                }
            }
            int wearBudget = (int) Math.min(freeSlots, WEAR_CAPACITY_STEPS - wearSteps);
            int accepted = Math.min(remaining, wearBudget * maxStack);
            if (accepted <= 0) {
                return stack.copy();
            }
            return remaining > accepted ? stack.copyWithCount(remaining - accepted) : ItemStack.EMPTY;
        }
        boolean placedAny = false;
        while (remaining > 0 && !wornOut()) {
            int bestScore = Integer.MAX_VALUE;
            int bestLane = -1;
            int bestBay = -1;
            int bestLevel = -1;
            int bestDepth = -1;
            for (int lane = 0; lane < lanes; lane++) {
                for (int bay = 0; bay < bays; bay++) {
                    for (int level = 0; level < levels; level++) {
                        for (int depth = deep - 1; depth >= 0; depth--) {
                            if (!slots[index(lane, bay, level, depth)].isEmpty()) {
                                continue;
                            }
                            int extra = (deep == 2 && depth == 1 && !slots[index(lane, bay, level, 0)].isEmpty()) ? 2 : 0;
                            int score = travel(lane, bay, level) + extra;
                            if (score < bestScore) {
                                bestScore = score;
                                bestLane = lane;
                                bestBay = bay;
                                bestLevel = level;
                                bestDepth = depth;
                            }
                        }
                    }
                }
            }
            if (bestLane < 0) {
                break;
            }
            int put = Math.min(maxStack, remaining);
            slots[index(bestLane, bestBay, bestLevel, bestDepth)] = stack.copyWithCount(put);
            craneBay[bestLane] = bestBay;
            craneLevel[bestLane] = bestLevel;
            totalSteps += bestScore + 1L;
            wearSteps++;
            remaining -= put;
            placedAny = true;
        }
        if (!placedAny) {
            return stack.copy();
        }
        return remaining > 0 ? stack.copyWithCount(remaining) : ItemStack.EMPTY;
    }

    /** 出库：选总代价最小的匹配库位，从该库位取至多 {@code maxCount}；已磨完返回空。 */
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        if (maxCount <= 0 || wornOut()) {
            return ItemStack.EMPTY;
        }
        int bestScore = Integer.MAX_VALUE;
        int bestLane = -1;
        int bestBay = -1;
        int bestLevel = -1;
        int bestDepth = -1;
        for (int lane = 0; lane < lanes; lane++) {
            for (int bay = 0; bay < bays; bay++) {
                for (int level = 0; level < levels; level++) {
                    for (int depth = 0; depth < deep; depth++) {
                        ItemStack stack = slots[index(lane, bay, level, depth)];
                        if (stack.isEmpty()) {
                            continue;
                        }
                        if (filter != null && !filter.test(stack.copy())) {
                            continue;
                        }
                        int extra = (deep == 2 && depth == 1 && !slots[index(lane, bay, level, 0)].isEmpty()) ? 2 : 0;
                        int score = travel(lane, bay, level) + extra;
                        if (score < bestScore) {
                            bestScore = score;
                            bestLane = lane;
                            bestBay = bay;
                            bestLevel = level;
                            bestDepth = depth;
                        }
                    }
                }
            }
        }
        if (bestLane < 0) {
            return ItemStack.EMPTY;
        }
        ItemStack stored = slots[index(bestLane, bestBay, bestLevel, bestDepth)];
        int take = Math.min(maxCount, stored.getCount());
        ItemStack out = stored.copyWithCount(take);
        if (!simulate) {
            if (take >= stored.getCount()) {
                slots[index(bestLane, bestBay, bestLevel, bestDepth)] = ItemStack.EMPTY;
            } else {
                slots[index(bestLane, bestBay, bestLevel, bestDepth)] = stored.copyWithCount(stored.getCount() - take);
            }
            craneBay[bestLane] = bestBay;
            craneLevel[bestLane] = bestLevel;
            totalSteps += bestScore + 1L;
            wearSteps++;
        }
        return out;
    }

    /**
     * 移库：把匹配的最优（代价最小）库位的整托移到指定空库位。
     *
     * <p>双深规则同样适用：源/目标为后排且前排有货时各计 2 步倒库代价；
     * 目标越界/被占/无匹配返回 {@code false}；模拟不改库位、堆垛机位置与步数。
     * 目标与源可为同一库位（视为无操作成功）。</p>
     */
    public boolean relocate(Predicate<ItemStack> filter, int targetLane, int targetBay, int targetLevel,
                            int targetDepth, boolean simulate) {
        if (wornOut()) {
            return false;
        }
        if (targetLane < 0 || targetLane >= lanes || targetBay < 0 || targetBay >= bays
                || targetLevel < 0 || targetLevel >= levels || targetDepth < 0 || targetDepth >= deep) {
            return false;
        }
        if (!slots[index(targetLane, targetBay, targetLevel, targetDepth)].isEmpty()) {
            return false;
        }
        int bestScore = Integer.MAX_VALUE;
        int bestLane = -1;
        int bestBay = -1;
        int bestLevel = -1;
        int bestDepth = -1;
        for (int lane = 0; lane < lanes; lane++) {
            for (int bay = 0; bay < bays; bay++) {
                for (int level = 0; level < levels; level++) {
                    for (int depth = 0; depth < deep; depth++) {
                        ItemStack stack = slots[index(lane, bay, level, depth)];
                        if (stack.isEmpty() || (filter != null && !filter.test(stack.copy()))) {
                            continue;
                        }
                        int extra = (deep == 2 && depth == 1 && !slots[index(lane, bay, level, 0)].isEmpty()) ? 2 : 0;
                        int score = travel(lane, bay, level) + extra;
                        if (score < bestScore) {
                            bestScore = score;
                            bestLane = lane;
                            bestBay = bay;
                            bestLevel = level;
                            bestDepth = depth;
                        }
                    }
                }
            }
        }
        if (bestLane < 0) {
            return false;
        }
        if (bestLane == targetLane && bestBay == targetBay && bestLevel == targetLevel && bestDepth == targetDepth) {
            return true;
        }
        int targetExtra = (deep == 2 && targetDepth == 1
                && !slots[index(targetLane, targetBay, targetLevel, 0)].isEmpty()) ? 2 : 0;
        if (!simulate) {
            ItemStack moved = slots[index(bestLane, bestBay, bestLevel, bestDepth)];
            slots[index(bestLane, bestBay, bestLevel, bestDepth)] = ItemStack.EMPTY;
            slots[index(targetLane, targetBay, targetLevel, targetDepth)] = moved;
            int travelToTarget = Math.abs(targetBay - bestBay) + Math.abs(targetLevel - bestLevel);
            craneBay[targetLane] = targetBay;
            craneLevel[targetLane] = targetLevel;
            totalSteps += bestScore + 1L + travelToTarget + targetExtra + 1L;
            wearSteps++;
        }
        return true;
    }

    // ---------------- FIFO 任务队列（≤16）与出库暂存 ----------------

    public int queueSize() {
        return taskQueue.size();
    }

    public boolean queueFull() {
        return taskQueue.size() >= MAX_QUEUE;
    }

    public long completedTasks() {
        return completedTasks;
    }

    public long failedTasks() {
        return failedTasks;
    }

    /** 出库暂存（队列出库任务的产物，等待外部取走）。 */
    public ItemStack output() {
        return output.isEmpty() ? ItemStack.EMPTY : output.copy();
    }

    /** 取出并清空自上次调用以来队列入库任务实际入库的货物（供宿主推 STORE 事件）。 */
    public List<ItemStack> drainPendingStores() {
        List<ItemStack> out = new ArrayList<>(pendingStores);
        pendingStores.clear();
        return out;
    }

    public boolean outputEmpty() {
        return output.isEmpty();
    }

    /** 从出库暂存取货；模拟不改暂存。 */
    public ItemStack takeOutput(int maxCount, boolean simulate) {
        if (output.isEmpty() || maxCount <= 0) {
            return ItemStack.EMPTY;
        }
        int take = Math.min(maxCount, output.getCount());
        ItemStack out = output.copyWithCount(take);
        if (!simulate) {
            output = take >= output.getCount() ? ItemStack.EMPTY : output.copyWithCount(output.getCount() - take);
        }
        return out;
    }

    /** 入队入库任务（FIFO，≤16）；超单堆上限的堆按堆上限拆成多个任务，满队/空堆返回 false。 */
    public boolean queueStore(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        int maxStack = Math.max(1, stack.getMaxStackSize());
        int chunks = (stack.getCount() + maxStack - 1) / maxStack;
        if (taskQueue.size() + chunks > MAX_QUEUE) {
            return false;
        }
        int remaining = stack.getCount();
        while (remaining > 0) {
            int chunk = Math.min(maxStack, remaining);
            taskQueue.addLast(new Task(TaskKind.STORE, stack.copyWithCount(chunk)));
            remaining -= chunk;
        }
        return true;
    }

    /** 入队出库任务（FIFO，≤16）；模板物品与数量上限按物品单堆上限截断；满队/非法返回 false。 */
    public boolean queueExtract(ItemStack template, int maxCount) {
        if (template == null || template.isEmpty() || maxCount <= 0 || queueFull()) {
            return false;
        }
        int maxStack = Math.max(1, template.getMaxStackSize());
        taskQueue.addLast(new Task(TaskKind.EXTRACT, template.copyWithCount(Math.min(maxStack, maxCount))));
        return true;
    }

    /**
     * 推进队首任务（每 tick 至多处理一个动作）；返回是否发生变化。
     *
     * <ul>
     *   <li>STORE：整堆入库完成 → 出队并计完成；只能部分入库 → 队首余量更新（守恒，不计完成）；
     *       完全放不下 → 原地等待（不丢货、不阻塞其他库位规则）；</li>
     *   <li>EXTRACT：产物进 {@link #output()}（容量为物品单堆上限，异种物品占位时等待）；取到部分则保留余量请求，
     *       下一次取不到 → 出队并计失败；完全不匹配/无货 → 出队并计失败。</li>
     * </ul>
     */
    public boolean tickTasks() {
        if (taskQueue.isEmpty() || wornOut()) {
            return false;
        }
        Task head = taskQueue.peekFirst();
        if (head.kind == TaskKind.STORE) {
            int before = head.stack.getCount();
            ItemStack leftover = insert(head.stack, false);
            int accepted = before - (leftover == null ? 0 : leftover.getCount());
            if (accepted > 0) {
                pendingStores.add(head.stack.copyWithCount(accepted));
            }
            if (leftover.isEmpty()) {
                taskQueue.pollFirst();
                completedTasks++;
                return true;
            }
            if (leftover.getCount() < head.stack.getCount()) {
                head.stack = leftover;
                return true;
            }
            return false;
        }
        if (!output.isEmpty() && !ItemStack.isSameItemSameComponents(output, head.stack)) {
            return false;
        }
        int outputLimit = Math.max(1, head.stack.getMaxStackSize());
        int room = outputLimit - (output.isEmpty() ? 0 : output.getCount());
        if (room <= 0) {
            return false;
        }
        int want = Math.min(head.stack.getCount(), room);
        ItemStack got = extract(s -> ItemStack.isSameItemSameComponents(s, head.stack), want, false);
        if (got.isEmpty()) {
            taskQueue.pollFirst();
            failedTasks++;
            return true;
        }
        output = output.isEmpty() ? got : output.copyWithCount(output.getCount() + got.getCount());
        int remaining = head.stack.getCount() - got.getCount();
        if (remaining <= 0) {
            taskQueue.pollFirst();
            completedTasks++;
        } else {
            head.stack = head.stack.copyWithCount(remaining);
        }
        return true;
    }

    /** 队首任务副本（无任务返回 null）。 */
    public Task peekTask() {
        Task head = taskQueue.peekFirst();
        return head == null ? null : new Task(head.kind, head.stack.copy());
    }

    /** 队列全部任务副本（FIFO 顺序，存档/掉落用）。 */
    public List<Task> queueSnapshot() {
        List<Task> out = new ArrayList<>(taskQueue.size());
        for (Task task : taskQueue) {
            out.add(new Task(task.kind, task.stack.copy()));
        }
        return out;
    }

    /** 清空队列与出库暂存（拆除掉落/读档前）。 */
    public void clearQueueAndOutput() {
        taskQueue.clear();
        output = ItemStack.EMPTY;
        pendingStores.clear();
    }

    /**
     * 任务取消：清空队列与出库暂存，并返回取消瞬间仍由它们持有的全部货物
     * （出库暂存 + 各 STORE 任务的未入库余量；EXTRACT 请求本身不持货）。
     *
     * <p>调用方必须把返回的货物返还/掉落，保证「库位 + 在途」总量守恒。</p>
     */
    public List<ItemStack> cancelQueue() {
        List<ItemStack> held = new ArrayList<>();
        if (!output.isEmpty()) {
            held.add(output.copy());
        }
        for (Task task : taskQueue) {
            if (task.kind == TaskKind.STORE && !task.stack.isEmpty()) {
                held.add(task.stack.copy());
            }
        }
        taskQueue.clear();
        output = ItemStack.EMPTY;
        return held;
    }

    public void restoreOutput(ItemStack stack) {
        output = stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
    }

    /** 读档恢复队首到队尾的任务（先清空当前队列）。 */
    public void restoreQueue(List<Task> tasks) {
        taskQueue.clear();
        if (tasks == null) {
            return;
        }
        for (Task task : tasks) {
            if (task != null && !task.stack.isEmpty() && !queueFull()) {
                taskQueue.addLast(new Task(task.kind, task.stack.copy()));
            }
        }
    }

    public void setTaskCounters(long completed, long failed) {
        this.completedTasks = Math.max(0L, completed);
        this.failedTasks = Math.max(0L, failed);
    }

    private int travel(int lane, int bay, int level) {
        return Math.abs(bay - craneBay[lane]) + Math.abs(level - craneLevel[lane]);
    }

    public int count(Predicate<ItemStack> filter) {
        int total = 0;
        for (ItemStack stack : slots) {
            if (!stack.isEmpty() && (filter == null || filter.test(stack.copy()))) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** 全库物品总数（所有库位堆叠数量之和）。 */
    public long totalCount() {
        return count(null);
    }

    /** 指定物品总数（直接扫描库位，避免快照拷贝）。 */
    public long countItem(net.minecraft.world.item.Item item) {
        if (item == null) {
            return 0L;
        }
        long total = 0L;
        for (ItemStack stack : slots) {
            if (!stack.isEmpty() && stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** 库位内物品种类数（直接扫描库位，不构造快照）。 */
    public int kinds() {
        java.util.HashSet<net.minecraft.world.item.Item> kinds = new java.util.HashSet<>();
        for (ItemStack stack : slots) {
            if (!stack.isEmpty()) {
                kinds.add(stack.getItem());
            }
        }
        return kinds.size();
    }

    /** 库位快照（按内部索引顺序的副本，存档/恢复用）。 */
    public List<ItemStack> snapshot() {
        List<ItemStack> out = new ArrayList<>(slots.length);
        for (ItemStack stack : slots) {
            out.add(stack.isEmpty() ? ItemStack.EMPTY : stack.copy());
        }
        return out;
    }

    /** 读档恢复库位（按内部索引顺序，超出截断）；超单堆上限的堆按堆上限拆到后续空库位。 */
    public void restore(List<ItemStack> stacks) {
        for (int i = 0; i < slots.length; i++) {
            slots[i] = ItemStack.EMPTY;
        }
        if (stacks != null) {
            int next = 0;
            for (ItemStack stack : stacks) {
                if (next >= slots.length) {
                    break;
                }
                if (stack == null || stack.isEmpty()) {
                    next++;
                    continue;
                }
                int maxStack = Math.max(1, stack.getMaxStackSize());
                int remaining = stack.getCount();
                int target = next;
                while (remaining > 0 && target < slots.length) {
                    if (!slots[target].isEmpty()) {
                        target++;
                        continue;
                    }
                    int chunk = Math.min(maxStack, remaining);
                    slots[target] = stack.copyWithCount(chunk);
                    remaining -= chunk;
                    target++;
                }
                next = target;
            }
        }
        for (int lane = 0; lane < lanes; lane++) {
            craneBay[lane] = 0;
            craneLevel[lane] = 0;
        }
        totalSteps = 0;
    }

    public void clear() {
        for (int i = 0; i < slots.length; i++) {
            slots[i] = ItemStack.EMPTY;
        }
    }
}
