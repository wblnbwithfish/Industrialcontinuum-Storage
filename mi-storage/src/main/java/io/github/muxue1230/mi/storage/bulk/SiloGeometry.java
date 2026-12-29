package io.github.muxue1230.mi.storage.bulk;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 大型筒仓（S2a）的几何与容量规则。
 *
 * <p>筒仓由控制器（底面中心）与 {@code silo_shell} 外壳方块围成圆柱形：
 * 外径 {@code diameter} 5–9 格、外壳层数 {@code height} 8–24 层；每层是
 * {@code diameter × diameter} 方框的边界环（四角保留），内部净截面
 * {@code (diameter-2)²} 格，容积 = 净截面 × 高度（m³），容量 = 容积 × 每 m³ 堆数 × 64。</p>
 *
 * <p>偶数直径时控制器位于中心偏 (-x,-z) 的一格：范围 {@code minOffset..maxOffset}。</p>
 *
 * <p>只在成型 / 成员变动时调用 {@link #detect}，不做每 tick 扫描。</p>
 */
public final class SiloGeometry {
    public static final int MIN_DIAMETER = 5;
    public static final int MAX_DIAMETER = 9;
    public static final int MIN_HEIGHT = 8;
    public static final int MAX_HEIGHT = 24;

    /** 检测出的筒仓形状；{@code volumeM3 = interiorArea × height}。 */
    public record Shape(int diameter, int height, int interiorArea, long volumeM3) {
        public long capacityStacks(int stacksPerM3) {
            return volumeM3 * Math.max(0, stacksPerM3);
        }

        public long capacityItems(int stacksPerM3) {
            return capacityStacks(stacksPerM3) * SiloStore.ITEMS_PER_STACK;
        }
    }

    private SiloGeometry() {}

    /** 该外径下相对控制器的最小水平偏移（奇数直径对称，偶数直径偏 -x/-z）。 */
    public static int minOffset(int diameter) {
        return -((diameter - 1) / 2);
    }

    public static int maxOffset(int diameter) {
        return minOffset(diameter) + diameter - 1;
    }

    /** 给定外径的单层外壳环偏移（相对控制器 dx/dz，不含 dy）。 */
    public static List<int[]> ringOffsets(int diameter) {
        if (diameter < MIN_DIAMETER || diameter > MAX_DIAMETER) {
            throw new IllegalArgumentException("筒仓直径超出范围: " + diameter);
        }
        int min = minOffset(diameter);
        int max = maxOffset(diameter);
        List<int[]> cells = new ArrayList<>(4 * diameter - 4);
        for (int dx = min; dx <= max; dx++) {
            cells.add(new int[] {dx, min});
            cells.add(new int[] {dx, max});
        }
        for (int dz = min + 1; dz <= max - 1; dz++) {
            cells.add(new int[] {min, dz});
            cells.add(new int[] {max, dz});
        }
        return List.copyOf(cells);
    }

    /**
     * 以控制器为原点扫描外壳：优先匹配更大的外径、再匹配更高的层数；
     * 所有层的外壳环都必须是 {@code isShell} 才成型。
     */
    public static Optional<Shape> detect(Predicate<BlockPos> isShell) {
        if (isShell == null) {
            return Optional.empty();
        }
        for (int diameter = MAX_DIAMETER; diameter >= MIN_DIAMETER; diameter--) {
            List<int[]> ring = ringOffsets(diameter);
            for (int height = MAX_HEIGHT; height >= MIN_HEIGHT; height--) {
                if (ringComplete(ring, height, isShell)) {
                    int interior = (diameter - 2) * (diameter - 2);
                    return Optional.of(new Shape(diameter, height, interior, (long) interior * height));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean ringComplete(List<int[]> ring, int height, Predicate<BlockPos> isShell) {
        for (int y = 0; y < height; y++) {
            for (int[] cell : ring) {
                if (!isShell.test(new BlockPos(cell[0], y, cell[1]))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** 测试辅助：生成某形状的完整外壳偏移集合（含 dy）。 */
    static Set<BlockPos> shellOffsets(int diameter, int height) {
        Set<BlockPos> cells = new HashSet<>();
        for (int[] cell : ringOffsets(diameter)) {
            for (int y = 0; y < height; y++) {
                cells.add(new BlockPos(cell[0], y, cell[1]));
            }
        }
        return cells;
    }
}
