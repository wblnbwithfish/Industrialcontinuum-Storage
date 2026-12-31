package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.yard.YardItemHandler;
import io.github.muxue1230.mi.storage.neoforge.yard.YardStakeBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** S1 散料堆场：标桩配对圈地（1 m³ = 4 堆）/ 顶倒侧铲 / 配对迁移与破坏掉落 / 存读档。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class YardGameTests {

    private static final String TEMPLATE = "empty";

    public YardGameTests() {}

    private static YardStakeBlockEntity placeStake(GameTestHelper helper, BlockPos rel) {
        helper.setBlock(rel, MiStorageBlocks.YARD_STAKE.get().defaultBlockState());
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof YardStakeBlockEntity, "堆场标桩方块实体应存在");
        return (YardStakeBlockEntity) level.getBlockEntity(abs);
    }

    // ---------------- 1. 配对圈地 + 容量 + 顶倒侧铲 + 守恒 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void yard_pairing_capacity_and_directions(GameTestHelper helper) {
        // 三个堆场用例用不同的相对高度：tryPair 只在同一水平面扫描（半径 64 格），
        // 而 GameTest 并行用例间距只有 42 格，同高会跨用例误配对。
        BlockPos relA = new BlockPos(1, 1, 1);
        BlockPos relB = new BlockPos(2, 1, 3);
        YardStakeBlockEntity a = placeStake(helper, relA);
        YardStakeBlockEntity b = placeStake(helper, relB);
        BlockPos absA = helper.absolutePos(relA);
        BlockPos absB = helper.absolutePos(relB);

        // 配对：A 坐标更小 → 主桩
        helper.assertValueEqual(absB, a.partner(), "A 应记录 B 为搭档");
        helper.assertValueEqual(absA, b.partner(), "B 应记录 A 为搭档");
        helper.assertTrue(a.isPaired() && b.isPaired(), "两根标桩都应处于配对态");
        helper.assertTrue(a.masterStake() == a, "A 应为规范主桩");
        helper.assertTrue(b.masterStake() == a, "B 应委托到主桩 A");

        // 2×3 = 6 m³ × 4 堆/m³ × 64 = 1536 个
        helper.assertValueEqual(6L, a.areaCubicMeters(), "2×3 = 6 m³");
        helper.assertValueEqual(6L * 4L * 64L, a.capacityItems(), "容量应为 6 m³ × 4 堆/m³");

        YardItemHandler aTop = new YardItemHandler(a, Direction.UP);
        YardItemHandler aSide = new YardItemHandler(a, Direction.NORTH);
        YardItemHandler bTop = new YardItemHandler(b, Direction.UP);
        YardItemHandler bSide = new YardItemHandler(b, Direction.EAST);

        // 从从桩顶面倒料，落到主桩存量
        helper.assertTrue(bTop.insertItem(0, new ItemStack(Items.SAND, 64), false).isEmpty(), "顶面应能倒料");
        helper.assertValueEqual(64L, a.items(), "从桩倒入应记在主桩上");
        helper.assertValueEqual(1L, a.stacks(), "64 个 = 1 堆");

        // 侧面/底面不能倒
        helper.assertValueEqual(64, aSide.insertItem(0, new ItemStack(Items.SAND, 64), false).getCount(),
                "侧面不应允许倒料");
        helper.assertValueEqual(64, new YardItemHandler(a, Direction.DOWN)
                .insertItem(0, new ItemStack(Items.SAND, 64), false).getCount(), "底面不应允许倒料");

        // 顶面/底面不能铲出；侧面能铲出
        helper.assertTrue(aTop.extractItem(0, 10, false).isEmpty(), "顶面不应允许出料");
        helper.assertTrue(new YardItemHandler(a, Direction.DOWN).extractItem(0, 10, false).isEmpty(),
                "底面不应允许出料");
        helper.assertValueEqual(64, aSide.extractItem(0, 64, true).getCount(), "模拟铲出应返回全部 64 个");
        helper.assertValueEqual(64L, a.items(), "模拟铲出不得改存量");

        ItemStack out = bSide.extractItem(0, 10, false);
        helper.assertValueEqual(10, out.getCount(), "从从桩侧面应能铲出 10 个");
        helper.assertTrue(out.is(Items.SAND), "铲出的应是沙");
        helper.assertValueEqual(54L, a.items(), "64 - 10 = 54");
        helper.assertValueEqual(64L, a.items() + out.getCount(), "守恒不变量");

        // 一堆场一料
        helper.assertValueEqual(64, aTop.insertItem(0, new ItemStack(Items.GRAVEL, 64), false).getCount(),
                "异种散料应整份退回");
        helper.assertTrue(a.storedItem() == Items.SAND, "堆场仍应是沙");
        helper.assertValueEqual(54L, a.items(), "异种退回后存量不变");

        // 容量满只收一部分
        helper.assertValueEqual(2000 - (1536 - 54),
                aTop.insertItem(0, new ItemStack(Items.SAND, 2000), false).getCount(),
                "超容量余量退回");
        helper.assertValueEqual(1536L, a.items(), "收满到容量上限");

        // ControlPoint：PLC 可按标签读堆场控制点
        a.setLabel("yard-a");
        helper.assertValueEqual("yard-a", a.label(), "堆场控制点标签");
        helper.assertTrue(Math.abs(a.readControl("AREA") - 6.0) < 1e-9, "AREA=6");
        helper.assertTrue(Math.abs(a.readControl("CAPACITY") - 1536.0) < 1e-9, "CAPACITY=1536");
        helper.assertTrue(Math.abs(a.readControl("ITEMS") - 1536.0) < 1e-9, "ITEMS=1536");
        helper.assertTrue(Math.abs(a.readControl("JAMMED")) < 1e-9, "未堵塞");
        // 能力路径单次出料不超过槽位上限 64（不能把整场 1536 沙塞进一个 ItemStack）
        ItemStack capped = aSide.extractItem(0, 1000, false);
        helper.assertValueEqual(64, capped.getCount(), "单次出料不超过槽位上限 64");
        helper.assertValueEqual(1536L - 64L, a.items(), "剩余存量守恒");
        // 清空堆场后应允许换装另一种散料（一堆场一料，换料需先清空）
        while (!a.extract(s -> true, 64, false).isEmpty()) {}
        helper.assertTrue(a.storedItem() == null, "清空后 storedItem 应归 null");
        helper.assertTrue(aTop.insertItem(0, new ItemStack(Items.GRAVEL, 32), false).isEmpty(),
                "清空后应可换装砾石");
        helper.assertTrue(a.storedItem() == Items.GRAVEL, "换料后应记录砾石");
        helper.assertValueEqual(32L, a.items(), "换料后存量 32");
        while (!a.extract(s -> true, 64, false).isEmpty()) {}
        helper.succeed();
    }

    // ---------------- 2. 单桩容量 / 配对迁移存量 / 破坏掉落 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void yard_pairing_moves_store_and_break_drops(GameTestHelper helper) {
        BlockPos relOld = new BlockPos(3, 11, 3);
        YardStakeBlockEntity old = placeStake(helper, relOld);
        helper.assertFalse(old.isPaired(), "单桩未配对");
        helper.assertValueEqual(1L, old.areaCubicMeters(), "单桩按 1 m³ 计");
        helper.assertValueEqual(1L * 4L * 64L, old.capacityItems(), "单桩容量 4 堆 = 256 个");

        YardItemHandler oldTop = new YardItemHandler(old, Direction.UP);
        helper.assertTrue(oldTop.insertItem(0, new ItemStack(Items.SAND, 100), false).isEmpty(), "单桩倒料");
        helper.assertValueEqual(100L, old.items(), "单桩存量 100");

        // 在更小 x 处放第二根 → 成为规范主桩，存量迁过去
        BlockPos relNew = new BlockPos(1, 11, 3);
        YardStakeBlockEntity fresh = placeStake(helper, relNew);
        BlockPos absOld = helper.absolutePos(relOld);
        BlockPos absNew = helper.absolutePos(relNew);
        helper.assertTrue(fresh.isPaired() && old.isPaired(), "两根标桩应配对");
        helper.assertTrue(fresh.masterStake() == fresh, "x 更小的新桩应为主桩");
        helper.assertValueEqual(absOld, fresh.partner(), "新主桩应记录旧桩");
        helper.assertValueEqual(100L, fresh.items(), "存量应迁移到新主桩");
        helper.assertValueEqual(3L, fresh.areaCubicMeters(), "1..3 共 3 格 → 3 m³");
        helper.assertValueEqual(3L * 4L * 64L, fresh.capacityItems(), "3 m³ 容量 768 个");
        helper.assertValueEqual(100L, old.items(), "从桩读取应委托到主桩");

        // 破坏从桩（旧桩）：存量全部掉落、主桩清空并解除配对
        ServerLevel level = helper.getLevel();
        helper.assertTrue(level.destroyBlock(absOld, false), "破坏从桩应成功");
        helper.assertValueEqual(0L, fresh.items(), "主桩存量应清空");
        helper.assertTrue(fresh.partner() == null, "主桩应解除配对");
        helper.assertValueEqual(1L, fresh.areaCubicMeters(), "解除配对后按单桩 1 m³ 计");
        // 掉落走 QueuedDrops 分 tick 生成：等存量全部出现后核对守恒
        GametestWait.waitUntil(helper, () -> {
            int dropped = 0;
            for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, new AABB(absOld).inflate(2.0))) {
                if (entity.getItem().is(Items.SAND)) {
                    dropped += entity.getItem().getCount();
                }
            }
            return dropped >= 100;
        }, 100, () -> {
            int dropped = 0;
            for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, new AABB(absOld).inflate(2.0))) {
                if (entity.getItem().is(Items.SAND)) {
                    dropped += entity.getItem().getCount();
                }
            }
            helper.assertValueEqual(100, dropped, "破坏标桩应掉落堆场全部存量（守恒）");
            helper.succeed();
        });
    }

    // ---------------- 3. 存读档一致 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void yard_save_load_restores_items_and_partner(GameTestHelper helper) {
        BlockPos relA = new BlockPos(1, 21, 1);
        BlockPos relB = new BlockPos(2, 21, 2);
        YardStakeBlockEntity a = placeStake(helper, relA);
        placeStake(helper, relB);
        BlockPos absA = helper.absolutePos(relA);
        BlockPos absB = helper.absolutePos(relB);

        helper.assertTrue(new YardItemHandler(a, Direction.UP)
                .insertItem(0, new ItemStack(Items.SAND, 128), false).isEmpty(), "倒入 128 个沙");
        helper.assertValueEqual(128L, a.items(), "配对后 2×2 = 4 m³，容量足够");

        CompoundTag tag = a.saveWithFullMetadata(helper.getLevel().registryAccess());
        YardStakeBlockEntity copy = new YardStakeBlockEntity(absA, helper.getLevel().getBlockState(absA));
        copy.loadWithComponents(tag, helper.getLevel().registryAccess());

        helper.assertValueEqual(128L, copy.items(), "读档后存量一致");
        helper.assertTrue(copy.storedItem() == Items.SAND, "读档后物料一致");
        helper.assertValueEqual(2L, copy.stacks(), "128 个 = 2 堆");
        helper.assertValueEqual(absB, copy.partner(), "读档后搭档坐标一致");
        helper.assertTrue(copy.extract(s -> true, 64, false).getCount() == 64, "读档后可正常出料");
        // 清空堆场：避免用例清理区域拆除标桩时把存量灌入全局掉落队列影响并发用例
        while (!a.extract(s -> true, 64, false).isEmpty()) {}
        helper.succeed();
    }
}
