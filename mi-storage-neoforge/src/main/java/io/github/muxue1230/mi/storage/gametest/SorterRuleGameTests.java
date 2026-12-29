package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sorter.SorterRuleHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * S1-2b：规则由「服务端 handler」设定 + roller→sorter→roller 真实推入链路。
 *
 * <p>界面那半（EditBox 输入）靠人工验收；这里覆盖服务端校验、路由、存档与链路守恒。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class SorterRuleGameTests {

    private static final String TEMPLATE = "empty";
    private static final int CHAIN_TICKS = 80;

    public SorterRuleGameTests() {}

    /** GameTest 世界跨运行持久化：同坐标残留的旧方块实体可能还压着上一轮的单元，先清掉再摆。 */
    private static void clearResidualUnit(GameTestHelper helper, BlockPos rel) {
        if (helper.getLevel().getBlockEntity(helper.absolutePos(rel)) instanceof RollerBlockEntity roller) {
            roller.extract(stack -> true, 1, false);
        } else if (helper.getLevel().getBlockEntity(helper.absolutePos(rel)) instanceof SorterBlockEntity sorter) {
            sorter.extract(stack -> true, 1, false);
        }
    }

    private static SorterBlockEntity placeSorter(GameTestHelper helper, BlockPos rel, Direction facing) {
        clearResidualUnit(helper, rel);
        BlockState state = MiStorageBlocks.SORTER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, facing);
        helper.setBlock(rel, state);
        if (helper.getLevel().getBlockEntity(helper.absolutePos(rel)) instanceof SorterBlockEntity s) {
            return s;
        }
        helper.fail("分拣器方块实体没创建出来");
        return null;
    }

    private static RollerBlockEntity placeRoller(GameTestHelper helper, BlockPos rel, Direction facing) {
        clearResidualUnit(helper, rel);
        BlockState state = MiStorageBlocks.ROLLER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, facing);
        helper.setBlock(rel, state);
        if (helper.getLevel().getBlockEntity(helper.absolutePos(rel)) instanceof RollerBlockEntity r) {
            return r;
        }
        helper.fail("辊筒方块实体没创建出来");
        return null;
    }

    private static ItemStack labelledPallet(ServerLevel level, String label, int count) {
        PalletRegistry registry = PalletRegistry.get(level);
        UUID id = registry.create(Items.IRON_INGOT, count, null);
        PalletRecord rec = registry.get(id);
        registry.update(id, new PalletRecord(rec.id(), rec.item(), rec.count(), label, rec.batch()));
        return PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
    }

    // ---------------- 1. 规则 payload 的 handler：校验 + 路由 + 存档 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void sorter_rule_payload_sets_and_routes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos sorterRel = new BlockPos(2, 1, 2);
        SorterBlockEntity sorter = placeSorter(helper, sorterRel, Direction.EAST);
        BlockPos sorterAbs = helper.absolutePos(sorterRel);
        RollerBlockEntity left = placeRoller(helper, new BlockPos(2, 1, 1), Direction.NORTH);
        RollerBlockEntity straight = placeRoller(helper, new BlockPos(3, 1, 2), Direction.EAST);

        // 服务端 handler 设 label 规则
        helper.assertTrue(SorterRuleHandler.apply(level, sorterAbs, SorterBlockEntity.FACE_LEFT, "label:COLD"),
                "合法 label 规则应被接受");
        helper.assertValueEqual("label:COLD", sorter.rule(SorterBlockEntity.FACE_LEFT), "规则应写入");

        // 非法规则被拒，旧规则保持不变
        helper.assertFalse(SorterRuleHandler.apply(level, sorterAbs, SorterBlockEntity.FACE_LEFT, "garbage"),
                "没有前缀的规则应被拒");
        helper.assertFalse(SorterRuleHandler.apply(level, sorterAbs, SorterBlockEntity.FACE_RIGHT,
                "item:minecraft:definitely_not_an_item"), "不存在的 item id 应被拒");
        helper.assertFalse(SorterRuleHandler.apply(level, sorterAbs, 7, "label:X"),
                "越界的 face 应被拒");
        String tooLong = "label:" + "X".repeat(SorterRuleHandler.MAX_RULE_LENGTH);
        helper.assertFalse(SorterRuleHandler.apply(level, sorterAbs, SorterBlockEntity.FACE_LEFT, tooLong),
                "超过长度上限的规则应被拒");
        helper.assertValueEqual("label:COLD", sorter.rule(SorterBlockEntity.FACE_LEFT),
                "被拒后旧规则必须保留");
        helper.assertValueEqual("", sorter.rule(SorterBlockEntity.FACE_RIGHT), "被拒的项不应写入");

        // 合法 item 规则也能设
        helper.assertTrue(SorterRuleHandler.apply(level, sorterAbs, SorterBlockEntity.FACE_RIGHT,
                "item:minecraft:iron_ingot"), "合法 item 规则应被接受");

        // 存档往返：存 → 清空内存 → 读回
        CompoundTag tag = sorter.saveWithFullMetadata(level.registryAccess());
        sorter.setRule(SorterBlockEntity.FACE_LEFT, "");
        sorter.loadWithComponents(tag, level.registryAccess());
        helper.assertValueEqual("label:COLD", sorter.rule(SorterBlockEntity.FACE_LEFT),
                "NBT 往返后 label 规则应恢复");
        helper.assertValueEqual("item:minecraft:iron_ingot", sorter.rule(SorterBlockEntity.FACE_RIGHT),
                "NBT 往返后 item 规则应恢复");

        // 客户端同步包（getUpdateTag）必须带上规则，否则 GUI 初始显示为空
        CompoundTag syncTag = sorter.getUpdateTag(level.registryAccess());
        SorterBlockEntity clientCopy = new SorterBlockEntity(sorter.getBlockPos(), sorter.getBlockState());
        clientCopy.loadWithComponents(syncTag, level.registryAccess());
        helper.assertValueEqual("label:COLD", clientCopy.rule(SorterBlockEntity.FACE_LEFT),
                "更新包应携带规则供客户端 GUI 显示");
        helper.assertValueEqual("item:minecraft:iron_ingot", clientCopy.rule(SorterBlockEntity.FACE_RIGHT),
                "更新包应携带右面规则");

        // 路由命中
        helper.assertTrue(sorter.insert(labelledPallet(level, "ZONE-COLD-9", 16), false).isEmpty(),
                "分拣器应接收整托");
        GametestWait.waitUntil(helper, () -> !left.isEmpty(), 200, () -> {
            helper.assertFalse(left.isEmpty(), "带 COLD 标签的托应走左面");
            helper.assertTrue(straight.isEmpty(), "直前不应收到");
            helper.assertTrue(sorter.isEmpty(), "分拣器应把单元交出去");
            helper.succeed();
        });
    }

    // ---------------- 2. roller → sorter → roller 真实链路 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public void sorter_chain_push_integration(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // 上游辊筒朝东 → 分拣器朝东 → 左面接辊筒
        RollerBlockEntity feed = placeRoller(helper, new BlockPos(1, 1, 2), Direction.EAST);
        BlockPos sorterRel = new BlockPos(2, 1, 2);
        SorterBlockEntity sorter = placeSorter(helper, sorterRel, Direction.EAST);
        RollerBlockEntity left = placeRoller(helper, new BlockPos(2, 1, 1), Direction.NORTH);
        RollerBlockEntity straight = placeRoller(helper, new BlockPos(3, 1, 2), Direction.EAST);

        helper.assertTrue(SorterRuleHandler.apply(level, helper.absolutePos(sorterRel),
                SorterBlockEntity.FACE_LEFT, "label:COLD"), "设置 label 规则");

        // 单元只放进上游辊筒 —— 之后全靠 tick 推
        helper.assertTrue(feed.insert(labelledPallet(level, "ZONE-COLD-2", 24), false).isEmpty(),
                "上游辊筒应接收整托");

        helper.runAfterDelay(CHAIN_TICKS, () -> {
            helper.assertTrue(feed.isEmpty(), "上游辊筒应已交出去");
            helper.assertTrue(sorter.isEmpty(), "分拣器应已交出去");
            helper.assertFalse(left.isEmpty(), "单元应经分拣器按规则落到左面辊筒");
            helper.assertTrue(straight.isEmpty(), "直前辊筒不应收到");
            helper.assertValueEqual(1, (feed.isEmpty() ? 0 : 1) + (sorter.isEmpty() ? 0 : 1)
                            + (left.isEmpty() ? 0 : 1) + (straight.isEmpty() ? 0 : 1),
                    "守恒：整个链路上仍只有 1 个单元");
            helper.succeed();
        });
    }
}
