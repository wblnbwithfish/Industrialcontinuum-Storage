package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * S1-2 分拣器：标签路由 / 物品路由 / 无匹配走默认 / 守恒。
 *
 * <p>朝向 EAST 时：直前=EAST、左=NORTH、右=SOUTH。每个输出面在测试里都接一个空辊筒，
 * 用它「是否收到」来判断路由结果。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class SorterGameTests {

    private static final String TEMPLATE = "empty";
    private static final int TRAVEL_TICKS = 30;

    public SorterGameTests() {}

    private static SorterBlockEntity placeSorter(GameTestHelper helper, BlockPos rel, Direction facing) {
        BlockState state = MiStorageBlocks.SORTER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, facing);
        helper.setBlock(rel, state);
        BlockPos abs = helper.absolutePos(rel);
        if (helper.getLevel().getBlockEntity(abs) instanceof SorterBlockEntity sorter) {
            return sorter;
        }
        helper.fail("分拣器方块实体没创建出来");
        return null;
    }

    private static RollerBlockEntity placeRoller(GameTestHelper helper, BlockPos rel, Direction facing) {
        BlockState state = MiStorageBlocks.ROLLER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, facing);
        helper.setBlock(rel, state);
        BlockPos abs = helper.absolutePos(rel);
        if (helper.getLevel().getBlockEntity(abs) instanceof RollerBlockEntity roller) {
            return roller;
        }
        helper.fail("辊筒方块实体没创建出来");
        return null;
    }

    /** 造一托带标签的铁，返回物品堆。 */
    private static ItemStack labelledPallet(ServerLevel level, String label, int count) {
        PalletRegistry registry = PalletRegistry.get(level);
        UUID id = registry.create(Items.IRON_INGOT, count, null);
        var record = registry.get(id);
        registry.update(id, new io.github.muxue1230.mi.storage.data.PalletRecord(
                record.id(), record.item(), record.count(), label, record.batch()));
        return PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
    }

    private static ItemStack plainPallet(ServerLevel level, int count) {
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, count, null);
        return PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
    }

    // ---------------- 1. 标签路由 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void sorter_routes_by_label(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SorterBlockEntity sorter = placeSorter(helper, new BlockPos(2, 1, 2), Direction.EAST);
        RollerBlockEntity straight = placeRoller(helper, new BlockPos(3, 1, 2), Direction.EAST);
        RollerBlockEntity left = placeRoller(helper, new BlockPos(2, 1, 1), Direction.NORTH);
        RollerBlockEntity right = placeRoller(helper, new BlockPos(2, 1, 3), Direction.SOUTH);

        sorter.setRule(SorterBlockEntity.FACE_LEFT, "label:COLD");
        helper.assertTrue(sorter.insert(labelledPallet(level, "ZONE-COLD-1", 16), false).isEmpty(),
                "分拣器应接收整托");

        GametestWait.waitUntil(helper, () -> !left.isEmpty(), 200, () -> {
            helper.assertFalse(left.isEmpty(), "带 COLD 标签的托应走左面");
            helper.assertTrue(straight.isEmpty(), "直前不应收到");
            helper.assertTrue(right.isEmpty(), "右面不应收到");
            helper.assertTrue(sorter.isEmpty(), "分拣器应把单元交出去");
            helper.succeed();
        });
    }

    // ---------------- 2. 物品路由 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void sorter_routes_by_item(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SorterBlockEntity sorter = placeSorter(helper, new BlockPos(2, 1, 2), Direction.EAST);
        RollerBlockEntity straight = placeRoller(helper, new BlockPos(3, 1, 2), Direction.EAST);
        RollerBlockEntity left = placeRoller(helper, new BlockPos(2, 1, 1), Direction.NORTH);
        RollerBlockEntity right = placeRoller(helper, new BlockPos(2, 1, 3), Direction.SOUTH);

        sorter.setRule(SorterBlockEntity.FACE_RIGHT, "item:minecraft:iron_ingot");
        helper.assertTrue(sorter.insert(plainPallet(level, 8), false).isEmpty(), "分拣器应接收整托");

        helper.runAfterDelay(TRAVEL_TICKS, () -> {
            helper.assertFalse(right.isEmpty(), "iron_ingot 的托应走右面");
            helper.assertTrue(straight.isEmpty(), "直前不应收到");
            helper.assertTrue(left.isEmpty(), "左面不应收到");
            helper.succeed();
        });
    }

    // ---------------- 3. 无匹配走默认（直前） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void sorter_falls_back_to_straight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SorterBlockEntity sorter = placeSorter(helper, new BlockPos(2, 1, 2), Direction.EAST);
        RollerBlockEntity straight = placeRoller(helper, new BlockPos(3, 1, 2), Direction.EAST);
        RollerBlockEntity left = placeRoller(helper, new BlockPos(2, 1, 1), Direction.NORTH);
        RollerBlockEntity right = placeRoller(helper, new BlockPos(2, 1, 3), Direction.SOUTH);

        // 规则存在但不匹配这托
        sorter.setRule(SorterBlockEntity.FACE_LEFT, "label:NOPE");
        sorter.setRule(SorterBlockEntity.FACE_RIGHT, "item:minecraft:gold_ingot");
        helper.assertValueEqual(SorterBlockEntity.FACE_STRAIGHT,
                sorter.routeFace(PalletRegistry.get(level).get(PalletItem.palletId(plainPallet(level, 4)))),
                "无命中应评估为直前");

        helper.assertTrue(sorter.insert(plainPallet(level, 4), false).isEmpty(), "分拣器应接收整托");

        helper.runAfterDelay(TRAVEL_TICKS, () -> {
            helper.assertFalse(straight.isEmpty(), "无匹配应走直前");
            helper.assertTrue(left.isEmpty(), "左面不应收到");
            helper.assertTrue(right.isEmpty(), "右面不应收到");
            helper.succeed();
        });
    }

    // ---------------- 4. 守恒：目标面满则 hold 不丢 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void sorter_holds_when_target_full(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SorterBlockEntity sorter = placeSorter(helper, new BlockPos(2, 1, 2), Direction.EAST);
        RollerBlockEntity straight = placeRoller(helper, new BlockPos(3, 1, 2), Direction.EAST);

        // 先把直前占满
        helper.assertTrue(straight.insert(plainPallet(level, 5), false).isEmpty(), "直前辊筒先占住");
        helper.assertTrue(sorter.insert(plainPallet(level, 6), false).isEmpty(), "分拣器收第二个单元");

        GametestWait.waitUntil(helper, () -> sorter.progress() >= 1.0D, 200, () -> {
            helper.assertFalse(sorter.isEmpty(), "目标面满时分拣器应 hold 住单元（不丢）");
            helper.assertFalse(straight.isEmpty(), "直前辊筒保持原有单元");
            helper.assertValueEqual(1.0D, sorter.progress(), "progress 应封顶 1.0");
            helper.assertValueEqual(2, (sorter.isEmpty() ? 0 : 1) + (straight.isEmpty() ? 0 : 1),
                    "守恒：两个单元仍在分拣器与辊筒上");
            helper.succeed();
        });
    }
}
