package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HazardRoomTest extends McTestBase {
    private static EnclosedZone.Result zone(int cells) {
        return new EnclosedZone.Result(cells, 0, 0, 0, 2, 2, 2, java.util.Set.of());
    }

    @Test
    void zoneFormationControlsCellsAndVolume() {
        HazardRoom room = new HazardRoom();
        assertFalse(room.formed());
        assertEquals(0, room.cells());
        assertEquals("general", room.hazardClass(), "默认分类 general");
        room.setZone(zone(27));
        assertTrue(room.formed());
        assertEquals(27, room.cells());
        assertEquals(27, room.volumeM3());
        room.setZone(null);
        assertFalse(room.formed());
    }

    @Test
    void hazardClassTrimmedClampedAndDefaultsOnBlank() {
        HazardRoom room = new HazardRoom();
        room.setHazardClass("  flammable  ");
        assertEquals("flammable", room.hazardClass(), "去除首尾空白");
        room.setHazardClass("   ");
        assertEquals("general", room.hazardClass(), "空白回退 general");
        room.setHazardClass(null);
        assertEquals("general", room.hazardClass(), "null 回退 general");
        String longName = "x".repeat(HazardRoom.MAX_CLASS_LENGTH + 10);
        room.setHazardClass(longName);
        assertEquals(HazardRoom.MAX_CLASS_LENGTH, room.hazardClass().length(), "超长截断");
    }

    @Test
    void saveLoadRoundTripsHazardClass() {
        HazardRoom room = new HazardRoom();
        room.setZone(zone(8));
        room.setHazardClass("oxidizer");
        CompoundTag saved = room.save();

        HazardRoom loaded = new HazardRoom();
        loaded.load(saved);
        assertEquals("oxidizer", loaded.hazardClass());
        loaded.load(null);
        assertEquals("oxidizer", loaded.hazardClass(), "null tag 保持原分类不变");
    }
}
