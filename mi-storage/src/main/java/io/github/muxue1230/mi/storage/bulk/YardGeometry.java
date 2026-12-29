package io.github.muxue1230.mi.storage.bulk;

import net.minecraft.core.BlockPos;

/**
 * 散料堆场几何：两根标桩（对角）圈出的水平矩形。
 *
 * <p>两根标桩必须在同一高度；圈地包含角格，每格 1 m³，容量 = 格数 × 每 m³ 堆数
 * （默认 1 m³ = 4 堆）。单边上限 {@link #MAX_SIDE} 格（64×64 = 4096 m³）。</p>
 */
public record YardGeometry(int y, int minX, int minZ, int maxX, int maxZ) {
    /** 单边最大格数。 */
    public static final int MAX_SIDE = 64;

    public YardGeometry {
        if (maxX < minX || maxZ < minZ) {
            throw new IllegalArgumentException("max 必须不小于 min");
        }
        if (maxX - minX + 1 > MAX_SIDE || maxZ - minZ + 1 > MAX_SIDE) {
            throw new IllegalArgumentException("堆场单边不能超过 " + MAX_SIDE + " 格");
        }
    }

    /** 两根对角标桩圈出的矩形；不同高度抛出 {@link IllegalArgumentException}。 */
    public static YardGeometry between(BlockPos a, BlockPos b) {
        if (a == null || b == null) {
            throw new IllegalArgumentException("标桩位置不能为 null");
        }
        if (a.getY() != b.getY()) {
            throw new IllegalArgumentException("两根标桩必须在同一高度");
        }
        return new YardGeometry(a.getY(),
                Math.min(a.getX(), b.getX()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()), Math.max(a.getZ(), b.getZ()));
    }

    /** 未配对的单根标桩：按 1×1 格（1 m³）计。 */
    public static YardGeometry single(BlockPos pos) {
        return new YardGeometry(pos.getY(), pos.getX(), pos.getZ(), pos.getX(), pos.getZ());
    }

    public int width() {
        return maxX - minX + 1;
    }

    public int depth() {
        return maxZ - minZ + 1;
    }

    /** 格数 = 体积（m³），每格按 1 m³ 计。 */
    public long cells() {
        return (long) width() * depth();
    }

    public long volumeCubicMeters() {
        return cells();
    }

    /** 容量堆数 = 体积 × 每 m³ 堆数。 */
    public long capacityStacks(BulkMaterial material) {
        if (material == null) {
            throw new IllegalArgumentException("material 不能为 null");
        }
        return material.stacksForVolume(cells() * BulkMaterial.MILLI_PER_M3);
    }

    /** 该坐标是否落在圈地内（要求同一高度）。 */
    public boolean contains(BlockPos pos) {
        return pos.getY() == y
                && pos.getX() >= minX && pos.getX() <= maxX
                && pos.getZ() >= minZ && pos.getZ() <= maxZ;
    }
}
