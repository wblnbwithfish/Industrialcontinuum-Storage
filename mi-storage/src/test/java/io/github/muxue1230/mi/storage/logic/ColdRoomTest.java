package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColdRoomTest extends McTestBase {
    private static EnclosedZone.Result zone(int cells) {
        return new EnclosedZone.Result(cells, 0, 0, 0, 2, 2, 2, java.util.Set.of());
    }

    @Test
    void unformedRoomIsAmbientAndNotCold() {
        ColdRoom room = new ColdRoom();
        assertFalse(room.formed());
        assertEquals(0, room.cells());
        assertEquals(0, room.volumeM3());
        assertEquals(20.0, room.currentCelsius(), 1e-9, "初始环境 20°C");
        assertEquals(-5.0, room.targetCelsius(), 1e-9, "默认目标 -5°C");
        assertEquals(1.0, room.spoilFactor(), 1e-9, "未成型不延缓腐烂");
        assertFalse(room.tick(), "已在环境温度，tick 不变");
    }

    @Test
    void formedRoomCoolsTowardTargetAndStops() {
        ColdRoom room = new ColdRoom();
        room.setZone(zone(27));
        assertTrue(room.formed());
        assertEquals(27, room.cells());
        assertEquals(27, room.volumeM3());

        for (int i = 0; i < 30; i++) {
            assertTrue(room.tick(), "冷却中每 tick 温度变化");
        }
        assertEquals(17.0, room.currentCelsius(), 1e-9, "30 tick 降 3°C → 17°C");
        assertEquals(1.0, room.spoilFactor(), 1e-9, "尚未到 4°C 以下");

        for (int i = 0; i < 250; i++) {
            room.tick();
        }
        assertEquals(-5.0, room.currentCelsius(), 1e-9, "最终停在目标 -5°C");
        assertEquals(0.25, room.spoilFactor(), 1e-9, "≤4°C 腐烂延缓 0.25 倍");
        assertFalse(room.tick(), "到达目标后不再变化");
    }

    @Test
    void spoilFactorThresholdIsFourCelsius() {
        ColdRoom room = new ColdRoom();
        room.setZone(zone(8));
        room.setTargetCelsius(4.0);
        for (int i = 0; i < 160; i++) {
            room.tick();
        }
        assertEquals(4.0, room.currentCelsius(), 1e-9);
        assertEquals(0.25, room.spoilFactor(), 1e-9, "恰 4°C 仍算冷链");
        room.setTargetCelsius(4.1);
        room.tick();
        assertEquals(4.1, room.currentCelsius(), 1e-9);
        assertEquals(1.0, room.spoilFactor(), 1e-9, "高于 4°C 恢复 1.0");
    }

    @Test
    void targetClampedAndUnformedRoomWarmsBack() {
        ColdRoom room = new ColdRoom();
        room.setTargetCelsius(-100.0);
        assertEquals(-30.0, room.targetCelsius(), 1e-9, "目标下限 -30°C");
        room.setTargetCelsius(50.0);
        assertEquals(10.0, room.targetCelsius(), 1e-9, "目标上限 10°C");

        room.setTargetCelsius(0.0);
        room.setZone(zone(27));
        for (int i = 0; i < 200; i++) {
            room.tick();
        }
        assertEquals(0.0, room.currentCelsius(), 1e-9);
        room.setZone(null);
        assertFalse(room.formed());
        assertTrue(room.tick(), "拆掉围护后向环境回温");
        assertEquals(0.1, room.currentCelsius(), 1e-9, "每 tick 回温 0.1°C");
        assertEquals(1.0, room.spoilFactor(), 1e-9, "未成型不延缓");
    }

    @Test
    void saveLoadRoundTripsTargetAndCurrent() {
        ColdRoom room = new ColdRoom();
        room.setZone(zone(27));
        room.setTargetCelsius(-18.0);
        for (int i = 0; i < 50; i++) {
            room.tick();
        }
        CompoundTag saved = room.save();

        ColdRoom loaded = new ColdRoom();
        loaded.load(saved);
        assertEquals(-18.0, loaded.targetCelsius(), 1e-9);
        assertEquals(room.currentCelsius(), loaded.currentCelsius(), 1e-9);
        assertEquals(15.0, loaded.currentCelsius(), 1e-9, "20°C 降 50 tick = 15°C");
    }
}
