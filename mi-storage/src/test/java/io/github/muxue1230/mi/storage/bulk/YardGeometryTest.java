package io.github.muxue1230.mi.storage.bulk;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 堆场几何（YardGeometry）单测：对角圈地 / 体积换算 / 边界与非法输入。 */
class YardGeometryTest {

    @Test
    void betweenCornersIsInclusiveAndOrderIndependent() {
        YardGeometry g = YardGeometry.between(new BlockPos(5, 64, 9), new BlockPos(1, 64, 3));
        assertEquals(64, g.y());
        assertEquals(5, g.width(), "1..5 共 5 格");
        assertEquals(7, g.depth(), "3..9 共 7 格");
        assertEquals(35L, g.cells());
        assertEquals(35L, g.volumeCubicMeters(), "每格 1 m³");
        assertTrue(g.contains(new BlockPos(1, 64, 3)), "角格在圈地内");
        assertTrue(g.contains(new BlockPos(5, 64, 9)), "另一角格在圈地内");
        assertFalse(g.contains(new BlockPos(6, 64, 9)), "x 越界");
        assertFalse(g.contains(new BlockPos(5, 65, 9)), "高度不同不算");
    }

    @Test
    void capacityIsVolumeTimesStacksPerCubicMeter() {
        BulkMaterial sand = new BulkMaterial(Items.SAND, 4, 30, false);
        YardGeometry g = YardGeometry.between(new BlockPos(0, 64, 0), new BlockPos(1, 64, 2));
        assertEquals(6L, g.volumeCubicMeters(), "2×3 = 6 m³");
        assertEquals(24L, g.capacityStacks(sand), "6 m³ × 4 堆/m³ = 24 堆");

        BulkMaterial dense = new BulkMaterial(Items.GRAVEL, 8, 10, false);
        assertEquals(48L, g.capacityStacks(dense), "每 m³ 堆数按物料登记换算");
    }

    @Test
    void singleStakeIsOneCubicMeter() {
        YardGeometry g = YardGeometry.single(new BlockPos(-3, 70, 8));
        assertEquals(1, g.width());
        assertEquals(1, g.depth());
        assertEquals(1L, g.volumeCubicMeters());
        assertTrue(g.contains(new BlockPos(-3, 70, 8)));
        assertFalse(g.contains(new BlockPos(-2, 70, 8)));
    }

    @Test
    void rejectsDifferentHeightsAndOversizedSides() {
        assertThrows(IllegalArgumentException.class,
                () -> YardGeometry.between(new BlockPos(0, 64, 0), new BlockPos(1, 65, 1)),
                "不同高度不能圈地");
        assertThrows(IllegalArgumentException.class,
                () -> YardGeometry.between(new BlockPos(0, 64, 0), new BlockPos(YardGeometry.MAX_SIDE, 64, 0)),
                "单边超过 MAX_SIDE 应拒绝");
        assertThrows(IllegalArgumentException.class, () -> new YardGeometry(64, 0, 0, -1, 0),
                "max < min 应拒绝");
        // 正好 MAX_SIDE 格合法
        YardGeometry max = YardGeometry.between(new BlockPos(0, 64, 0),
                new BlockPos(YardGeometry.MAX_SIDE - 1, 64, YardGeometry.MAX_SIDE - 1));
        assertEquals((long) YardGeometry.MAX_SIDE * YardGeometry.MAX_SIDE, max.volumeCubicMeters());
    }

    @Test
    void rejectsNullInputs() {
        assertThrows(IllegalArgumentException.class, () -> YardGeometry.between(null, new BlockPos(0, 64, 0)));
        YardGeometry g = YardGeometry.single(new BlockPos(0, 64, 0));
        assertThrows(IllegalArgumentException.class, () -> g.capacityStacks(null));
    }
}
