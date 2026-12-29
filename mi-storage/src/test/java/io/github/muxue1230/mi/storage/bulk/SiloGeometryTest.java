package io.github.muxue1230.mi.storage.bulk;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SiloGeometryTest {

    @Test
    void ringOffsetsMatchPerimeterAndBounds() {
        for (int d = SiloGeometry.MIN_DIAMETER; d <= SiloGeometry.MAX_DIAMETER; d++) {
            assertEquals(4 * d - 4, SiloGeometry.ringOffsets(d).size(), "d=" + d + " 环格数");
            assertEquals(d, SiloGeometry.maxOffset(d) - SiloGeometry.minOffset(d) + 1, "d=" + d + " 外径宽度");
            Set<Long> unique = new HashSet<>();
            for (int[] cell : SiloGeometry.ringOffsets(d)) {
                int dx = cell[0];
                int dz = cell[1];
                assertTrue(dx == SiloGeometry.minOffset(d) || dx == SiloGeometry.maxOffset(d)
                        || dz == SiloGeometry.minOffset(d) || dz == SiloGeometry.maxOffset(d), "环格必须在外框上");
                unique.add(((long) dx << 32) ^ (dz & 0xffffffffL));
            }
            assertEquals(4 * d - 4, unique.size(), "环格不应重复");
        }
        assertThrows(IllegalArgumentException.class, () -> SiloGeometry.ringOffsets(3));
        assertThrows(IllegalArgumentException.class, () -> SiloGeometry.ringOffsets(11));
    }

    @Test
    void detectsOddDiameterSilo() {
        Set<BlockPos> shell = SiloGeometry.shellOffsets(5, 8);
        Optional<SiloGeometry.Shape> detected = SiloGeometry.detect(shell::contains);
        assertTrue(detected.isPresent(), "d=5 h=8 应成型");
        SiloGeometry.Shape shape = detected.get();
        assertEquals(5, shape.diameter());
        assertEquals(8, shape.height());
        assertEquals(9, shape.interiorArea(), "(5-2)² = 9");
        assertEquals(72L, shape.volumeM3(), "9 × 8 = 72 m³");
        assertEquals(72L * 4L, shape.capacityStacks(4), "每 m³ 4 堆");
        assertEquals(72L * 4L * 64L, shape.capacityItems(4), "1 堆 = 64 个");
    }

    @Test
    void detectsEvenDiameterAndTallSilo() {
        Set<BlockPos> shell = SiloGeometry.shellOffsets(6, 12);
        Optional<SiloGeometry.Shape> detected = SiloGeometry.detect(shell::contains);
        assertTrue(detected.isPresent(), "d=6 h=12 应成型");
        SiloGeometry.Shape shape = detected.get();
        assertEquals(6, shape.diameter());
        assertEquals(12, shape.height());
        assertEquals(16, shape.interiorArea(), "(6-2)² = 16");
        assertEquals(192L, shape.volumeM3(), "16 × 12 = 192 m³");
    }

    @Test
    void missingSingleShellBlockFails() {
        Set<BlockPos> shell = SiloGeometry.shellOffsets(5, 8);
        shell.remove(new BlockPos(2, 7, 2));
        assertFalse(SiloGeometry.detect(shell::contains).isPresent(), "缺一块顶层角壳不应成型");
    }

    @Test
    void tooShortOrTooSmallSiloFails() {
        Set<BlockPos> shortShell = SiloGeometry.shellOffsets(5, 7);
        assertFalse(SiloGeometry.detect(shortShell::contains).isPresent(), "高度 7 低于下限 8");

        // 3×3 外框（直径 3）不在允许范围
        Set<BlockPos> tiny = new HashSet<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) {
                    for (int y = 0; y < 8; y++) {
                        tiny.add(new BlockPos(dx, y, dz));
                    }
                }
            }
        }
        assertFalse(SiloGeometry.detect(tiny::contains).isPresent(), "直径 3 低于下限 5");
    }

    @Test
    void prefersLargerDiameterThenTallerHeight() {
        Set<BlockPos> big = SiloGeometry.shellOffsets(7, 9);
        Optional<SiloGeometry.Shape> detected = SiloGeometry.detect(big::contains);
        assertTrue(detected.isPresent());
        assertEquals(7, detected.get().diameter());
        assertEquals(9, detected.get().height());

        // 嵌套：外圈 7×9 + 内圈 5×10，应取更大的外径 7（高度 9）
        Set<BlockPos> nested = new HashSet<>(SiloGeometry.shellOffsets(7, 9));
        nested.addAll(SiloGeometry.shellOffsets(5, 10));
        Optional<SiloGeometry.Shape> nestedShape = SiloGeometry.detect(nested::contains);
        assertTrue(nestedShape.isPresent());
        assertEquals(7, nestedShape.get().diameter(), "优先更大外径");
        assertEquals(9, nestedShape.get().height());
    }

    @Test
    void nullPredicateOrEmptyWorldIsSafe() {
        assertFalse(SiloGeometry.detect(null).isPresent());
        assertFalse(SiloGeometry.detect(pos -> false).isPresent());
    }
}
