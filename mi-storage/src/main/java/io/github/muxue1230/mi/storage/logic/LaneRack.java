package io.github.muxue1230.mi.storage.logic;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * 驶入式 / 重力货架（S2a）的纯逻辑：多巷道 × 单巷道深度，每库位放一整托/整堆物品。
 *
 * <p>巷道队首为取货口（front），FIFO/LIFO 由结构（方块类型）决定：</p>
 * <ul>
 *   <li><b>LIFO（驶入式货架，{@link Mode#LIFO}）</b>：新托盘从入口推进到最前，
 *       取货从入口拿最前面的 → 后进先出；</li>
 *   <li><b>FIFO（重力货架，{@link Mode#FIFO}）</b>：新托盘从后端滚入，取货从入口拿最前面的
 *       → 先进先出。</li>
 * </ul>
 *
 * <p>多条巷道相互独立：入库选第一条还有空位的巷道，出库选第一条非空且队首匹配的巷道。
 * 默认 4 巷道 × 深度 8 = 32 个托盘库位。</p>
 */
public final class LaneRack {
    public enum Mode {
        /** 驶入式：后进先出。 */
        LIFO,
        /** 重力式：先进先出。 */
        FIFO
    }

    public static final int DEFAULT_LANES = 4;
    public static final int DEFAULT_DEPTH = 8;

    private final Mode mode;
    private final int lanes;
    private final int depth;
    private final List<ArrayDeque<ItemStack>> rows;

    public LaneRack(Mode mode, int lanes, int depth) {
        if (mode == null) {
            throw new IllegalArgumentException("mode 不能为 null");
        }
        if (lanes <= 0 || depth <= 0) {
            throw new IllegalArgumentException("巷道数与深度必须为正: lanes=" + lanes + ", depth=" + depth);
        }
        this.mode = mode;
        this.lanes = lanes;
        this.depth = depth;
        this.rows = new ArrayList<>(lanes);
        for (int i = 0; i < lanes; i++) {
            this.rows.add(new ArrayDeque<>());
        }
    }

    public Mode mode() {
        return mode;
    }

    public int lanes() {
        return lanes;
    }

    public int depth() {
        return depth;
    }

    public int slots() {
        return lanes * depth;
    }

    public int occupied() {
        int total = 0;
        for (ArrayDeque<ItemStack> row : rows) {
            total += row.size();
        }
        return total;
    }

    public int free() {
        return slots() - occupied();
    }

    public boolean isEmpty() {
        for (ArrayDeque<ItemStack> row : rows) {
            if (!row.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private int firstLaneWithSpace() {
        for (int lane = 0; lane < lanes; lane++) {
            if (rows.get(lane).size() < depth) {
                return lane;
            }
        }
        return -1;
    }

    /**
     * 入库；超过单堆上限（{@link ItemStack#getMaxStackSize()}）时按堆上限拆分占用多个库位。
     * 全部收下返回空，无空位或只能部分收下时返回余量。
     */
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        int maxStack = Math.max(1, stack.getMaxStackSize());
        int remaining = stack.getCount();
        if (simulate) {
            int freeSlots = 0;
            for (ArrayDeque<ItemStack> row : rows) {
                freeSlots += Math.max(0, depth - row.size());
            }
            int accepted = Math.min(remaining, freeSlots * maxStack);
            if (accepted <= 0) {
                return stack.copy();
            }
            return remaining > accepted ? stack.copyWithCount(remaining - accepted) : ItemStack.EMPTY;
        }
        boolean placedAny = false;
        while (remaining > 0) {
            int lane = firstLaneWithSpace();
            if (lane < 0) {
                break;
            }
            int put = Math.min(maxStack, remaining);
            ItemStack copy = stack.copyWithCount(put);
            if (mode == Mode.LIFO) {
                rows.get(lane).addFirst(copy);
            } else {
                rows.get(lane).addLast(copy);
            }
            remaining -= put;
            placedAny = true;
        }
        if (!placedAny) {
            return stack.copy();
        }
        return remaining > 0 ? stack.copyWithCount(remaining) : ItemStack.EMPTY;
    }

    /** 出库：按巷道顺序找到第一条队首匹配的巷道，从队首取出至多 {@code maxCount}。 */
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        if (maxCount <= 0) {
            return ItemStack.EMPTY;
        }
        for (int lane = 0; lane < lanes; lane++) {
            ArrayDeque<ItemStack> row = rows.get(lane);
            if (row.isEmpty()) {
                continue;
            }
            ItemStack front = row.peekFirst();
            if (filter != null && !filter.test(front.copy())) {
                continue;
            }
            return takeFromRow(row, maxCount, simulate);
        }
        return ItemStack.EMPTY;
    }

    /** 从指定巷道队首出库（自动化按槽位取货用）。 */
    public ItemStack extractFromLane(int lane, Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        if (lane < 0 || lane >= lanes || maxCount <= 0) {
            return ItemStack.EMPTY;
        }
        ArrayDeque<ItemStack> row = rows.get(lane);
        if (row.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack front = row.peekFirst();
        if (filter != null && !filter.test(front.copy())) {
            return ItemStack.EMPTY;
        }
        return takeFromRow(row, maxCount, simulate);
    }

    private static ItemStack takeFromRow(ArrayDeque<ItemStack> row, int maxCount, boolean simulate) {
        ItemStack front = row.peekFirst();
        int take = Math.min(maxCount, front.getCount());
        if (simulate) {
            return front.copyWithCount(take);
        }
        row.pollFirst();
        if (take < front.getCount()) {
            row.addFirst(front.copyWithCount(front.getCount() - take));
        }
        return front.copyWithCount(take);
    }

    /** 巷道队首库位的副本；空巷道返回 {@link ItemStack#EMPTY}。 */
    public ItemStack front(int lane) {
        if (lane < 0 || lane >= lanes) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = rows.get(lane).peekFirst();
        return stack == null ? ItemStack.EMPTY : stack.copy();
    }

    public int count(Predicate<ItemStack> filter) {
        int total = 0;
        for (ArrayDeque<ItemStack> row : rows) {
            for (ItemStack stack : row) {
                if (filter == null || filter.test(stack.copy())) {
                    total += stack.getCount();
                }
            }
        }
        return total;
    }

    /** 全架物品总数（所有库位堆叠数量之和）。 */
    public long totalCount() {
        return count(null);
    }

    /** 读档恢复：按队首→队尾顺序填充某条巷道（超出深度截断）；超单堆上限的堆按堆上限拆槽。 */
    public void restoreLane(int lane, List<ItemStack> stacks) {
        if (lane < 0 || lane >= lanes || stacks == null) {
            return;
        }
        ArrayDeque<ItemStack> row = rows.get(lane);
        row.clear();
        for (ItemStack stack : stacks) {
            if (row.size() >= depth) {
                break;
            }
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            int maxStack = Math.max(1, stack.getMaxStackSize());
            int remaining = stack.getCount();
            while (remaining > 0 && row.size() < depth) {
                int chunk = Math.min(maxStack, remaining);
                row.addLast(stack.copyWithCount(chunk));
                remaining -= chunk;
            }
            if (row.size() >= depth) {
                break;
            }
        }
    }

    /** 某条巷道当前从队首到队尾的快照（测试/存档用）。 */
    public List<ItemStack> laneSnapshot(int lane) {
        if (lane < 0 || lane >= lanes) {
            return List.of();
        }
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack stack : rows.get(lane)) {
            out.add(stack.copy());
        }
        return out;
    }

    public void clear() {
        for (ArrayDeque<ItemStack> row : rows) {
            row.clear();
        }
    }
}
