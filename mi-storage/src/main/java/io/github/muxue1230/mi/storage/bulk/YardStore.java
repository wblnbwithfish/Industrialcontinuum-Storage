package io.github.muxue1230.mi.storage.bulk;

/**
 * 散料堆场存量模型：单一散料 + 面积相关容量 + 雨淋受潮。
 *
 * <p>与 {@link SiloStore} 的区别：</p>
 * <ul>
 *   <li>容量不固定：由圈地面积（m³）动态换算，各操作传入；圈地扩大/缩小立即生效，
 *       已超容量的存量不会被裁掉（只是暂时不再收料）；</li>
 *   <li>只考虑湿度结块（{@link ArchState#updateMoisture}），不做细粉结拱；</li>
 *   <li>雨淋湿度由配置开启（默认 0 = 关）：开启后露天的湿度敏感散料受潮结块、无法出料，
 *       遮雨或停雨后自动晾干恢复。</li>
 * </ul>
 */
public final class YardStore {
    /** 1 堆 = 64 个物品（与 {@code SiloStore.ITEMS_PER_STACK} 一致）。 */
    public static final int ITEMS_PER_STACK = 64;

    private final BulkMaterial material;
    private final ArchState arch = new ArchState();
    private long items;

    public YardStore(BulkMaterial material) {
        if (material == null) {
            throw new IllegalArgumentException("material 不能为 null");
        }
        this.material = material;
    }

    /** 某散料在给定面积（m³）下的容量（个）。 */
    public static long capacityItems(BulkMaterial material, long areaCubicMeters) {
        if (material == null) {
            throw new IllegalArgumentException("material 不能为 null");
        }
        if (areaCubicMeters <= 0) {
            return 0L;
        }
        long stacks = material.stacksForVolume(areaCubicMeters * BulkMaterial.MILLI_PER_M3);
        return stacks * ITEMS_PER_STACK;
    }

    public BulkMaterial material() {
        return material;
    }

    public long items() {
        return items;
    }

    /** 完整堆数（向下取整）。 */
    public long stacks() {
        return items / ITEMS_PER_STACK;
    }

    public ArchState arch() {
        return arch;
    }

    public boolean jammed() {
        return arch.jammed();
    }

    public ArchState.Cause cause() {
        return arch.cause();
    }

    /** 还能再收多少（不超过 {@code amount}）；面积缩到低于存量时不收（返回 0）。 */
    public long accepted(long amount, long areaCubicMeters) {
        if (amount <= 0) {
            return 0L;
        }
        long free = capacityItems(material, areaCubicMeters) - items;
        if (free <= 0) {
            return 0L;
        }
        return Math.min(amount, free);
    }

    /** 按当前湿度更新受潮结块状态；返回 true 表示当前堵塞。 */
    public boolean updateMoisture(int humidityPercent) {
        return arch.updateMoisture(material, humidityPercent);
    }

    /** 入库并按湿度更新受潮态；返回实际入库量（容量满了只收一部分）。 */
    public long fill(long amount, long areaCubicMeters, int humidityPercent) {
        long accepted = accepted(amount, areaCubicMeters);
        if (accepted > 0) {
            items += accepted;
        }
        updateMoisture(humidityPercent);
        return accepted;
    }

    /** 出料；受潮结块期间恒为 0 且存量不变（守恒）。 */
    public long discharge(long want) {
        if (want <= 0 || !arch.canDischarge()) {
            return 0L;
        }
        long taken = Math.min(want, items);
        items -= taken;
        return taken;
    }

    /** 存档恢复用：直接设置存量与堵塞原因（存量不按面积裁剪，面积在操作时再校验）。 */
    public void restore(long items, ArchState.Cause cause) {
        this.items = Math.max(0L, items);
        arch.restore(cause);
    }
}
