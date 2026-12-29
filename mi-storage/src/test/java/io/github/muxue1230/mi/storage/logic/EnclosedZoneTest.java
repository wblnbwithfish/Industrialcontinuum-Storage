package io.github.muxue1230.mi.storage.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnclosedZoneTest {
    /** 密封盒：内部 3×3×3，外壳为 5×5×5 的边界；可选在 (10,8,8) 开洞。 */
    private static EnclosedZone.View boxView(boolean hole, boolean loaded) {
        return new EnclosedZone.View() {
            @Override
            public boolean isShell(int x, int y, int z) {
                if (x < 6 || x > 10 || y < 6 || y > 10 || z < 6 || z > 10) {
                    return false;
                }
                if (hole && x == 10 && y == 8 && z == 8) {
                    return false;
                }
                return x == 6 || x == 10 || y == 6 || y == 10 || z == 6 || z == 10;
            }

            @Override
            public boolean isLoaded(int x, int y, int z) {
                if (!loaded) {
                    return x >= 6 && x <= 10 && y >= 6 && y <= 10 && z >= 6 && z <= 10;
                }
                // 封闭盒外按未加载处理，避免 BFS 无限扩散
                return x >= 5 && x <= 11 && y >= 5 && y <= 11 && z >= 5 && z <= 11;
            }
        };
    }

    @Test
    void sealedBoxFloodsInteriorCellsAndBounds() {
        EnclosedZone.Result result = EnclosedZone.flood(8, 8, 8, boxView(false, false));
        assertNotNull(result, "密封 5×5×5 外壳内部 3×3×3 应成型");
        assertEquals(27, result.cells(), "内部 27 格");
        assertEquals(27, result.volumeM3());
        assertEquals(7, result.minX());
        assertEquals(7, result.minY());
        assertEquals(7, result.minZ());
        assertEquals(9, result.maxX());
        assertEquals(9, result.maxY());
        assertEquals(9, result.maxZ());
        assertTrue(result.contains(8, 8, 8), "中心内部格命中");
        assertTrue(result.contains(7, 7, 7), "角落内部格命中");
        assertFalse(result.contains(6, 8, 8), "围护格不在内部");
        assertFalse(result.contains(10, 8, 8), "包围盒外不命中");
    }

    @Test
    void interiorObstacleExcludedFromContains() {
        // 5×5×5 外壳 + 内部 (8,8,8) 一根围护隔墙：内部 26 格，包围盒仍 7..9
        EnclosedZone.View view = new EnclosedZone.View() {
            @Override
            public boolean isShell(int x, int y, int z) {
                if (x == 8 && y == 8 && z == 8) {
                    return true;
                }
                if (x < 6 || x > 10 || y < 6 || y > 10 || z < 6 || z > 10) {
                    return false;
                }
                return x == 6 || x == 10 || y == 6 || y == 10 || z == 6 || z == 10;
            }

            @Override
            public boolean isLoaded(int x, int y, int z) {
                return x >= 5 && x <= 11 && y >= 5 && y <= 11 && z >= 5 && z <= 11;
            }
        };
        EnclosedZone.Result result = EnclosedZone.flood(7, 8, 8, view);
        assertNotNull(result, "带内部围护柱的封闭空间仍成型");
        assertEquals(26, result.cells(), "内部 27 - 1 = 26 格");
        assertEquals(7, result.minX());
        assertEquals(9, result.maxX());
        assertTrue(result.contains(7, 8, 8), "实际内部格应命中");
        assertFalse(result.contains(8, 8, 8), "包围盒内的围护隔墙不应被当成内部");
    }

    @Test
    void holeLeaksAndFails() {
        assertNull(EnclosedZone.flood(8, 8, 8, boxView(true, true)), "开洞漏气 → 不成型");
    }

    @Test
    void startOnShellOrUnloadedFails() {
        EnclosedZone.View view = boxView(false, false);
        assertNull(EnclosedZone.flood(6, 8, 8, view), "起点在围护上不成型");
        assertNull(EnclosedZone.flood(8, 8, 8, new EnclosedZone.View() {
            @Override
            public boolean isShell(int x, int y, int z) {
                return false;
            }

            @Override
            public boolean isLoaded(int x, int y, int z) {
                return false;
            }
        }), "起点未加载不成型");
        assertNull(EnclosedZone.flood(8, 8, 8, null), "null 视图安全返回 null");
    }

    @Test
    void floodDetailedDistinguishesUnloadedChunksFromBrokenShell() {
        EnclosedZone.Outcome unloaded = EnclosedZone.floodDetailed(8, 8, 8, new EnclosedZone.View() {
            @Override
            public boolean isShell(int x, int y, int z) {
                if (x < 6 || x > 10 || y < 6 || y > 10 || z < 6 || z > 10) {
                    return false;
                }
                return x == 6 || x == 10 || y == 6 || y == 10 || z == 6 || z == 10;
            }

            @Override
            public boolean isLoaded(int x, int y, int z) {
                // x=10 那一面（外壳所在区块）未加载
                return x >= 6 && x <= 9 && y >= 6 && y <= 10 && z >= 6 && z <= 10;
            }
        });
        assertNull(unloaded.result(), "邻接区块未加载时本次不判定成型");
        assertTrue(unloaded.unloaded(), "应标记为区块未加载（可重试）");

        EnclosedZone.Outcome leak = EnclosedZone.floodDetailed(8, 8, 8, new EnclosedZone.View() {
            @Override
            public boolean isShell(int x, int y, int z) {
                if (x < 6 || x > 10 || y < 6 || y > 10 || z < 6 || z > 10) {
                    return false;
                }
                if (x == 10 && y == 8 && z == 8) {
                    return false;
                }
                return x == 6 || x == 10 || y == 6 || y == 10 || z == 6 || z == 10;
            }

            @Override
            public boolean isLoaded(int x, int y, int z) {
                return true;
            }
        });
        assertNull(leak.result(), "开洞漏气不成型");
        assertFalse(leak.unloaded(), "开洞是确定失败，不是区块未加载");
    }

    @Test
    void tooSmallOrTooLargeFails() {
        // 1×1×1 内部（外壳 3×3×3）少于下限 8 格
        EnclosedZone.View tiny = new EnclosedZone.View() {
            @Override
            public boolean isShell(int x, int y, int z) {
                return (x == 0 || x == 2 || y == 0 || y == 2 || z == 0 || z == 2)
                        && x >= 0 && x <= 2 && y >= 0 && y <= 2 && z >= 0 && z <= 2;
            }

            @Override
            public boolean isLoaded(int x, int y, int z) {
                return x >= -1 && x <= 3 && y >= -1 && y <= 3 && z >= -1 && z <= 3;
            }
        };
        assertNull(EnclosedZone.flood(1, 1, 1, tiny), "内部 1 格小于下限不成型");

        // 无限大开放空间：超过 16384 格上限后失败
        EnclosedZone.View open = new EnclosedZone.View() {
            @Override
            public boolean isShell(int x, int y, int z) {
                return false;
            }

            @Override
            public boolean isLoaded(int x, int y, int z) {
                return true;
            }
        };
        assertNull(EnclosedZone.flood(0, 0, 0, open), "开放空间超过上限不成型");
        assertTrue(EnclosedZone.MAX_INTERIOR_CELLS == 16384, "上限 16384 格");
    }
}
