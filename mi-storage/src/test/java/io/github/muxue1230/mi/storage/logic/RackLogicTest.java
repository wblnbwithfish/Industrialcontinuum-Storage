package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.machine.MachineStatus;
import io.github.muxue1230.mi.api.multiblock.DropSink;
import io.github.muxue1230.mi.storage.TestPalletStore;
import io.github.muxue1230.mi.storage.data.McTestBase;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link RackLogic} 的委托契约：成型/空闲态、拆除守恒、存档往返。 */
class RackLogicTest extends McTestBase {

    /** 记录掉落，并记下每次物化请求，用来验证确实走了 PalletMaterializer。 */
    private static final class RecordingSink implements DropSink {
        final List<ItemStack> dropped = new ArrayList<>();
        final List<PalletRecord> materialized = new ArrayList<>();

        @Override public void item(ItemStack stack) { dropped.add(stack.copy()); }
        @Override public void itemQueued(ItemStack stack) { dropped.add(stack.copy()); }
        @Override public void fluid(Fluid fluid, long amount, int temperature) { }

        int total() {
            int sum = 0;
            for (ItemStack stack : dropped) {
                sum += stack.getCount();
            }
            return sum;
        }
    }

    private static PalletMaterializer recordingMaterializer(RecordingSink sink) {
        return record -> {
            sink.materialized.add(record);
            return new ItemStack(record.item(), record.count());
        };
    }

    private static RackLogic newLogic(int slotsPerSegment, TestPalletStore store, RecordingSink sink) {
        CompoundTag parameters = new CompoundTag();
        parameters.putInt("slots_per_segment", slotsPerSegment);
        return new RackLogic(parameters, recordingMaterializer(sink), store);
    }

    @Test
    void onFormedActivatesAndIdles() {
        TestPalletStore store = new TestPalletStore();
        RecordingSink sink = new RecordingSink();
        RackLogic logic = newLogic(8, store, sink);
        StubStructureContext ctx = new StubStructureContext(2);

        logic.onFormed(ctx);

        assertTrue(ctx.active(), "成型后控制器应激活");
        assertEquals(MachineStatus.IDLE, ctx.status(), "无任务时应空闲");
        assertTrue(ctx.dirtyCount() > 0, "成型应标记脏块");
        assertNotNull(logic.storage(), "成型应建立库位状态");
        assertEquals(16, logic.storage().slots(), "2 段 × 8 库位 = 16");

        logic.tick(ctx, 1);
        assertEquals(MachineStatus.IDLE, ctx.status(), "tick 后仍应空闲（不做全扫描）");
    }

    @Test
    void dismantleDropsEverythingExactlyOnceAndKeepsRegistry() {
        TestPalletStore store = new TestPalletStore();
        RecordingSink sink = new RecordingSink();
        RackLogic logic = newLogic(8, store, sink);
        StubStructureContext ctx = new StubStructureContext(2);
        logic.onFormed(ctx);

        logic.storage().insert(new ItemStack(Items.IRON_INGOT, 100), false);
        logic.storage().insert(new ItemStack(Items.COPPER_INGOT, 40), false);
        int before = (int) logic.storage().totalCount();
        assertEquals(140, before);
        int pallets = logic.storage().index().occupied();
        int registryBefore = store.size();
        assertEquals(pallets, registryBefore, "库位占用数应与登记簿条目数一致");

        logic.onDismantled(ctx, sink);

        assertEquals(before, sink.total(), "拆除掉落总量必须等于原库存");
        assertEquals(pallets, sink.materialized.size(), "每托应恰好物化一次");
        assertEquals(0L, logic.storage().totalCount(), "拆除后库位索引与汇总表应清空");
        assertEquals(0, logic.storage().index().occupied());
        assertFalse(ctx.active(), "拆除后应停止");

        // 关键：登记簿记录必须留着，掉落物靠 UUID 回查内容
        assertEquals(registryBefore, store.size(),
                "拆除不应删登记簿记录，否则掉落物会变成空托");
    }

    @Test
    void dismantleUsesInjectedMaterializer() {
        TestPalletStore store = new TestPalletStore();
        RecordingSink sink = new RecordingSink();
        CompoundTag parameters = new CompoundTag();
        parameters.putInt("slots_per_segment", 8);
        RackLogic logic = new RackLogic(parameters,
                record -> new ItemStack(Items.BARRIER, 1), store);
        StubStructureContext ctx = new StubStructureContext(1);
        logic.onFormed(ctx);
        logic.storage().insert(new ItemStack(Items.IRON_INGOT, 64), false);

        logic.onDismantled(ctx, sink);

        assertEquals(1, sink.dropped.size());
        assertTrue(sink.dropped.get(0).is(Items.BARRIER),
                "应使用注入的物化器，而不是退回普通物品堆");
    }

    @Test
    void saveAndLoadRoundTripBeforeFormed() {
        TestPalletStore store = new TestPalletStore();
        RecordingSink sink = new RecordingSink();

        RackLogic formed = newLogic(8, store, sink);
        formed.onFormed(new StubStructureContext(2));
        formed.storage().insert(new ItemStack(Items.IRON_INGOT, 300), false);
        CompoundTag tag = new CompoundTag();
        formed.save(tag, null);

        // 新实例：先 load（此时还没有世界、没成型），再成型
        RackLogic restored = newLogic(8, store, sink);
        restored.load(tag, null);
        restored.onFormed(new StubStructureContext(2));

        assertEquals(300L, restored.storage().totalCount(), "读档后总量应一致");
        assertEquals(16, restored.storage().slots(), "库位数应以存档为准（2 段 × 8 = 16）");
    }

    @Test
    void fullRackReturnsLeftover() {
        TestPalletStore store = new TestPalletStore();
        RecordingSink sink = new RecordingSink();
        RackLogic logic = newLogic(1, store, sink);
        StubStructureContext ctx = new StubStructureContext(1);
        logic.onFormed(ctx);

        // 1 段 × 1 库位；一托 16 堆 = 1024 个
        ItemStack first = logic.storage().insert(new ItemStack(Items.IRON_INGOT, 1024), false);
        assertTrue(first.isEmpty(), "1024 个应刚好装满一托");
        assertEquals(1024L, logic.storage().totalCount());

        ItemStack overflow = logic.storage().insert(new ItemStack(Items.IRON_INGOT, 1), false);
        assertEquals(1, overflow.getCount(), "库位已满，多余 1 个应原样返回");
        assertEquals(1024L, logic.storage().totalCount(), "溢出不改变总量");
    }

    private static final class RecordingDataSink implements DataPointSink {
        final Map<String, Object> values = new HashMap<>();

        @Override public void put(String key, long value) { values.put(key, value); }
        @Override public void put(String key, double value) { values.put(key, value); }
        @Override public void put(String key, boolean value) { values.put(key, value); }
        @Override public void put(String key, String value) { values.put(key, value); }
    }

    @Test
    void writeDataPointsBeforeFormedEmitsZeros() {
        TestPalletStore store = new TestPalletStore();
        RecordingSink sink = new RecordingSink();
        RackLogic logic = newLogic(8, store, sink);

        logic.writeDataPoints(null);

        RecordingDataSink data = new RecordingDataSink();
        logic.writeDataPoints(data);
        assertEquals(0L, data.values.get("occupied"));
        assertEquals(0L, data.values.get("free"));
        assertEquals(0L, data.values.get("slots"));
        assertEquals(0L, data.values.get("total"));
        assertEquals(0L, data.values.get("kinds"));
    }

    @Test
    void writeDataPointsAfterFormedAndOnResumedWithoutMarkDirty() {
        TestPalletStore store = new TestPalletStore();
        RecordingSink sink = new RecordingSink();
        RackLogic formed = newLogic(8, store, sink);
        StubStructureContext formedCtx = new StubStructureContext(2);
        formed.onFormed(formedCtx);
        formed.storage().insert(new ItemStack(Items.IRON_INGOT, 100), false);
        formed.storage().insert(new ItemStack(Items.COPPER_INGOT, 40), false);

        RecordingDataSink formedData = new RecordingDataSink();
        formed.writeDataPoints(formedData);
        assertEquals(2L, formedData.values.get("occupied"));
        assertEquals(14L, formedData.values.get("free"));
        assertEquals(16L, formedData.values.get("slots"));
        assertEquals(140L, formedData.values.get("total"));
        assertEquals(2L, formedData.values.get("kinds"));

        CompoundTag saved = new CompoundTag();
        formed.save(saved, null);

        RackLogic resumed = newLogic(8, store, sink);
        resumed.load(saved, null);
        StubStructureContext resumedCtx = new StubStructureContext(2);
        resumed.onResumed(resumedCtx);

        assertEquals(0, resumedCtx.dirtyCount(), "onResumed 不得调用 markDirty");
        assertEquals(MachineStatus.IDLE, resumedCtx.status(), "onResumed 应切到 IDLE");
        assertNotNull(resumed.storage(), "onResumed 应恢复库位状态");
        assertEquals(140L, resumed.storage().totalCount(), "onResumed 恢复后库存总量应一致");

        RecordingDataSink resumedData = new RecordingDataSink();
        resumed.writeDataPoints(resumedData);
        assertEquals(2L, resumedData.values.get("occupied"));
        assertEquals(14L, resumedData.values.get("free"));
        assertEquals(16L, resumedData.values.get("slots"));
        assertEquals(140L, resumedData.values.get("total"));
        assertEquals(2L, resumedData.values.get("kinds"));
    }
}
