package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.miniload.MiniLoadBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.minecraft.world.phys.AABB;

/**
 * S3：料箱穿梭库（miniload）验收。
 *
 * <p>覆盖：默认 1×8×4 = 32 只料箱、每箱 16 件；ItemHandler 入库跨箱拆分（20 = 16 + 4）；
 * 出库按距离优先跨箱拼满（5 = 4 + 1）并计步；ControlPoint 读数；存读档恢复料箱与标签。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class MiniLoadGameTests {
    private static final String TEMPLATE = "empty";

    public MiniLoadGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void miniload_shuttles_bins_and_persists(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.MINILOAD.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof MiniLoadBlockEntity, "料箱穿梭库方块实体应存在");
        MiniLoadBlockEntity be = (MiniLoadBlockEntity) level.getBlockEntity(abs);
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, abs, Direction.NORTH);
        helper.assertTrue(handler != null, "应暴露 ItemHandler 能力");
        helper.assertValueEqual(2, handler.getSlots(), "2 条巷道接口");
        helper.assertTrue(Math.abs(be.readControl("SLOTS") - 600.0) < 1e-9, "SLOTS=600");
        helper.assertTrue(Math.abs(be.readControl("BIN_CAPACITY") - 16.0) < 1e-9, "BIN_CAPACITY=16");
        helper.assertTrue(Math.abs(be.readControl("AISLES") - 2.0) < 1e-9, "AISLES=2");
        helper.assertTrue(Math.abs(be.readControl("BAYS") - 20.0) < 1e-9, "BAYS=20");
        helper.assertTrue(Math.abs(be.readControl("LEVELS") - 15.0) < 1e-9, "LEVELS=15");

        // 入库 20 件沙 → 拆成 16 + 4 两只料箱
        helper.assertTrue(handler.insertItem(0, new ItemStack(Items.SAND, 20), false).isEmpty(), "入库 20 沙全部收下");
        helper.assertValueEqual(2, be.miniload().occupied(), "占 2 只料箱");
        helper.assertValueEqual(16, be.miniload().bin(0, 0, 0).getCount(), "第一箱 16（巷道 0 原地）");
        helper.assertValueEqual(4, be.miniload().bin(1, 0, 0).getCount(), "第二箱 4（巷道 1 原地，距离 0 优先）");
        helper.assertTrue(Math.abs(be.readControl("OCCUPIED") - 2.0) < 1e-9, "OCCUPIED=2");
        helper.assertTrue(be.readControl("STEPS") > 0.0, "入库后计步 > 0");
        long stepsAfterInsert = be.miniload().totalSteps();

        // 异种物品进空箱，不混装
        helper.assertTrue(handler.insertItem(0, new ItemStack(Items.GRAVEL, 5), false).isEmpty(), "入库 5 砾石");
        helper.assertValueEqual(3, be.miniload().occupied(), "砾石占新料箱");
        helper.assertValueEqual(Items.SAND, be.miniload().bin(0, 0, 0).getItem(), "沙箱仍为沙");
        helper.assertValueEqual(Items.GRAVEL, be.miniload().bin(0, 0, 1).getItem(), "砾石进巷道 0 的下一空箱");

        // 出库 5 件沙：先取最近箱（巷道 1 的 4 件）再取 1 件，跨箱拼满
        long stepsBeforeExtract = be.miniload().totalSteps();
        ItemStack out = be.extract(s -> s.is(Items.SAND), 5, false);
        helper.assertValueEqual(5, out.getCount(), "跨箱取出 5 件沙");
        helper.assertTrue(be.miniload().bin(1, 0, 0).isEmpty(), "最近箱（巷道 1）被取空");
        helper.assertValueEqual(15, be.miniload().bin(0, 0, 0).getCount(), "原第一箱剩 15");
        helper.assertValueEqual(5, be.miniload().bin(0, 0, 1).getCount(), "砾石不受影响");
        helper.assertTrue(be.miniload().totalSteps() > stepsBeforeExtract, "出库计步");
        helper.assertTrue(be.miniload().totalSteps() > stepsAfterInsert, "累计步数继续增加");

        // 存读档
        be.setLabel("miniload-a");
        CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
        MiniLoadBlockEntity copy = new MiniLoadBlockEntity(abs, MiStorageBlocks.MINILOAD.get().defaultBlockState());
        copy.loadWithComponents(saved, level.registryAccess());
        helper.assertValueEqual("miniload-a", copy.label(), "读档保留标签");
        helper.assertValueEqual(2, copy.miniload().occupied(), "读档恢复 2 只料箱");
        helper.assertValueEqual(15, copy.miniload().bin(0, 0, 0).getCount(), "读档恢复沙 15");
        helper.assertValueEqual(5, copy.miniload().bin(0, 0, 1).getCount(), "读档恢复砾石 5");
        helper.assertTrue(copy.miniload().totalSteps() == 0L, "读档后步数归零");

        // 清空料箱：避免用例清理区域拆除控制器时把库存灌入全局掉落队列影响并发用例
        while (!be.extract(s -> true, 64, false).isEmpty()) {}

        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void miniload_item_handler_extract_respects_stack_limits(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.MINILOAD.get());
        BlockPos abs = helper.absolutePos(rel);
        MiniLoadBlockEntity be = (MiniLoadBlockEntity) level.getBlockEntity(abs);
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, abs, Direction.NORTH);
        helper.assertTrue(handler != null, "应暴露 ItemHandler 能力");

        // 100 沙跨多只料箱：单次能力取出不超过槽位上限 64
        helper.assertTrue(handler.insertItem(0, new ItemStack(Items.SAND, 100), false).isEmpty(), "入库 100 沙");
        ItemStack sandOut = handler.extractItem(0, 1000, false);
        helper.assertValueEqual(64, sandOut.getCount(), "单次取出不超过槽位上限 64");
        helper.assertValueEqual(36L, be.miniload().countItem(Items.SAND), "剩余 36 沙守恒");
        while (!handler.extractItem(0, 64, false).isEmpty()) {}

        // 末影珍珠（单堆 16）跨 4 只料箱：单次取出不超过 16
        helper.assertTrue(handler.insertItem(0, new ItemStack(Items.ENDER_PEARL, 64), false).isEmpty(),
                "入库 64 末影珍珠");
        ItemStack pearlOut = handler.extractItem(0, 1000, false);
        helper.assertValueEqual(16, pearlOut.getCount(), "单次取出不超过物品单堆上限 16");
        helper.assertValueEqual(48L, be.miniload().countItem(Items.ENDER_PEARL), "剩余 48 末影珍珠守恒");

        while (!be.extract(s -> true, 64, false).isEmpty()) {}
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void miniload_break_drops_inventory_conserved(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        BlockPos abs = helper.absolutePos(rel);
        // 清掉同格上一轮运行/并行用例残留的掉落物，保证计数确定
        DropProbe.take(level, abs, Items.SAND);
        DropProbe.take(level, abs, Items.GRAVEL);
        helper.setBlock(rel, MiStorageBlocks.MINILOAD.get());
        MiniLoadBlockEntity be = (MiniLoadBlockEntity) level.getBlockEntity(abs);
        helper.assertTrue(be.insert(new ItemStack(Items.SAND, 20), false).isEmpty(), "入库沙 20");
        helper.assertTrue(be.insert(new ItemStack(Items.GRAVEL, 5), false).isEmpty(), "入库砾石 5");

        helper.assertTrue(level.destroyBlock(abs, false), "拆除料箱穿梭库应成功");
        GametestWait.waitUntil(helper,
                () -> DropProbe.count(level, abs, Items.SAND) >= 20L
                        && DropProbe.count(level, abs, Items.GRAVEL) >= 5L, 100, () -> {
            // take：计数同时清掉本用例的掉落物，避免残留影响下次运行
            helper.assertValueEqual(20L, DropProbe.take(level, abs, Items.SAND), "拆除掉落沙 20");
            helper.assertValueEqual(5L, DropProbe.take(level, abs, Items.GRAVEL), "拆除掉落砾石 5");
            helper.succeed();
        });
    }
}
