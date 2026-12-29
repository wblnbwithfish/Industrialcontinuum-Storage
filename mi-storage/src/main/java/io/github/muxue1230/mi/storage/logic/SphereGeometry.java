package io.github.muxue1230.mi.storage.logic;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * 球罐（S3）的几何：外径 9–15 的球形外壳，控制器位于球心。
 *
 * <p>对给定外径 {@code d}，半径 {@code R = (d-1)/2}（d=9 → R=4，d=15 → R=7）。</p>
 * <ul>
 *   <li><b>外壳格</b>：偏移 {@code (dx,dy,dz) ∈ [-R,R]³} 中满足
 *       {@code (R-1)² < dx²+dy²+dz² ≤ R²} 的格子（单层球壳）；</li>
 *   <li><b>净容积</b>：满足 {@code dx²+dy²+dz² ≤ (R-1)²} 的格子数（1 格 = 1 m³）。</li>
 * </ul>
 *
 * <p>{@link #detect} 由大到小尝试外径，返回第一套完整球壳；缺任一外壳格即不成型。</p>
 */
public final class SphereGeometry {
    public static final int MIN_DIAMETER = 9;
    public static final int MAX_DIAMETER = 15;

    public record Shape(int diameter, int radius, int interiorVolumeM3) {
        public long capacityMb() {
            return (long) interiorVolumeM3 * 1000L;
        }
    }

    private SphereGeometry() {}

    public static int radiusOf(int diameter) {
        if (diameter < MIN_DIAMETER || diameter > MAX_DIAMETER || diameter % 2 == 0) {
            throw new IllegalArgumentException("球罐外径必须为 " + MIN_DIAMETER + ".." + MAX_DIAMETER
                    + " 内的奇数: " + diameter);
        }
        return (diameter - 1) / 2;
    }

    public static List<int[]> shellOffsets(int diameter) {
        int r = radiusOf(diameter);
        int outer = r * r;
        int inner = (r - 1) * (r - 1);
        List<int[]> out = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    int distSq = dx * dx + dy * dy + dz * dz;
                    if (distSq > inner && distSq <= outer) {
                        out.add(new int[]{dx, dy, dz});
                    }
                }
            }
        }
        return out;
    }

    public static int interiorVolumeM3(int diameter) {
        int r = radiusOf(diameter);
        int inner = (r - 1) * (r - 1);
        int count = 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz <= inner) {
                        count++;
                    }
                }
            }
        }
        return count;
    }

    /** 由球心扫描外壳方块；优先匹配更大外径。 */
    public static Shape detect(Predicate<BlockPos> isShell) {
        if (isShell == null) {
            return null;
        }
        BlockPos origin = BlockPos.ZERO;
        for (int d = MAX_DIAMETER; d >= MIN_DIAMETER; d -= 2) {
            boolean complete = true;
            for (int[] offset : shellOffsets(d)) {
                if (!isShell.test(origin.offset(offset[0], offset[1], offset[2]))) {
                    complete = false;
                    break;
                }
            }
            if (complete) {
                return new Shape(d, radiusOf(d), interiorVolumeM3(d));
            }
        }
        return null;
    }
}
