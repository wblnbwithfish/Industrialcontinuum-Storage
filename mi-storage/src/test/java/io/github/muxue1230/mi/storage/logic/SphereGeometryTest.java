package io.github.muxue1230.mi.storage.logic;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SphereGeometryTest {
    private static Set<BlockPos> toSet(int diameter) {
        Set<BlockPos> set = new HashSet<>();
        for (int[] o : SphereGeometry.shellOffsets(diameter)) {
            set.add(new BlockPos(o[0], o[1], o[2]));
        }
        return set;
    }

    @Test
    void shellOffsetsHaveExpectedCountsAndBounds() {
        assertEquals(134, SphereGeometry.shellOffsets(9).size(), "d=9 外壳 134 格");
        assertEquals(258, SphereGeometry.shellOffsets(11).size(), "d=11 外壳 258 格");
        assertEquals(410, SphereGeometry.shellOffsets(13).size(), "d=13 外壳 410 格");
        assertEquals(494, SphereGeometry.shellOffsets(15).size(), "d=15 外壳 494 格");

        for (int d = SphereGeometry.MIN_DIAMETER; d <= SphereGeometry.MAX_DIAMETER; d += 2) {
            int r = SphereGeometry.radiusOf(d);
            Set<BlockPos> set = toSet(d);
            assertEquals(SphereGeometry.shellOffsets(d).size(), set.size(), "外壳格无重复");
            for (BlockPos p : set) {
                assertTrue(Math.abs(p.getX()) <= r && Math.abs(p.getY()) <= r && Math.abs(p.getZ()) <= r,
                        "外壳格在 [-R,R] 内");
                int distSq = p.getX() * p.getX() + p.getY() * p.getY() + p.getZ() * p.getZ();
                assertTrue(distSq > (r - 1) * (r - 1) && distSq <= r * r, "外壳格在单层球壳内");
            }
            // 轴向端点必在外壳上
            assertTrue(set.contains(new BlockPos(r, 0, 0)));
            assertTrue(set.contains(new BlockPos(0, -r, 0)));
            assertTrue(set.contains(new BlockPos(0, 0, r)));
        }
    }

    @Test
    void interiorVolumeMatchesLatticeCounts() {
        assertEquals(123, SphereGeometry.interiorVolumeM3(9), "d=9 净容积 123 m³");
        assertEquals(257, SphereGeometry.interiorVolumeM3(11));
        assertEquals(515, SphereGeometry.interiorVolumeM3(13));
        assertEquals(925, SphereGeometry.interiorVolumeM3(15));
        assertEquals(123_000L, SphereTank.capacityOf(9), "容量 mB = 净容积 × 1000");
        assertEquals(925_000L, SphereTank.capacityOf(15));
    }

    @Test
    void detectRequiresCompleteShellAndReturnsShape() {
        Set<BlockPos> shell = toSet(9);
        SphereGeometry.Shape shape = SphereGeometry.detect(shell::contains);
        assertNotNull(shape);
        assertEquals(9, shape.diameter());
        assertEquals(4, shape.radius());
        assertEquals(123, shape.interiorVolumeM3());
        assertEquals(123_000L, shape.capacityMb());
    }

    @Test
    void detectFailsWhenOneShellBlockMissing() {
        Set<BlockPos> shell = toSet(9);
        shell.remove(new BlockPos(4, 0, 0));
        assertNull(SphereGeometry.detect(shell::contains), "缺一块外壳即不成型");
        assertNull(SphereGeometry.detect(pos -> false), "空世界不成型");
        assertNull(SphereGeometry.detect(null), "null 谓词安全返回 null");
    }

    @Test
    void detectPrefersLargerDiameterWhenNested() {
        Set<BlockPos> both = new HashSet<>(toSet(11));
        both.addAll(toSet(9));
        SphereGeometry.Shape shape = SphereGeometry.detect(both::contains);
        assertNotNull(shape);
        assertEquals(11, shape.diameter(), "嵌套时优先更大外径");
        assertEquals(257, shape.interiorVolumeM3());
    }

    @Test
    void invalidDiametersAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> SphereGeometry.radiusOf(8));
        assertThrows(IllegalArgumentException.class, () -> SphereGeometry.radiusOf(16));
        assertThrows(IllegalArgumentException.class, () -> SphereGeometry.radiusOf(10), "偶数外径拒绝（半径歧义）");
        assertThrows(IllegalArgumentException.class, () -> SphereGeometry.shellOffsets(7));
        assertThrows(IllegalArgumentException.class, () -> SphereGeometry.interiorVolumeM3(17));
    }

}
