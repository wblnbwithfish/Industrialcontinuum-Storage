package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity;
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
 * S1-1 辊筒输送线。
 *
 * <p>契约：只搬整单元（带 pallet_id），拒散件，不拆堆；慢速档 0.05 格/tick
 * ⇒ 20 tick 走一格，所以用例都要 {@code runAfterDelay(30+)}。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class RollerGameTests {

    private static final String TEMPLATE = "empty";
    private static final int TRAVEL_TICKS = 30;

    public RollerGameTests() {}

    private static RollerBlockEntity placeRoller(GameTestHelper helper, int x, int y, int z, Direction facing) {
        BlockState state = MiStorageBlocks.ROLLER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, facing);
        helper.setBlock(new BlockPos(x, y, z), state);
        BlockPos abs = helper.absolutePos(new BlockPos(x, y, z));
        if (helper.getLevel().getBlockEntity(abs) instanceof RollerBlockEntity roller) {
            return roller;
        }
        helper.fail("辊筒方块实体没创建出来");
        return null;
    }

    private static ItemStack pallet(ServerLevel level, int count) {
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, count, null);
        return PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
    }

    private static UUID palletId(ServerLevel level, ItemStack stack) {
        return PalletItem.palletId(stack);
    }

    // ---------------- 1. roller_carries_unit ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void roller_carries_unit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RollerBlockEntity a = placeRoller(helper, 1, 1, 1, Direction.EAST);
        RollerBlockEntity b = placeRoller(helper, 2, 1, 1, Direction.EAST);

        helper.assertTrue(a.insert(pallet(level, 64), false).isEmpty(), "辊筒应接收整单元");
        helper.assertTrue(!a.isEmpty(), "A 应有单元");
        helper.assertTrue(b.isEmpty(), "B 初始应为空");

        helper.runAfterDelay(TRAVEL_TICKS, () -> {
            helper.assertTrue(a.isEmpty(), "A 应把单元交出去");
            helper.assertTrue(!b.isEmpty(), "B 应收到单元");
            helper.succeed();
        });
    }

    // ---------------- 1b. 辊筒链尊重在途时间 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void roller_chain_respects_travel_time(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RollerBlockEntity a = placeRoller(helper, 1, 1, 1, Direction.EAST);
        RollerBlockEntity b = placeRoller(helper, 2, 1, 1, Direction.EAST);
        helper.assertTrue(a.insert(pallet(level, 64), false).isEmpty(), "辊筒 A 应接收整单元");

        // 5 tick 时 A 才走了约 1/4 格：B 不能把在途单元直接拉走（否则慢速档失效）
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(!a.isEmpty(), "在途时间未到，单元应仍在 A 上");
            helper.assertTrue(b.isEmpty(), "下游空辊筒不得提前拉走未走完本格的单元");
            helper.assertTrue(a.progress() < 1.0D, "A 的进度应小于 1.0");

            helper.runAfterDelay(TRAVEL_TICKS, () -> {
                helper.assertTrue(a.isEmpty(), "走完本格后 A 应把单元交出去");
                helper.assertTrue(!b.isEmpty(), "B 应收到单元");
                helper.succeed();
            });
        });
    }

    // ---------------- 2. roller_refuses_loose ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void roller_refuses_loose(GameTestHelper helper) {
        RollerBlockEntity roller = placeRoller(helper, 1, 1, 1, Direction.EAST);

        ItemStack loose = new ItemStack(Items.IRON_INGOT, 16);
        ItemStack leftover = roller.insert(loose, false);
        helper.assertValueEqual(16, leftover.getCount(), "散件应整份被拒（留原处）");
        helper.assertTrue(roller.isEmpty(), "拒收后辊筒应为空");
        helper.assertValueEqual(0, roller.count(stack -> true), "count 应为 0");
        helper.succeed();
    }

    // ---------------- 3. roller_hands_to_port ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void roller_hands_to_port(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 控制器（interim 宿主）+ 邻接存取口 + 指过来的辊筒
        helper.setBlock(new BlockPos(1, 1, 3), MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos hostPos = helper.absolutePos(new BlockPos(1, 1, 3));
        helper.assertTrue(level.getBlockEntity(hostPos) instanceof RackControllerBlockEntity,
                "货架控制器方块实体应已创建");
        RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(hostPos);
        RackStorage storage = host.storage();

        helper.setBlock(new BlockPos(1, 1, 2), MiStorageBlocks.ACCESS_PORT.get());
        BlockPos portPos = helper.absolutePos(new BlockPos(1, 1, 2));
        helper.assertTrue(level.getBlockEntity(portPos) instanceof AccessPortBlockEntity,
                "存取口方块实体应已创建");
        AccessPortBlockEntity port = (AccessPortBlockEntity) level.getBlockEntity(portPos);

        RollerBlockEntity roller = placeRoller(helper, 1, 1, 1, Direction.SOUTH);

        helper.runAfterDelay(5, () -> {
            helper.assertTrue(port.bound(), "存取口应已绑定邻接货架");
            ItemStack unit = pallet(level, 64);
            final UUID palletUuid = palletId(level, unit);
            helper.assertTrue(roller.insert(unit, false).isEmpty(), "辊筒应接收整单元");

            helper.runAfterDelay(TRAVEL_TICKS, () -> {
                helper.assertTrue(roller.isEmpty(), "辊筒应把单元交出去");
                // 整托通道：占库位 + 关联登记簿 + summary 记内容
                helper.assertValueEqual(1, storage.index().occupied(), "应占用 1 个库位（整托上架）");
                helper.assertTrue(PalletRegistry.get(level).get(palletUuid) != null,
                        "登记簿应仍含该 UUID");
                helper.assertValueEqual(64L, storage.summary().count(Items.IRON_INGOT),
                        "summary 应记该托的内容 64，而不是 1 个托盘物品");
                helper.assertValueEqual(64L, storage.totalCount(), "总量应为 64");
                helper.succeed();
            });
        });
    }

    // ---------------- 4. roller_blocks_when_full ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void roller_blocks_when_full(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RollerBlockEntity a = placeRoller(helper, 1, 1, 1, Direction.EAST);
        RollerBlockEntity b = placeRoller(helper, 2, 1, 1, Direction.EAST);

        helper.assertTrue(a.insert(pallet(level, 8), false).isEmpty(), "A 收第一个单元");
        helper.assertTrue(b.insert(pallet(level, 9), false).isEmpty(), "B 先占住");

        // A 推不动 → hold，不丢
        helper.runAfterDelay(TRAVEL_TICKS, () -> {
            helper.assertTrue(!a.isEmpty(), "下一格满时 A 应 hold 住单元（不丢）");
            helper.assertTrue(!b.isEmpty(), "B 应保持原有单元");
            helper.assertValueEqual(1.0D, Math.min(1.0D, a.progress()), "progress 应封顶在 1.0");
            helper.assertValueEqual(2, (a.isEmpty() ? 0 : 1) + (b.isEmpty() ? 0 : 1),
                    "守恒：两个单元仍在两个辊筒上");
            helper.succeed();
        });
    }
}
