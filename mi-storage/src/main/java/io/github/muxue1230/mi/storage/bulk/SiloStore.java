package io.github.muxue1230.mi.storage.bulk;

/**
 * 料仓存量模型：单一散料 + 容量上限 + 结拱状态 + 守恒。
 *
 * <p>容量按体积换算：{@code 容量堆数 = 体积(m³) × 每 m³ 堆数}，再按
 * {@link #ITEMS_PER_STACK}（1 堆 = 64 个）折成物品个数。物品级粒度，允许零头。</p>
 *
 * <p>顶进底出、结拱期间不出料由调用方（方块实体）按方向与
 * {@link ArchState#canDischarge()} 执行；这里只保证「入库 + 出库 + 剩余」守恒。</p>
 */
public final class SiloStore {
    /** 1 堆 = 64 个物品（与 {@code Units.STANDARD_STACK} 一致）。 */
    public static final int ITEMS_PER_STACK = 64;

    private final BulkMaterial material;
    private final long capacityItems;
    private final ArchState arch = new ArchState();
    private long items;

    public SiloStore(BulkMaterial material, long capacityStacks) {
        if (material == null) {
            throw new IllegalArgumentException("material 不能为 null");
        }
        if (capacityStacks <= 0) {
            throw new IllegalArgumentException("容量堆数必须为正: " + capacityStacks);
        }
        if (capacityStacks > Long.MAX_VALUE / ITEMS_PER_STACK) {
            throw new IllegalArgumentException("容量过大: " + capacityStacks);
        }
        this.material = material;
        this.capacityItems = capacityStacks * ITEMS_PER_STACK;
    }

    public BulkMaterial material() {
        return material;
    }

    public long capacityItems() {
        return capacityItems;
    }

    public long capacityStacks() {
        return capacityItems / ITEMS_PER_STACK;
    }

    public long items() {
        return items;
    }

    /** 完整堆数（向下取整）。 */
    public long stacks() {
        return items / ITEMS_PER_STACK;
    }

    /** 体积（milli-m³），按完整堆数换算。 */
    public long volumeMilliM3() {
        return material.volumeForStacks(stacks());
    }

    public ArchState arch() {
        return arch;
    }

    public boolean jammed() {
        return arch.jammed();
    }

    /** 按物料与环境湿度更新结拱态；返回 true 表示当前堵塞。 */
    public boolean updateArch(int humidityPercent) {
        return arch.update(material, humidityPercent);
    }

    /** 振动器疏通；返回 true 表示本次真的解开了堵塞。 */
    public boolean vibrate() {
        return arch.vibrate();
    }

    /** 还能再收多少（不超过 {@code amount}）；存量因容量缩小而超出时返回 0。 */
    public long accepted(long amount) {
        if (amount <= 0) {
            return 0L;
        }
        long free = capacityItems - items;
        return free <= 0L ? 0L : Math.min(amount, free);
    }

    /** 入库并更新结拱态；返回实际入库量（容量满了只收一部分）。 */
    public long fill(long amount, int humidityPercent) {
        long accepted = accepted(amount);
        if (accepted > 0) {
            items += accepted;
        }
        updateArch(humidityPercent);
        return accepted;
    }

    /** 出料；结拱期间恒为 0 且存量不变（守恒）。 */
    public long discharge(long want) {
        if (want <= 0 || !arch.canDischarge()) {
            return 0L;
        }
        long taken = Math.min(want, items);
        items -= taken;
        return taken;
    }

    /** 存档恢复用：直接设置存量与堵塞原因（越界容量会被夹到容量上限）。 */
    public void restore(long items, ArchState.Cause cause) {
        this.items = Math.max(0L, Math.min(items, capacityItems));
        arch.restore(cause);
    }

    /**
     * 容量缩小（如大型筒仓拆掉外层外壳）后重建仓体用：保留全部存量不丢货，
     * 超出新容量的部分暂时滞留仓内，只能出料、不能继续进料，直到存量回落到容量以下。
     */
    public void restoreKeepingOverflow(long items, ArchState.Cause cause) {
        this.items = Math.max(0L, items);
        arch.restore(cause);
    }
}
