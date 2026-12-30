package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.logic.Asrs;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlockEntity;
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

import java.util.List;

/**
 * S3：立体仓库（AS/RS）验收。
 *
 * <p>覆盖：单深 64 库位 / 双深 128 库位；ItemHandler 能力存取；双深优先后排、取后排倒库且前排保持；
 * ControlPoint 读数（SLOTS/OCCUPIED/FREE/LANES/BAYS/LEVELS/DEEP/STEPS）；存读档恢复库位与标签。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class AsrsGameTests {
    private static final String TEMPLATE = "empty";

    public AsrsGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void asrs_single_and_double_schedule_stacker_crane(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 单深
        BlockPos singleRel = new BlockPos(2, 1, 2);
        helper.setBlock(singleRel, MiStorageBlocks.ASRS_SINGLE.get());
        BlockPos singleAbs = helper.absolutePos(singleRel);
        helper.assertTrue(level.getBlockEntity(singleAbs) instanceof AsrsBlockEntity, "单深立体仓库方块实体应存在");
        AsrsBlockEntity single = (AsrsBlockEntity) level.getBlockEntity(singleAbs);
        IItemHandler singleHandler = level.getCapability(Capabilities.ItemHandler.BLOCK, singleAbs, Direction.NORTH);
        helper.assertTrue(singleHandler != null, "应暴露 ItemHandler 能力");
        helper.assertValueEqual(2, singleHandler.getSlots(), "2 条巷道接口");
        helper.assertTrue(Math.abs(single.readControl("SLOTS") - 1000.0) < 1e-9, "单深 SLOTS=1000");
        helper.assertTrue(Math.abs(single.readControl("DEEP") - 1.0) < 1e-9, "单深 DEEP=1");
        helper.assertTrue(Math.abs(single.readControl("LANES") - 2.0) < 1e-9, "LANES=2");
        helper.assertTrue(Math.abs(single.readControl("BAYS") - 20.0) < 1e-9, "BAYS=20");
        helper.assertTrue(Math.abs(single.readControl("LEVELS") - 25.0) < 1e-9, "LEVELS=25");

        helper.assertTrue(singleHandler.insertItem(0, new ItemStack(Items.IRON_INGOT, 10), false).isEmpty(), "单深入库 10 铁");
        helper.assertTrue(Math.abs(single.readControl("OCCUPIED") - 1.0) < 1e-9, "单深 OCCUPIED=1");
        helper.assertTrue(single.readControl("STEPS") > 0.0, "入库后堆垛机步数 > 0");
        helper.assertValueEqual(4, singleHandler.extractItem(0, 4, false).getCount(), "取出 4 铁");
        helper.assertValueEqual(6, singleHandler.extractItem(0, 100, false).getCount(), "再取剩余 6 铁");
        helper.assertTrue(Math.abs(single.readControl("OCCUPIED")) < 1e-9, "取空后 OCCUPIED=0");

        // 双深（放在 y=5，避免跨出 1..5 水平边界）
        BlockPos doubleRel = new BlockPos(2, 5, 2);
        helper.setBlock(doubleRel, MiStorageBlocks.ASRS_DOUBLE.get());
        BlockPos doubleAbs = helper.absolutePos(doubleRel);
        helper.assertTrue(level.getBlockEntity(doubleAbs) instanceof AsrsBlockEntity, "双深立体仓库方块实体应存在");
        AsrsBlockEntity dbl = (AsrsBlockEntity) level.getBlockEntity(doubleAbs);
        IItemHandler doubleHandler = level.getCapability(Capabilities.ItemHandler.BLOCK, doubleAbs, Direction.UP);
        helper.assertTrue(doubleHandler != null, "双深应暴露 ItemHandler 能力");
        helper.assertTrue(Math.abs(dbl.readControl("SLOTS") - 2000.0) < 1e-9, "双深 SLOTS=2000");
        helper.assertTrue(Math.abs(dbl.readControl("DEEP") - 2.0) < 1e-9, "双深 DEEP=2");

        helper.assertTrue(doubleHandler.insertItem(0, new ItemStack(Items.SAND, 1), false).isEmpty(), "双深入库沙");
        helper.assertTrue(doubleHandler.insertItem(0, new ItemStack(Items.GRAVEL, 1), false).isEmpty(), "双深入库砾石");
        helper.assertValueEqual(2, dbl.asrs().occupied(), "双深占 2 库位");
        helper.assertValueEqual(Items.SAND, dbl.asrs().slot(0, 0, 0, 1).getItem(), "第一托在后排");
        helper.assertValueEqual(Items.GRAVEL, dbl.asrs().slot(0, 0, 0, 0).getItem(), "第二托在前排");

        // 按过滤取后排沙：前排砾石需倒库，取出后前排保持
        long stepsBefore = dbl.asrs().totalSteps();
        ItemStack sand = dbl.extract(s -> s.is(Items.SAND), 1, false);
        helper.assertValueEqual(Items.SAND, sand.getItem(), "取出后排沙");
        helper.assertValueEqual(Items.GRAVEL, dbl.asrs().slot(0, 0, 0, 0).getItem(), "倒库后前排砾石仍在");
        helper.assertValueEqual(1, dbl.asrs().occupied(), "剩 1 托");
        helper.assertTrue(dbl.asrs().totalSteps() >= stepsBefore + 3, "倒库至少多计 2 步（共 3 步）");

        // 磨损：每次真实存取 +1，模拟不计；WearView.Provider 暴露堆垛机磨损
        helper.assertTrue(dbl.asrs().wearSteps() > 0L, "真实操作累计磨损");
        long wearBeforeSim = dbl.asrs().wearSteps();
        dbl.insert(new ItemStack(Items.DIRT, 1), true);
        helper.assertTrue(dbl.asrs().wearSteps() == wearBeforeSim, "模拟不计磨损");
        helper.assertTrue(Math.abs(dbl.readControl("WEAR_STEPS") - (double) dbl.asrs().wearSteps()) < 1e-9,
                "ControlPoint WEAR_STEPS");
        helper.assertTrue(dbl.readControl("WEAR_REMAINING") > 0.999 && dbl.readControl("WEAR_REMAINING") <= 1.0,
                "新机磨损剩余接近 1");
        helper.assertValueEqual(1, dbl.wearParts().size(), "1 个磨损部件（堆垛机）");
        helper.assertValueEqual("stacker", dbl.wearParts().get(0).name(), "磨损部件名 stacker");
        helper.assertTrue(dbl.wearParts().get(0).capacity() == Asrs.WEAR_CAPACITY_STEPS, "磨损容量");
        helper.assertTrue(dbl.wearParts().get(0).damage() == dbl.asrs().wearSteps(), "磨损值=累计操作次数");

        // 存读档
        dbl.setLabel("asrs-double");
        CompoundTag saved = dbl.saveWithFullMetadata(level.registryAccess());
        AsrsBlockEntity copy = new AsrsBlockEntity(doubleAbs, MiStorageBlocks.ASRS_DOUBLE.get().defaultBlockState());
        copy.loadWithComponents(saved, level.registryAccess());
        helper.assertValueEqual("asrs-double", copy.label(), "读档保留标签");
        helper.assertValueEqual(1, copy.asrs().occupied(), "读档恢复 1 托");
        helper.assertValueEqual(Items.GRAVEL, copy.asrs().slot(0, 0, 0, 0).getItem(), "读档恢复前排砾石");
        helper.assertTrue(copy.asrs().totalSteps() == 0L, "读档后堆垛机步数归零");
        helper.assertTrue(copy.asrs().wearSteps() == dbl.asrs().wearSteps(), "读档保留磨损累计");

        // 清空库位：避免用例清理区域拆除控制器时把库存灌入全局掉落队列影响并发用例
        while (!single.extract(s -> true, 64, false).isEmpty()) {}
        while (!dbl.extract(s -> true, 64, false).isEmpty()) {}

        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void asrs_fifo_queue_processes_tasks_and_keeps_output(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.ASRS_SINGLE.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof AsrsBlockEntity, "单深立体仓库方块实体应存在");
        AsrsBlockEntity be = (AsrsBlockEntity) level.getBlockEntity(abs);

        java.util.List<io.github.muxue1230.mi.api.storage.StorageEvent> events = new java.util.ArrayList<>();
        io.github.muxue1230.mi.api.storage.StorageEvent.Listener listener = events::add;
        io.github.muxue1230.mi.api.MiApi.storage().addListener(listener);
        try {
            events.clear();

            // 入队两个入库任务（FIFO，≤16），每 tick 处理一个
            helper.assertTrue(be.queueStore(new ItemStack(Items.SAND, 3)), "入队沙 3");
            helper.assertTrue(be.queueStore(new ItemStack(Items.GRAVEL, 2)), "入队砾石 2");
            helper.assertTrue(Math.abs(be.readControl("QUEUE") - 2.0) < 1e-9, "QUEUE=2");
            helper.assertTrue(Math.abs(be.readControl("QUEUE_CAPACITY") - 16.0) < 1e-9, "QUEUE_CAPACITY=16");

            helper.runAfterDelay(4, () -> {
                try {
                    helper.assertTrue(Math.abs(be.readControl("QUEUE")) < 1e-9, "队列已清空");
                    helper.assertTrue(Math.abs(be.readControl("OCCUPIED") - 2.0) < 1e-9, "两托已入库");
                    helper.assertTrue(Math.abs(be.readControl("TASKS_DONE") - 2.0) < 1e-9, "完成 2 个任务");
                    helper.assertValueEqual(3, be.count(s -> s.is(Items.SAND)), "库内沙 3");
                    helper.assertValueEqual(2, be.count(s -> s.is(Items.GRAVEL)), "库内砾石 2");
                    long queuedStores = events.stream()
                            .filter(e -> e.kind() == io.github.muxue1230.mi.api.storage.StorageEvent.Kind.STORE
                                    && abs.equals(e.warehouse()))
                            .mapToLong(e -> e.stack().getCount()).sum();
                    helper.assertValueEqual(5L, queuedStores, "队列入库任务应推 STORE 事件合计 5（仓库坐标=控制器）");

                    // 出库任务：产物进暂存，经 extract 取出；随后入队一个待处理任务并校验存读档
                    events.clear();
                    helper.assertTrue(be.queueExtract(new ItemStack(Items.SAND, 2), 2), "入队出库沙 2");
                    helper.runAfterDelay(3, () -> {
                        try {
                            helper.assertTrue(Math.abs(be.readControl("OUTPUT") - 2.0) < 1e-9, "暂存 2 沙");
                            helper.assertTrue(Math.abs(be.readControl("TASKS_DONE") - 3.0) < 1e-9, "完成 3 个任务");
                            helper.assertTrue(be.queueStore(new ItemStack(Items.DIRT, 4)), "入队待处理入库任务");

                            CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
                            AsrsBlockEntity copy = new AsrsBlockEntity(abs, MiStorageBlocks.ASRS_SINGLE.get().defaultBlockState());
                            copy.loadWithComponents(saved, level.registryAccess());
                            helper.assertValueEqual(1, copy.asrs().queueSize(), "读档恢复队列 1 个任务");
                            helper.assertValueEqual(Items.DIRT, copy.asrs().peekTask().stack().getItem(), "读档恢复队首物品");
                            helper.assertValueEqual(2, copy.asrs().output().getCount(), "读档恢复出库暂存 2 沙");
                            helper.assertTrue(copy.asrs().completedTasks() == 3L, "读档保留完成计数");

                            ItemStack out = be.extract(s -> s.is(Items.SAND), 2, false);
                            helper.assertValueEqual(2, out.getCount(), "从暂存取出 2 沙");
                            long retrieves = events.stream()
                                    .filter(e -> e.kind() == io.github.muxue1230.mi.api.storage.StorageEvent.Kind.RETRIEVE
                                            && abs.equals(e.warehouse())
                                            && e.stack().is(Items.SAND))
                                    .mapToLong(e -> e.stack().getCount()).sum();
                            helper.assertValueEqual(2L, retrieves, "从出库暂存取货应推 RETRIEVE 2 沙");
                            helper.assertTrue(Math.abs(be.readControl("OUTPUT")) < 1e-9, "暂存清空");
                            helper.assertValueEqual(1, be.count(s -> s.is(Items.SAND)), "库位剩 1 沙");
                            helper.assertValueEqual(2, be.count(s -> s.is(Items.GRAVEL)), "砾石仍 2");
                            // 清空库位与待处理队列，避免用例清理区域时污染全局掉落队列
                            while (be.asrs().queueSize() > 0) {
                                be.asrs().tickTasks();
                            }
                            while (!be.extract(s -> true, 64, false).isEmpty()) {}
                            helper.succeed();
                        } finally {
                            io.github.muxue1230.mi.api.MiApi.storage().removeListener(listener);
                        }
                    });
                } catch (Throwable t) {
                    io.github.muxue1230.mi.api.MiApi.storage().removeListener(listener);
                    throw t;
                }
            });
        } catch (Throwable t) {
            io.github.muxue1230.mi.api.MiApi.storage().removeListener(listener);
            throw t;
        }
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void asrs_break_drops_inventory_conserved(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.ASRS_SINGLE.get());
        BlockPos abs = helper.absolutePos(rel);
        AsrsBlockEntity be = (AsrsBlockEntity) level.getBlockEntity(abs);
        helper.assertTrue(be.insert(new ItemStack(Items.SAND, 5), false).isEmpty(), "入库沙 5");
        helper.assertTrue(be.insert(new ItemStack(Items.GRAVEL, 3), false).isEmpty(), "入库砾石 3");

        helper.assertTrue(level.destroyBlock(abs, false), "拆除立体仓库应成功");
        GametestWait.waitUntil(helper,
                () -> DropProbe.count(level, abs, Items.SAND) >= 5L
                        && DropProbe.count(level, abs, Items.GRAVEL) >= 3L, 100, () -> {
            helper.assertValueEqual(5L, DropProbe.take(level, abs, Items.SAND), "拆除掉落沙 5");
            helper.assertValueEqual(3L, DropProbe.take(level, abs, Items.GRAVEL), "拆除掉落砾石 3");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void asrs_cancel_queue_returns_held_goods(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.ASRS_SINGLE.get());
        BlockPos abs = helper.absolutePos(rel);
        AsrsBlockEntity be = (AsrsBlockEntity) level.getBlockEntity(abs);

        // 同一 tick 内入队两个 STORE 后立即取消：未处理任务持有的货物原样返还
        helper.assertTrue(be.queueStore(new ItemStack(Items.SAND, 3)), "入队沙 3");
        helper.assertTrue(be.queueStore(new ItemStack(Items.GRAVEL, 2)), "入队砾石 2");
        helper.assertTrue(Math.abs(be.readControl("QUEUE") - 2.0) < 1e-9, "QUEUE=2");
        List<ItemStack> held = be.cancelQueue();
        helper.assertValueEqual(2, held.size(), "取消返回 2 堆");
        helper.assertValueEqual(Items.SAND, held.get(0).getItem(), "FIFO 先返还沙");
        helper.assertValueEqual(3, held.get(0).getCount(), "沙 3");
        helper.assertValueEqual(Items.GRAVEL, held.get(1).getItem(), "再返还砾石");
        helper.assertValueEqual(2, held.get(1).getCount(), "砾石 2");
        helper.assertTrue(Math.abs(be.readControl("QUEUE")) < 1e-9, "取消后队列清空");
        helper.assertTrue(Math.abs(be.readControl("OCCUPIED")) < 1e-9, "取消不改库位");

        // 返还货物重新入库：守恒
        for (ItemStack stack : held) {
            helper.assertTrue(be.insert(stack.copy(), false).isEmpty(), "返还货物可重新入库");
        }
        helper.assertValueEqual(2, be.asrs().occupied(), "重新入库 2 托");
        helper.assertValueEqual(3, be.count(s -> s.is(Items.SAND)), "库内沙 3");
        helper.assertValueEqual(2, be.count(s -> s.is(Items.GRAVEL)), "库内砾石 2");

        // 出库暂存同样被取消并返还：再存沙 2，入队出库任务，执行进暂存后取消
        helper.assertTrue(be.insert(new ItemStack(Items.SAND, 2), false).isEmpty(), "再入库沙 2");
        helper.assertTrue(be.queueExtract(new ItemStack(Items.SAND, 2), 2), "入队出库沙 2");
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(Math.abs(be.readControl("OUTPUT") - 2.0) < 1e-9, "出库产物进暂存");
            List<ItemStack> cancelled = be.cancelQueue();
            helper.assertValueEqual(1, cancelled.size(), "取消返还暂存 1 堆");
            helper.assertValueEqual(Items.SAND, cancelled.get(0).getItem(), "暂存为沙");
            helper.assertValueEqual(2, cancelled.get(0).getCount(), "暂存沙 2");
            helper.assertTrue(Math.abs(be.readControl("OUTPUT")) < 1e-9, "取消后暂存清空");
            // 清空库位：避免用例清理区域拆除控制器时把库存灌入全局掉落队列影响并发用例
            while (!be.extract(s -> true, 64, false).isEmpty()) {}
            helper.succeed();
        });
    }
}
