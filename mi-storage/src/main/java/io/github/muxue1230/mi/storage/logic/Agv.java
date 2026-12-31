package io.github.muxue1230.mi.storage.logic;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * AGV（S3）的纯逻辑：地面网格路线移动（每 tick 1 格）+ 单堆载货（64 件）。
 *
 * <ul>
 *   <li><b>路线</b>：有序航点 {@code (x,z)} 列表，相邻航点必须同 x 或同 z（轴向直线段），
 *       首航点也必须与当前位置同行或同列；空路线/斜向段拒绝；</li>
 *   <li><b>移动</b>：每 {@link #tick()} 沿当前目标航点走 1 格；到达后切下一航点，
 *       走完最后一个航点回到 {@code IDLE} 并清空路线；</li>
 *   <li><b>载货</b>：仅 {@code IDLE}（停稳）时可装卸；单堆单物品、容量 {@link #CARGO_CAPACITY}；
 *       行驶中装卸返回原堆/空；</li>
 *   <li><b>存读档</b>：保留位置、路线/进度与载货（需注册表访问物品栈）。</li>
 * </ul>
 */
public final class Agv {
    public static final int CARGO_CAPACITY = 64;

    public enum Status {
        IDLE,
        MOVING
    }

    private int x;
    private int z;
    private Status status = Status.IDLE;
    private final List<int[]> route = new ArrayList<>();
    private int routeIndex;
    private int stepsRemaining;
    private ItemStack cargo = ItemStack.EMPTY;

    public Agv(int x, int z) {
        this.x = x;
        this.z = z;
    }

    public int x() {
        return x;
    }

    public int z() {
        return z;
    }

    public Status status() {
        return status;
    }

    public boolean moving() {
        return status == Status.MOVING;
    }

    public int routeSize() {
        return route.size();
    }

    public int routeIndex() {
        return routeIndex;
    }

    public int stepsRemaining() {
        return stepsRemaining;
    }

    public ItemStack cargo() {
        return cargo.isEmpty() ? ItemStack.EMPTY : cargo.copy();
    }

    public boolean cargoEmpty() {
        return cargo.isEmpty();
    }

    /** 仅供初始化/读档定位：重置位置并清空路线与步数（载货保留）。 */
    public void setPosition(int x, int z) {
        this.x = x;
        this.z = z;
        this.status = Status.IDLE;
        this.route.clear();
        this.routeIndex = 0;
        this.stepsRemaining = 0;
    }

    /** 下达路线任务：校验航点后开始移动（可覆盖旧路线）。 */
    public void assignRoute(List<int[]> waypoints) {
        if (waypoints == null || waypoints.isEmpty()) {
            throw new IllegalArgumentException("路线不能为空");
        }
        for (int i = 0; i < waypoints.size(); i++) {
            int[] wp = waypoints.get(i);
            if (wp == null || wp.length < 2) {
                throw new IllegalArgumentException("航点格式非法: index " + i);
            }
        }
        int[] first = waypoints.get(0);
        if (first[0] != x && first[1] != z) {
            throw new IllegalArgumentException("首航点必须与当前位置同行或同列: (" + x + "," + z + ") -> ("
                    + first[0] + "," + first[1] + ")");
        }
        for (int i = 1; i < waypoints.size(); i++) {
            int[] prev = waypoints.get(i - 1);
            int[] cur = waypoints.get(i);
            if (prev[0] != cur[0] && prev[1] != cur[1]) {
                throw new IllegalArgumentException("相邻航点必须同 x 或同 z（斜向段非法）: ("
                        + prev[0] + "," + prev[1] + ") -> (" + cur[0] + "," + cur[1] + ")");
            }
        }
        route.clear();
        for (int[] wp : waypoints) {
            route.add(new int[]{wp[0], wp[1]});
        }
        routeIndex = 0;
        stepsRemaining = distanceTo(route.get(0));
        status = Status.MOVING;
        advanceIfArrived();
    }

    private int distanceTo(int[] target) {
        return Math.abs(target[0] - x) + Math.abs(target[1] - z);
    }

    private void advanceIfArrived() {
        while (stepsRemaining == 0) {
            if (routeIndex + 1 < route.size()) {
                routeIndex++;
                stepsRemaining = distanceTo(route.get(routeIndex));
            } else {
                status = Status.IDLE;
                route.clear();
                routeIndex = 0;
                stepsRemaining = 0;
                return;
            }
        }
    }

    /** 推进一 tick：行驶中沿目标航点走 1 格；返回是否发生移动。 */
    public boolean tick() {
        if (status != Status.MOVING) {
            return false;
        }
        int[] target = route.get(routeIndex);
        if (x != target[0]) {
            x += Integer.signum(target[0] - x);
        } else if (z != target[1]) {
            z += Integer.signum(target[1] - z);
        }
        stepsRemaining = distanceTo(target);
        if (stepsRemaining == 0) {
            advanceIfArrived();
        }
        return true;
    }

    /** 单堆载货上限：受 AGV 容量与物品自身堆叠上限共同约束（末影珍珠等只按 16 计）。 */
    private static int cargoCapacity(ItemStack stack) {
        return Math.min(CARGO_CAPACITY, Math.max(1, stack.getMaxStackSize()));
    }

    /** 装货：仅停稳时；单堆单物品、容量 64（不超过物品堆叠上限）；返回剩余堆。 */
    public ItemStack load(ItemStack stack, boolean simulate) {
        if (stack == null || stack.isEmpty() || moving()) {
            return stack == null ? ItemStack.EMPTY : stack;
        }
        if (!cargo.isEmpty() && !ItemStack.isSameItemSameComponents(cargo, stack)) {
            return stack;
        }
        int room = cargoCapacity(stack) - (cargo.isEmpty() ? 0 : cargo.getCount());
        int put = Math.min(room, stack.getCount());
        if (put <= 0) {
            return stack;
        }
        if (!simulate) {
            cargo = cargo.isEmpty() ? stack.copyWithCount(put) : cargo.copyWithCount(cargo.getCount() + put);
        }
        int remaining = stack.getCount() - put;
        return remaining <= 0 ? ItemStack.EMPTY : stack.copyWithCount(remaining);
    }

    /** 卸货：仅停稳时；取至多 {@code maxCount}；模拟不改载货。 */
    public ItemStack unload(int maxCount, boolean simulate) {
        if (moving() || cargo.isEmpty() || maxCount <= 0) {
            return ItemStack.EMPTY;
        }
        int take = Math.min(maxCount, cargo.getCount());
        ItemStack out = cargo.copyWithCount(take);
        if (!simulate) {
            if (take >= cargo.getCount()) {
                cargo = ItemStack.EMPTY;
            } else {
                cargo = cargo.copyWithCount(cargo.getCount() - take);
            }
        }
        return out;
    }

    /** 拆除/破坏掉落专用：无论是否行驶中都取出并清空全部载货（保证守恒）。 */
    public ItemStack drainCargoForDrop() {
        if (cargo.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack out = cargo.copy();
        cargo = ItemStack.EMPTY;
        return out;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("x", x);
        tag.putInt("z", z);
        tag.putInt("route_index", routeIndex);
        tag.putInt("steps", stepsRemaining);
        if (!route.isEmpty()) {
            int[] flat = new int[route.size() * 2];
            for (int i = 0; i < route.size(); i++) {
                flat[i * 2] = route.get(i)[0];
                flat[i * 2 + 1] = route.get(i)[1];
            }
            tag.put("route", new IntArrayTag(flat));
        }
        if (!cargo.isEmpty()) {
            tag.put("cargo", cargo.save(registries));
        }
        return tag;
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag == null) {
            return;
        }
        x = tag.getInt("x");
        z = tag.getInt("z");
        route.clear();
        routeIndex = 0;
        stepsRemaining = 0;
        status = Status.IDLE;
        if (tag.contains("route")) {
            int[] flat = tag.getIntArray("route");
            for (int i = 0; i + 1 < flat.length; i += 2) {
                route.add(new int[]{flat[i], flat[i + 1]});
            }
        }
        if (!route.isEmpty()) {
            routeIndex = Math.max(0, Math.min(route.size() - 1, tag.getInt("route_index")));
            stepsRemaining = Math.max(0, tag.getInt("steps"));
            if (stepsRemaining > 0) {
                status = Status.MOVING;
            } else {
                advanceIfArrived();
            }
        }
        if (tag.contains("cargo")) {
            ItemStack loaded = ItemStack.parseOptional(registries, tag.getCompound("cargo"));
            cargo = loaded == null || loaded.isEmpty()
                    ? ItemStack.EMPTY
                    : loaded.copyWithCount(Math.min(cargoCapacity(loaded), loaded.getCount()));
        } else {
            cargo = ItemStack.EMPTY;
        }
    }
}
