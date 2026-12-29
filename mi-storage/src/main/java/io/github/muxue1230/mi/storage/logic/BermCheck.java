package io.github.muxue1230.mi.storage.logic;

import net.minecraft.core.BlockPos;

import java.util.function.Predicate;

/**
 * 防火堤围护校验（S2a 罐区规则：仅成型 / 变动时校验，不做每 tick 扫描）。
 *
 * <p>以储罐为中心，逐圈（切比雪夫半径 1..{@link #MAX_RADIUS}）检查矩形堤环：
 * 先看储罐同层（y），再看下一层（y-1，堤通常砌在地面上）。
 * 某一圈四个边（含四角）全部是防火堤方块即判定围护有效，返回该圈半径。</p>
 */
public final class BermCheck {
    /** 最大校验半径（对应最大 17×17 的矩形堤环）。 */
    public static final int MAX_RADIUS = 8;

    /** 校验结果：{@code valid} 是否成环；{@code radius} 命中的圈半径（无效时最接近的一圈）；{@code missing} 该圈缺口数。 */
    public record Enclosure(boolean valid, int radius, int missing) {
        public static final Enclosure NONE = new Enclosure(false, 0, 0);
    }

    private BermCheck() {}

    public static Enclosure check(BlockPos center, Predicate<BlockPos> isBerm) {
        return check(center, MAX_RADIUS, isBerm);
    }

    public static Enclosure check(BlockPos center, int maxRadius, Predicate<BlockPos> isBerm) {
        if (center == null || isBerm == null) {
            return Enclosure.NONE;
        }
        int limit = Math.max(1, Math.min(MAX_RADIUS, maxRadius));
        int bestMissing = Integer.MAX_VALUE;
        int bestRadius = 0;
        for (int dy = 0; dy >= -1; dy--) {
            for (int r = 1; r <= limit; r++) {
                int missing = missingOnRing(center, dy, r, isBerm);
                if (missing == 0) {
                    return new Enclosure(true, r, 0);
                }
                if (missing < bestMissing) {
                    bestMissing = missing;
                    bestRadius = r;
                }
            }
        }
        return new Enclosure(false, bestRadius, bestMissing == Integer.MAX_VALUE ? 0 : bestMissing);
    }

    private static int missingOnRing(BlockPos center, int dy, int r, Predicate<BlockPos> isBerm) {
        int y = center.getY() + dy;
        int missing = 0;
        for (int dx = -r; dx <= r; dx++) {
            if (!isBerm.test(new BlockPos(center.getX() + dx, y, center.getZ() - r))) {
                missing++;
            }
            if (!isBerm.test(new BlockPos(center.getX() + dx, y, center.getZ() + r))) {
                missing++;
            }
        }
        for (int dz = -r + 1; dz <= r - 1; dz++) {
            if (!isBerm.test(new BlockPos(center.getX() - r, y, center.getZ() + dz))) {
                missing++;
            }
            if (!isBerm.test(new BlockPos(center.getX() + r, y, center.getZ() + dz))) {
                missing++;
            }
        }
        return missing;
    }
}
