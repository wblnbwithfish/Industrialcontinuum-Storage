package io.github.muxue1230.mi.storage;

import io.github.muxue1230.mi.api.plc.PlcCall;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.plc.PlcContext;
import io.github.muxue1230.mi.storage.plc.LocCommitCommand;
import io.github.muxue1230.mi.storage.plc.LocCountCommand;
import io.github.muxue1230.mi.storage.plc.LocFindCommand;
import io.github.muxue1230.mi.storage.plc.LocQueryCommand;
import io.github.muxue1230.mi.storage.plc.LocReleaseCommand;
import io.github.muxue1230.mi.storage.plc.LocReserveCommand;
import io.github.muxue1230.mi.storage.plc.LocSummaryCommand;
import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocCommandsTest extends McTestBase {

    private static final class StubContext implements PlcContext {
        private int budget;
        private final CompoundTag state = new CompoundTag();

        StubContext(int budget) {
            this.budget = budget;
        }

        @Override public ServerLevel level() { return null; }
        @Override public BlockPos plcPos() { return BlockPos.ZERO; }
        @Override public long gameTime() { return 0L; }
        @Override public int budget() { return budget; }

        @Override
        public boolean spend(int units) {
            if (units < 0 || units > budget) {
                return false;
            }
            budget -= units;
            return true;
        }

        @Override public CompoundTag state() { return state; }
    }

    @Test
    void idsAreNamespaced() {
        assertEquals("mi_storage:loc_query", new LocQueryCommand().id().toString());
        assertEquals("mi_storage:loc_summary", new LocSummaryCommand().id().toString());
        assertEquals("mi_storage:loc_count", new LocCountCommand().id().toString());
        assertEquals("mi_storage:loc_find", new LocFindCommand().id().toString());
        assertEquals("mi_storage:loc_reserve", new LocReserveCommand().id().toString());
        assertEquals("mi_storage:loc_commit", new LocCommitCommand().id().toString());
        assertEquals("mi_storage:loc_release", new LocReleaseCommand().id().toString());
    }

    @Test
    void schemasDeclareRequiredAndOptionalArguments() {
        PlcCall query = new LocQueryCommand().schema();
        assertTrue(query.accepts(Set.of(), Set.of("SLOTS")));
        assertFalse(query.accepts(Set.of(), Set.of()));

        PlcCall summary = new LocSummaryCommand().schema();
        assertTrue(summary.accepts(Set.of(), Set.of()), "loc_summary 允许零参数（用 PLC 自身坐标）");
        assertTrue(summary.accepts(Set.of("LABEL"), Set.of("X", "Y", "Z")));
        assertFalse(summary.accepts(Set.of("BOGUS"), Set.of()));

        PlcCall count = new LocCountCommand().schema();
        assertTrue(count.accepts(Set.of("ITEM"), Set.of()));
        assertTrue(count.accepts(Set.of("item", "label"), Set.of("x", "y", "z")), "参数名大小写不敏感");
        assertFalse(count.accepts(Set.of(), Set.of()), "缺少必填 ITEM 应拒绝");
        assertFalse(count.accepts(Set.of("ITEM"), Set.of("BOGUS")));

        PlcCall find = new LocFindCommand().schema();
        assertTrue(find.accepts(Set.of("ITEM"), Set.of("FROM")));
        assertFalse(find.accepts(Set.of("ITEM"), Set.of("FROM", "NOPE")));
        assertFalse(find.accepts(Set.of(), Set.of("FROM")));

        PlcCall reserve = new LocReserveCommand().schema();
        assertTrue(reserve.accepts(Set.of("ITEM"), Set.of("QTY", "TTL")));
        assertFalse(reserve.accepts(Set.of("ITEM"), Set.of()), "缺少必填 QTY 应拒绝");

        PlcCall commit = new LocCommitCommand().schema();
        assertTrue(commit.accepts(Set.of("UUID"), Set.of()));
        assertFalse(commit.accepts(Set.of(), Set.of()));

        PlcCall release = new LocReleaseCommand().schema();
        assertTrue(release.accepts(Set.of("UUID"), Set.of()));
        assertFalse(release.accepts(Set.of(), Set.of()));
    }

    @Test
    void invalidArgumentsReturnFailedWithError() {
        CompoundTag out = new CompoundTag();
        assertEquals(PlcCommand.Status.FAILED,
                new LocCountCommand().execute(new StubContext(64), new CompoundTag(), out));
        assertTrue(out.getString("error").contains("ITEM"), "缺 ITEM 应报错: " + out);

        CompoundTag badItem = new CompoundTag();
        badItem.putString("ITEM", "minecraft:not_an_item");
        out = new CompoundTag();
        assertEquals(PlcCommand.Status.FAILED,
                new LocCountCommand().execute(new StubContext(64), badItem, out));
        assertTrue(out.getString("error").contains("未知物品"), out.getString("error"));

        CompoundTag byLabel = new CompoundTag();
        byLabel.putString("LABEL", "rack-a");
        out = new CompoundTag();
        assertEquals(PlcCommand.Status.FAILED,
                new LocSummaryCommand().execute(new StubContext(64), byLabel, out));
        assertTrue(out.getString("error").contains("服务端世界"), out.getString("error"));

        CompoundTag reserve = new CompoundTag();
        reserve.putString("ITEM", "minecraft:iron_ingot");
        reserve.putDouble("QTY", 5.0);
        out = new CompoundTag();
        assertEquals(PlcCommand.Status.FAILED,
                new LocReserveCommand().execute(new StubContext(64), reserve, out));
        assertTrue(out.getString("error").contains("服务端世界"), out.getString("error"));

        out = new CompoundTag();
        assertEquals(PlcCommand.Status.FAILED,
                new LocCommitCommand().execute(new StubContext(64), new CompoundTag(), out));
        assertTrue(out.getString("error").contains("UUID"), out.getString("error"));

        CompoundTag badUuid = new CompoundTag();
        badUuid.putString("UUID", "not-a-uuid");
        out = new CompoundTag();
        assertEquals(PlcCommand.Status.FAILED,
                new LocCommitCommand().execute(new StubContext(64), badUuid, out));
        assertTrue(out.getString("error").contains("非法 UUID"), out.getString("error"));

        out = new CompoundTag();
        assertEquals(PlcCommand.Status.FAILED,
                new LocReleaseCommand().execute(new StubContext(64), new CompoundTag(), out));
        assertTrue(out.getString("error").contains("UUID"), out.getString("error"));
    }

    @Test
    void withoutWorldOrHostMissingInventoryReadsAsZero() {
        // 无世界、无宿主：loc_count / loc_summary 走通用视图兜底（空视图，0 库位，计费 0）
        CompoundTag countArgs = new CompoundTag();
        countArgs.putString("ITEM", "minecraft:iron_ingot");
        CompoundTag out = new CompoundTag();
        assertEquals(PlcCommand.Status.DONE,
                new LocCountCommand().execute(new StubContext(64), countArgs, out));
        assertEquals(0, out.getInt("found"));
        assertEquals(0L, out.getLong("count"));
        assertEquals(0, out.getInt("slots"));

        CompoundTag out2 = new CompoundTag();
        assertEquals(PlcCommand.Status.DONE,
                new LocSummaryCommand().execute(new StubContext(64), new CompoundTag(), out2));
        assertEquals(0, out2.getInt("found"));
        assertEquals(0, out2.getInt("slots"));

        CompoundTag out3 = new CompoundTag();
        assertEquals(PlcCommand.Status.DONE,
                new LocFindCommand().execute(new StubContext(64), countArgs, out3));
        assertEquals(0, out3.getInt("found"));
        assertEquals(-1, out3.getInt("slot"));

        // inventoryCost 下限为 1：预算为 0 时读取指令返回 PENDING 而不是误报完成
        CompoundTag out4 = new CompoundTag();
        assertEquals(PlcCommand.Status.PENDING,
                new LocCountCommand().execute(new StubContext(0), countArgs, out4));
    }
}
