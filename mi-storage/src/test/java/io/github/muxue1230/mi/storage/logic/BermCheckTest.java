package io.github.muxue1230.mi.storage.logic;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BermCheckTest {
    private static final BlockPos CENTER = new BlockPos(10, 64, 10);

    /** 以 center 为中心、半径 r、层 y 的完整堤环。 */
    private static Set<BlockPos> ring(BlockPos center, int dy, int r) {
        Set<BlockPos> cells = new HashSet<>();
        int y = center.getY() + dy;
        for (int dx = -r; dx <= r; dx++) {
            cells.add(new BlockPos(center.getX() + dx, y, center.getZ() - r));
            cells.add(new BlockPos(center.getX() + dx, y, center.getZ() + r));
        }
        for (int dz = -r + 1; dz <= r - 1; dz++) {
            cells.add(new BlockPos(center.getX() - r, y, center.getZ() + dz));
            cells.add(new BlockPos(center.getX() + r, y, center.getZ() + dz));
        }
        return cells;
    }

    @Test
    void closedRingAtTankLevelIsValid() {
        Set<BlockPos> berms = ring(CENTER, 0, 1);
        BermCheck.Enclosure result = BermCheck.check(CENTER, berms::contains);
        assertTrue(result.valid());
        assertEquals(1, result.radius());
        assertEquals(0, result.missing());
    }

    @Test
    void closedRingOneLevelBelowIsValid() {
        Set<BlockPos> berms = ring(CENTER, -1, 2);
        BermCheck.Enclosure result = BermCheck.check(CENTER, berms::contains);
        assertTrue(result.valid(), "堤砌在地面一层（y-1）也应识别");
        assertEquals(2, result.radius());
    }

    @Test
    void missingCornerBreaksContainment() {
        Set<BlockPos> berms = ring(CENTER, 0, 1);
        berms.remove(new BlockPos(CENTER.getX() + 1, CENTER.getY(), CENTER.getZ() + 1));
        BermCheck.Enclosure result = BermCheck.check(CENTER, berms::contains);
        assertFalse(result.valid());
        assertEquals(1, result.missing(), "缺 1 格角应报告缺口数 1");
        assertEquals(1, result.radius(), "最接近的一圈是半径 1");
    }

    @Test
    void largerRingIsFoundWhenInnerRingIncomplete() {
        Set<BlockPos> berms = ring(CENTER, 0, 3);
        BermCheck.Enclosure result = BermCheck.check(CENTER, berms::contains);
        assertTrue(result.valid());
        assertEquals(3, result.radius());
    }

    @Test
    void ringBeyondMaxRadiusIsRejected() {
        Set<BlockPos> berms = ring(CENTER, 0, BermCheck.MAX_RADIUS + 1);
        BermCheck.Enclosure result = BermCheck.check(CENTER, berms::contains);
        assertFalse(result.valid(), "超出最大校验半径的堤环不认可");
        assertTrue(result.missing() > 0);
    }

    @Test
    void emptyAndNullInputsAreSafe() {
        BermCheck.Enclosure none = BermCheck.check(CENTER, p -> false);
        assertFalse(none.valid());
        assertFalse(BermCheck.check(null, p -> true).valid());
        assertFalse(BermCheck.check(CENTER, null).valid());
    }
}
