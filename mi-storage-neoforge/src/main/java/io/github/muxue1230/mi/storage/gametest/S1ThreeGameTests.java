package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.logic.HazardRoom;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.net.SetSorterRulePayload;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.scan.ScanGateRuleHandler;
import io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sorter.SorterRuleHandler;
import io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomTargetHandler;
import io.github.muxue1230.mi.storage.neoforge.zone.HazardClassHandler;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** S1-3：payload codec 往返 + 称重台红石/数据点。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class S1ThreeGameTests {

    private static final String TEMPLATE = "empty";

    public S1ThreeGameTests() {}

    private static ItemStack pallet(ServerLevel level, int count) {
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, count, null);
        return PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
    }

    private static ItemStack labelledPallet(ServerLevel level, String label, int count) {
        PalletRegistry registry = PalletRegistry.get(level);
        UUID id = registry.create(Items.IRON_INGOT, count, null);
        PalletRecord rec = registry.get(id);
        registry.update(id, new PalletRecord(rec.id(), rec.item(), rec.count(), label, rec.batch()));
        return PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
    }

    // ---------------- 1. payload codec 往返 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void sorter_payload_codec_roundtrip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        helper.assertValueEqual(ResourceLocation.fromNamespaceAndPath("mi_storage", "set_sorter_rule"),
                SetSorterRulePayload.TYPE.id(), "payload type id 应为 mi_storage:set_sorter_rule");

        BlockPos sorterRel = new BlockPos(2, 1, 2);
        helper.setBlock(sorterRel, MiStorageBlocks.SORTER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.EAST));
        BlockPos sorterAbs = helper.absolutePos(sorterRel);
        helper.assertTrue(level.getBlockEntity(sorterAbs) instanceof SorterBlockEntity, "分拣器应存在");

        // 编码 → ByteBuf → 解码，字段逐一相等
        SetSorterRulePayload original = new SetSorterRulePayload(sorterAbs, SorterBlockEntity.FACE_LEFT, "label:COLD");
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess(), ConnectionType.NEOFORGE);
        SetSorterRulePayload.STREAM_CODEC.encode(buf, original);
        SetSorterRulePayload decoded = SetSorterRulePayload.STREAM_CODEC.decode(buf);

        helper.assertValueEqual(original.pos(), decoded.pos(), "pos 应往返一致");
        helper.assertValueEqual(original.face(), decoded.face(), "face 应往返一致");
        helper.assertValueEqual(original.rule(), decoded.rule(), "rule 应往返一致");
        helper.assertTrue(original.equals(decoded), "整包应 equals");

        // 解码结果喂 handler → 规则生效并能路由
        helper.assertTrue(SorterRuleHandler.apply(level, decoded.pos(), decoded.face(), decoded.rule()),
                "解码后的包应能被 handler 接受");
        RollerBlockEntity left = null;
        helper.setBlock(new BlockPos(2, 1, 1), MiStorageBlocks.ROLLER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
        if (level.getBlockEntity(helper.absolutePos(new BlockPos(2, 1, 1))) instanceof RollerBlockEntity r) {
            left = r;
        }
        helper.assertTrue(left != null, "左侧辊筒应存在");

        SorterBlockEntity sorter = (SorterBlockEntity) level.getBlockEntity(sorterAbs);
        helper.assertValueEqual("label:COLD", sorter.rule(SorterBlockEntity.FACE_LEFT),
                "解码后的规则应写入分拣器");
        helper.assertTrue(sorter.insert(labelledPallet(level, "ZONE-COLD", 8), false).isEmpty(), "收整托");
        RollerBlockEntity finalLeft = left;
        GametestWait.waitUntil(helper, () -> !finalLeft.isEmpty(), 200, () -> {
            helper.assertFalse(finalLeft.isEmpty(), "按解码后的规则应路由到左面");
            helper.succeed();
        });
    }

    // ---------------- 1b. 设置类 payload 非法输入被拒 + 动作栏提示文案 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void settings_payloads_reject_invalid_and_have_feedback_text(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 分拣器：非法面 / 非法规则
        BlockPos sorterRel = new BlockPos(1, 1, 1);
        helper.setBlock(sorterRel, MiStorageBlocks.SORTER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.EAST));
        BlockPos sorterAbs = helper.absolutePos(sorterRel);
        helper.assertFalse(SorterRuleHandler.apply(level, sorterAbs, 99, "label:X"), "非法面应被拒");
        helper.assertFalse(SorterRuleHandler.apply(level, sorterAbs, SorterBlockEntity.FACE_LEFT, "bogus"),
                "非法规则应被拒");

        // 扫描门：非法过滤规则
        BlockPos scanRel = new BlockPos(3, 1, 1);
        helper.setBlock(scanRel, MiStorageBlocks.SCAN_GATE.get().defaultBlockState());
        BlockPos scanAbs = helper.absolutePos(scanRel);
        helper.assertFalse(ScanGateRuleHandler.apply(level, scanAbs, "bogus"), "非法过滤规则应被拒");

        // 冷库：超范围目标温度
        BlockPos coldRel = new BlockPos(1, 1, 3);
        helper.setBlock(coldRel, MiStorageBlocks.COLD_ROOM.get().defaultBlockState());
        BlockPos coldAbs = helper.absolutePos(coldRel);
        helper.assertFalse(ColdRoomTargetHandler.apply(level, coldAbs, 999.0), "超范围目标温度应被拒");
        helper.assertFalse(ColdRoomTargetHandler.apply(level, coldAbs, Double.NaN), "NaN 目标温度应被拒");

        // 危险品库：非法分类标记
        BlockPos hazRel = new BlockPos(3, 1, 3);
        helper.setBlock(hazRel, MiStorageBlocks.HAZARD_STORE.get().defaultBlockState());
        BlockPos hazAbs = helper.absolutePos(hazRel);
        helper.assertFalse(HazardClassHandler.apply(level, hazAbs,
                "X".repeat(HazardRoom.MAX_CLASS_LENGTH + 1)), "超长危险品分类应被拒");

        // 四个 payload 的拒绝提示与四个设置界面标签的语言键在 en_us / zh_cn 都存在
        List<String> keys = List.of(
                "message.mi_storage.setting_rejected",
                "gui.mi_storage.apply",
                "gui.mi_storage.sorter.rule",
                "gui.mi_storage.sorter.face.straight",
                "gui.mi_storage.sorter.face.left",
                "gui.mi_storage.sorter.face.right",
                "gui.mi_storage.scan_gate.filter",
                "gui.mi_storage.cold_room.target",
                "gui.mi_storage.hazard_store.class");
        for (String lang : List.of("en_us", "zh_cn")) {
            try (InputStream in = S1ThreeGameTests.class.getClassLoader()
                    .getResourceAsStream("assets/mi_storage/lang/" + lang + ".json")) {
                helper.assertTrue(in != null, "缺少语言文件 " + lang);
                String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                for (String key : keys) {
                    helper.assertTrue(json.contains(key), lang + " 缺语言键 " + key);
                }
            } catch (IOException e) {
                helper.fail("读取语言文件失败：" + e);
            }
        }
        helper.succeed();
    }

    // ---------------- 1c. 红石模拟输出真正驱动相邻比较器 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void weigh_scale_redstone_reaches_comparator(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos scaleRel = new BlockPos(2, 1, 2);
        helper.setBlock(scaleRel, MiStorageBlocks.WEIGH_SCALE.get().defaultBlockState());
        WeighScaleBlockEntity scale = (WeighScaleBlockEntity) level.getBlockEntity(helper.absolutePos(scaleRel));
        BlockPos compRel = new BlockPos(2, 1, 3);
        helper.setBlock(compRel.below(), Blocks.STONE.defaultBlockState());
        helper.setBlock(compRel, Blocks.COMPARATOR.defaultBlockState()
                .setValue(ComparatorBlock.FACING, Direction.NORTH));
        BlockPos compAbs = helper.absolutePos(compRel);
        helper.assertFalse(level.getBlockState(compAbs).getValue(DiodeBlock.POWERED), "空台比较器不应亮");

        helper.assertTrue(scale.insert(pallet(level, 1024), false).isEmpty(), "放入满托");
        GametestWait.waitUntil(helper, () -> level.getBlockState(compAbs).getValue(DiodeBlock.POWERED), 100, () -> {
            helper.assertTrue(level.getBlockState(compAbs).getValue(DiodeBlock.POWERED), "满托应点亮相邻比较器");
            helper.assertFalse(scale.extract(s -> true, 1, false).isEmpty(), "取出整托");
            GametestWait.waitUntil(helper, () -> !level.getBlockState(compAbs).getValue(DiodeBlock.POWERED), 100, () -> {
                helper.assertFalse(level.getBlockState(compAbs).getValue(DiodeBlock.POWERED), "取出后比较器应熄灭");
                helper.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void scan_gate_pulse_reaches_and_clears_comparator(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos gateRel = new BlockPos(2, 1, 2);
        helper.setBlock(gateRel, MiStorageBlocks.SCAN_GATE.get().defaultBlockState());
        BlockPos gateAbs = helper.absolutePos(gateRel);
        ScanGateBlockEntity gate = (ScanGateBlockEntity) level.getBlockEntity(gateAbs);
        helper.assertTrue(ScanGateRuleHandler.apply(level, gateAbs, "label:COLD"), "设置过滤规则");
        BlockPos compRel = new BlockPos(2, 1, 3);
        helper.setBlock(compRel.below(), Blocks.STONE.defaultBlockState());
        helper.setBlock(compRel, Blocks.COMPARATOR.defaultBlockState()
                .setValue(ComparatorBlock.FACING, Direction.NORTH));
        BlockPos compAbs = helper.absolutePos(compRel);
        helper.assertFalse(level.getBlockState(compAbs).getValue(DiodeBlock.POWERED), "初始比较器不应亮");

        helper.assertTrue(gate.insert(labelledPallet(level, "ZONE-COLD", 8), false).isEmpty(), "放入命中过滤的整托");
        GametestWait.waitUntil(helper, () -> level.getBlockState(compAbs).getValue(DiodeBlock.POWERED), 100, () -> {
            helper.assertTrue(level.getBlockState(compAbs).getValue(DiodeBlock.POWERED), "脉冲期间比较器应亮");
            GametestWait.waitUntil(helper, () -> !level.getBlockState(compAbs).getValue(DiodeBlock.POWERED), 100, () -> {
                helper.assertFalse(level.getBlockState(compAbs).getValue(DiodeBlock.POWERED), "脉冲结束后比较器应熄灭");
                helper.succeed();
            });
        });
    }

    // ---------------- 2. 称重台红石 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void weigh_redstone_by_fill(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.WEIGH_SCALE.get().defaultBlockState());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof WeighScaleBlockEntity, "称重台方块实体应存在");
        WeighScaleBlockEntity scale = (WeighScaleBlockEntity) level.getBlockEntity(abs);

        helper.assertValueEqual(0, scale.redstoneStrength(), "空台红石应为 0");

        // 满托 1024 → 15
        helper.assertTrue(scale.insert(pallet(level, 1024), false).isEmpty(), "放入满托");
        helper.assertValueEqual(15, scale.redstoneStrength(), "满托(1024)应输出 15");

        // 取出后换 512 → round(7.5) = 8
        helper.assertFalse(scale.extract(s -> true, 1, false).isEmpty(), "取出满托");
        helper.assertTrue(scale.insert(pallet(level, 512), false).isEmpty(), "放入半托");
        helper.assertValueEqual(8, scale.redstoneStrength(), "半托(512)应输出 8");

        // 极少 → 至少 1
        helper.assertFalse(scale.extract(s -> true, 1, false).isEmpty(), "取出半托");
        helper.assertTrue(scale.insert(pallet(level, 1), false).isEmpty(), "放入 1 个");
        helper.assertValueEqual(1, scale.redstoneStrength(), "有货时最少输出 1");
        helper.succeed();
    }

    // ---------------- 3. 称重台数据点 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void weigh_datapoint_count(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.WEIGH_SCALE.get().defaultBlockState());
        BlockPos abs = helper.absolutePos(rel);
        WeighScaleBlockEntity scale = (WeighScaleBlockEntity) level.getBlockEntity(abs);

        Map<String, Long> points = new LinkedHashMap<>();
        DataPointSink sink = new DataPointSink() {
            @Override public void put(String key, long value) { points.put(key, value); }
            @Override public void put(String key, double value) { points.put(key, (long) value); }
            @Override public void put(String key, boolean value) { points.put(key, value ? 1L : 0L); }
            @Override public void put(String key, String value) { }
        };

        scale.writeDataPoints(sink);
        helper.assertValueEqual(0L, points.get("count"), "空台 count 应为 0");
        helper.assertValueEqual(0L, points.get("weight"), "空台 weight 应为 0");

        // 放一托 256 个
        helper.assertTrue(scale.insert(pallet(level, 256), false).isEmpty(), "放入 256 个的托");
        points.clear();
        scale.writeDataPoints(sink);
        helper.assertValueEqual(256L, points.get("count"), "count 应与登记簿一致");
        helper.assertValueEqual(256L, points.get("weight"), "weight（质量代理）目前取 count");

        // 与登记簿直接对照
        UUID id = PalletItem.palletId(scale.unit());
        PalletRecord record = PalletRegistry.get(level).get(id);
        helper.assertTrue(record != null, "登记簿应能查到该托");
        helper.assertValueEqual((long) record.count(), points.get("count"), "数据点应与登记簿 count 相等");
        helper.succeed();
    }
}
