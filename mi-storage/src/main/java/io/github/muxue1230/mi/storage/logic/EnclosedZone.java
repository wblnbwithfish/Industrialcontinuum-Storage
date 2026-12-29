package io.github.muxue1230.mi.storage.logic;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * 围护封闭空间（冷库 / 危险品库，S3）的纯逻辑：从控制器格出发洪水填充，
 * 成型时最多扫描 {@link #MAX_INTERIOR_CELLS}（16384）格，之后只在围护方块变化时重算。
 *
 * <p>围护方块（{@code isShell}）不算内部；其余格子都视为可通行内部（可放货架/箱子/设备）。
 * 若填充越界（邻格未加载/超出世界）或超过格数上限，视为未封闭/过大，返回 {@code null}。
 * 内部格数少于 {@link #MIN_INTERIOR_CELLS} 也视为不成型。</p>
 */
public final class EnclosedZone {
    public static final int MAX_INTERIOR_CELLS = 16384;
    public static final int MIN_INTERIOR_CELLS = 8;

    public interface View {
        /** 该格是否为围护方块。 */
        boolean isShell(int x, int y, int z);

        /** 该格所在区块是否已加载（未加载按越界处理 → 不成型）。 */
        boolean isLoaded(int x, int y, int z);
    }

    /**
     * 洪水填充结果：内部格数、包围盒与逐格成员（用于 {@link #contains} 精确判定）。
     *
     * <p>{@code interior} 为打包后的内部格坐标集合。只按包围盒判定会把凹形库房或内部隔墙
     * 也当成房间内部（Core {@code RoomApi.roomsAt/property} 依赖 {@code Room.contains}），
     * 因此成员判定必须查集合。</p>
     */
    public record Result(int cells, int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                         Set<Long> interior) {
        public Result {
            interior = interior == null ? Set.of() : Set.copyOf(interior);
        }

        public int volumeM3() {
            return cells;
        }

        /** 该坐标是否确实属于本房间的内部格（不是仅落在包围盒内）。 */
        public boolean contains(int x, int y, int z) {
            if (x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ) {
                return false;
            }
            return interior.contains(pack(x, y, z));
        }
    }

    /**
     * 填充结果 + 是否因区块未加载而提前中止。
     * {@code unloaded=true} 只表示本次没扫完（区块加载后重试即可），不代表围护真的破了。
     */
    public record Outcome(Result result, boolean unloaded) {
        public boolean formed() {
            return result != null;
        }
    }

    private static final int[][] DIRS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    private EnclosedZone() {}

    /** 从起点洪水填充；未封闭、过大或过小返回 {@code null}。 */
    public static Result flood(int startX, int startY, int startZ, View view) {
        return floodDetailed(startX, startY, startZ, view).result();
    }

    /** 与 {@link #flood} 同口径，但额外告知失败是否只是「区块还没加载」（调用方应稍后重试）。 */
    public static Outcome floodDetailed(int startX, int startY, int startZ, View view) {
        if (view == null) {
            return new Outcome(null, false);
        }
        if (!view.isLoaded(startX, startY, startZ)) {
            return new Outcome(null, true);
        }
        if (view.isShell(startX, startY, startZ)) {
            return new Outcome(null, false);
        }
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        long startKey = pack(startX, startY, startZ);
        visited.add(startKey);
        queue.add(new int[]{startX, startY, startZ});
        int cells = 0;
        int minX = startX;
        int minY = startY;
        int minZ = startZ;
        int maxX = startX;
        int maxY = startY;
        int maxZ = startZ;
        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            cells++;
            if (cells > MAX_INTERIOR_CELLS) {
                return new Outcome(null, false);
            }
            int x = cur[0];
            int y = cur[1];
            int z = cur[2];
            if (x < minX) minX = x;
            if (y < minY) minY = y;
            if (z < minZ) minZ = z;
            if (x > maxX) maxX = x;
            if (y > maxY) maxY = y;
            if (z > maxZ) maxZ = z;
            for (int[] d : DIRS) {
                int nx = x + d[0];
                int ny = y + d[1];
                int nz = z + d[2];
                if (!view.isLoaded(nx, ny, nz)) {
                    return new Outcome(null, true);
                }
                if (view.isShell(nx, ny, nz)) {
                    continue;
                }
                long key = pack(nx, ny, nz);
                if (visited.add(key)) {
                    queue.add(new int[]{nx, ny, nz});
                }
            }
        }
        if (cells < MIN_INTERIOR_CELLS) {
            return new Outcome(null, false);
        }
        return new Outcome(new Result(cells, minX, minY, minZ, maxX, maxY, maxZ, visited), false);
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }
}
