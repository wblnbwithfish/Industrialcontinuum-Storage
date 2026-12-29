package io.github.muxue1230.mi.storage.data;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WarehouseDirectoryTest extends McTestBase {

    @Test
    void registerAndFindByLabelSanitizesText() {
        WarehouseDirectory dir = new WarehouseDirectory();
        BlockPos a = new BlockPos(10, 64, 20);
        dir.register(a, "  rack-a\u0001 ", 128);

        assertEquals(1, dir.size());
        assertEquals("rack-a", dir.entry(a).label(), "标签应清洗掉控制字符与首尾空白");
        assertEquals(128, dir.entry(a).slots());
        assertEquals(a, dir.findByLabel("rack-a").orElseThrow());
        assertTrue(dir.findByLabel("RACK-A").isEmpty(), "标签匹配区分大小写");
        assertTrue(dir.findByLabel("").isEmpty(), "空标签不参与按标签查找");
        assertTrue(dir.findByLabel(null).isEmpty());
    }

    @Test
    void latestRegistrationWinsForSameLabel() {
        WarehouseDirectory dir = new WarehouseDirectory();
        BlockPos a = new BlockPos(1, 2, 3);
        BlockPos b = new BlockPos(4, 5, 6);
        dir.register(a, "rack", 64);
        dir.register(b, "rack", 128);

        assertEquals(b, dir.findByLabel("rack").orElseThrow(), "同名标签应取最近登记的仓库");
        assertEquals(2, dir.findAllByLabel("rack").size());
        assertEquals(b, dir.findAllByLabel("rack").get(0).pos());

        // 重新登记 a 后，a 变成最近登记的那个
        dir.register(a, "rack", 96);
        assertEquals(a, dir.findByLabel("rack").orElseThrow());
        assertEquals(96, dir.entry(a).slots());
    }

    @Test
    void reRegisterSamePosUpdatesInPlaceAndUnregisterRemoves() {
        WarehouseDirectory dir = new WarehouseDirectory();
        BlockPos a = new BlockPos(1, 2, 3);
        dir.register(a, "old", 32);
        dir.register(a, "new", 64);

        assertEquals(1, dir.size(), "同一坐标重复登记不应产生多条");
        assertTrue(dir.findByLabel("old").isEmpty());
        assertEquals(a, dir.findByLabel("new").orElseThrow());

        assertTrue(dir.unregister(a));
        assertFalse(dir.unregister(a), "重复注销第二次应返回 false");
        assertEquals(0, dir.size());
    }

    @Test
    void saveAndLoadRoundTrip() {
        WarehouseDirectory dir = new WarehouseDirectory();
        BlockPos a = new BlockPos(-3, 70, 9);
        BlockPos b = new BlockPos(100, 64, -200);
        dir.register(a, "冷库", 256);
        dir.register(b, "", 64);

        CompoundTag tag = dir.save(new CompoundTag(), null);
        WarehouseDirectory loaded = WarehouseDirectory.load(tag, null);

        assertEquals(2, loaded.size());
        assertEquals("冷库", loaded.entry(a).label());
        assertEquals(256, loaded.entry(a).slots());
        assertEquals(a, loaded.findByLabel("冷库").orElseThrow());
        assertEquals("", loaded.entry(b).label());
        assertEquals(64, loaded.entry(b).slots());
    }
}
