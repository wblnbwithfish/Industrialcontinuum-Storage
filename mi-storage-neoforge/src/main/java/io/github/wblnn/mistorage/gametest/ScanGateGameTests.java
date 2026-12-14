package io.github.wblnn.mistorage.gametest;

import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.wblnn.mistorage.data.PalletRecord;
import io.github.wblnn.mistorage.data.PalletRegistry;
import io.github.wblnn.mistorage.neoforge.MiStorageBlocks;
import io.github.wblnn.mistorage.neoforge.pallet.PalletItem;
import io.github.wblnn.mistorage.neoforge.scan.ScanGateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** S1-3b 扫描门：数据点读数 + 命中过滤的红石脉冲。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class ScanGateGameTests {

    private static final String TEMPLATE = "empty";

    public ScanGateGameTests() {}

    private static ScanGateBlockEntity placeGate(GameTestHelper helper) {
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.SCAN_GATE.get().defaultBlockState());
        BlockPos abs = helper.absolutePos(rel);
        if (helper.getLevel().getBlockEntity(abs) instanceof ScanGateBlockEntity gate) {
            return gate;
        }
        helper.fail("扫描门方块实体没创建出来");
        return null;
    }

    private static ItemStack labelledPallet(ServerLevel level, String label, int count) {
        PalletRegistry registry = PalletRegistry.get(level);
        UUID id = registry.create(Items.IRON_INGOT, count, null);
        PalletRecord rec = registry.get(id);
        registry.update(id, new PalletRecord(rec.id(), rec.item(), rec.count(), label, rec.batch()));
        return PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
    }

    private static Map<String, String> readStrings(ScanGateBlockEntity gate) {
        Map<String, String> out = new LinkedHashMap<>();
        DataPointSink sink = new DataPointSink() {
            @Override public void put(String key, long value) { out.put(key, Long.toString(value)); }
            @Override public void put(String key, double value) { out.put(key, Double.toString(value)); }
            @Override public void put(String key, boolean value) { out.put(key, Boolean.toString(value)); }
            @Override public void put(String key, String value) { out.put(key, value); }
        };
        gate.writeDataPoints(sink);
        return out;
    }

    // ---------------- 1. 数据点 label / item ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void scan_datapoint_label_item(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ScanGateBlockEntity gate = placeGate(helper);

        Map<String, String> empty = readStrings(gate);
        helper.assertValueEqual("", empty.get("label"), "空台 label 应为空串");
        helper.assertValueEqual("", empty.get("item"), "空台 item 应为空串");

        String label = "ZONE-COLD-7";
        helper.assertTrue(gate.insert(labelledPallet(level, label, 32), false).isEmpty(), "扫描门应接收整托");

        Map<String, String> points = readStrings(gate);
        helper.assertValueEqual(label, points.get("label"), "label 应与登记簿一致");
        helper.assertValueEqual("minecraft:iron_ingot", points.get("item"), "item 应为物品 id");

        // 与登记簿直接对照
        PalletRecord record = gate.record();
        helper.assertTrue(record != null, "登记簿应能查到该托");
        helper.assertValueEqual(record.label(), points.get("label"), "label 应等于登记簿 label");
        helper.succeed();
    }

    // ---------------- 2. 命中发脉冲 / 不命中 0 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void scan_redstone_pulse_on_match(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ScanGateBlockEntity gate = placeGate(helper);
        gate.setFilter("label:COLD");

        // 不命中：台上放一托标签不含 COLD 的 → 0
        helper.assertTrue(gate.insert(labelledPallet(level, "ZONE-WARM-1", 8), false).isEmpty(), "接收整托");
        helper.assertValueEqual(0, gate.redstoneStrength(), "标签不命中时红石应为 0");
        helper.assertValueEqual(0, gate.pulseTicks(), "不命中不应产生脉冲");

        // 取走，换成命中的
        helper.assertFalse(gate.extract(s -> true, 1, false).isEmpty(), "取出上一托");
        helper.assertTrue(gate.insert(labelledPallet(level, "ZONE-COLD-3", 8), false).isEmpty(), "换命中整托");
        helper.assertValueEqual(ScanGateBlockEntity.PULSE_TICKS, gate.pulseTicks(),
                "命中过滤应产生 " + ScanGateBlockEntity.PULSE_TICKS + " tick 脉冲");
        helper.assertValueEqual(15, gate.redstoneStrength(), "脉冲期间红石应为 15");

        // 脉冲是短脉冲：等它衰减回 0
        helper.runAfterDelay(10, () -> {
            helper.assertValueEqual(0, gate.pulseTicks(), "脉冲应已衰减为 0");
            helper.assertValueEqual(0, gate.redstoneStrength(), "脉冲结束后红石应回到 0");
            helper.succeed();
        });
    }
}
