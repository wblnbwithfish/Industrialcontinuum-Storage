package io.github.wblnn.mistorage.gametest;

import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.wblnn.mistorage.data.PalletRecord;
import io.github.wblnn.mistorage.data.PalletRegistry;
import io.github.wblnn.mistorage.neoforge.MiStorageBlocks;
import io.github.wblnn.mistorage.neoforge.net.SetSorterRulePayload;
import io.github.wblnn.mistorage.neoforge.pallet.PalletItem;
import io.github.wblnn.mistorage.neoforge.roller.RollerBlockEntity;
import io.github.wblnn.mistorage.neoforge.sorter.SorterBlockEntity;
import io.github.wblnn.mistorage.neoforge.sorter.SorterRuleHandler;
import io.github.wblnn.mistorage.neoforge.weigh.WeighScaleBlockEntity;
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
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.LinkedHashMap;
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
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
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
