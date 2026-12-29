package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.lanerack.LaneRackBlockEntity;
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
 * S2a：驶入式 / 重力货架验收。
 *
 * <p>覆盖：驶入式（LIFO）后进先出；重力式（FIFO）先进先出；4 巷道 × 深度 8 = 32 库位容量上限；
 * ItemHandler 能力（每条巷道一个槽位）；ControlPoint 读数；存读档恢复巷道顺序与标签。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class LaneRackGameTests {
    private static final String TEMPLATE = "empty";

    public LaneRackGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void drive_in_rack_is_lifo_and_caps_at_32_slots(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.DRIVE_IN_RACK.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof LaneRackBlockEntity, "驶入式货架方块实体应存在");
        LaneRackBlockEntity be = (LaneRackBlockEntity) level.getBlockEntity(abs);
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, abs, Direction.NORTH);
        helper.assertTrue(handler != null, "应暴露 ItemHandler 能力");

        helper.assertValueEqual(4, handler.getSlots(), "4 条巷道（每巷道 1 槽位）");
        helper.assertValueEqual(32, be.rack().slots(), "4×8=32 库位");
        helper.assertTrue(Math.abs(be.readControl("MODE")) < 1e-9, "驶入式 MODE=0（LIFO）");
        helper.assertTrue(Math.abs(be.readControl("LANES") - 4.0) < 1e-9, "LANES=4");
        helper.assertTrue(Math.abs(be.readControl("DEPTH") - 8.0) < 1e-9, "DEPTH=8");

        // 同一巷道连入三托：后进先出
        helper.assertTrue(handler.insertItem(0, new ItemStack(Items.SAND, 1), false).isEmpty(), "入沙");
        helper.assertTrue(handler.insertItem(0, new ItemStack(Items.GRAVEL, 1), false).isEmpty(), "入砾石");
        helper.assertTrue(handler.insertItem(0, new ItemStack(Items.DIRT, 1), false).isEmpty(), "入土");
        helper.assertTrue(Math.abs(be.readControl("OCCUPIED") - 3.0) < 1e-9, "OCCUPIED=3");
        helper.assertTrue(Math.abs(be.readControl("FREE") - 29.0) < 1e-9, "FREE=29");
        helper.assertValueEqual(Items.DIRT, handler.getStackInSlot(0).getItem(), "巷道队首是最后进的土");

        ItemStack first = handler.extractItem(0, 1, false);
        helper.assertValueEqual(Items.DIRT, first.getItem(), "驶入式后进先出：先出土");
        ItemStack second = handler.extractItem(0, 1, false);
        helper.assertValueEqual(Items.GRAVEL, second.getItem(), "再出砾石");
        ItemStack third = handler.extractItem(0, 1, false);
        helper.assertValueEqual(Items.SAND, third.getItem(), "最后出沙");
        helper.assertTrue(handler.extractItem(0, 1, false).isEmpty(), "空巷道取不出东西");

        // 填满 32 库位：4 巷道 × 深度 8，第 33 托拒收
        for (int i = 0; i < 32; i++) {
            helper.assertTrue(handler.insertItem(0, new ItemStack(Items.COBBLESTONE, 1), false).isEmpty(),
                    "第 " + i + " 托应入位");
        }
        helper.assertTrue(Math.abs(be.readControl("OCCUPIED") - 32.0) < 1e-9, "OCCUPIED=32");
        helper.assertTrue(Math.abs(be.readControl("FREE")) < 1e-9, "FREE=0");
        ItemStack overflow = handler.insertItem(0, new ItemStack(Items.GOLD_INGOT, 1), false);
        helper.assertValueEqual(1, overflow.getCount(), "满架拒收第 33 托");

        // 清空货架：避免用例清理区域拆除控制器时把库存灌入全局掉落队列影响并发用例
        while (!be.extract(s -> true, 64, false).isEmpty()) {}

        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void lane_rack_break_drops_inventory_conserved(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.DRIVE_IN_RACK.get());
        BlockPos abs = helper.absolutePos(rel);
        LaneRackBlockEntity be = (LaneRackBlockEntity) level.getBlockEntity(abs);
        helper.assertTrue(be.insert(new ItemStack(Items.SAND, 2), false).isEmpty(), "入库沙 2");
        helper.assertTrue(be.insert(new ItemStack(Items.GRAVEL, 1), false).isEmpty(), "入库砾石 1");

        helper.assertTrue(level.destroyBlock(abs, false), "拆除驶入式货架应成功");
        GametestWait.waitUntil(helper,
                () -> DropProbe.count(level, abs, Items.SAND) >= 2L
                        && DropProbe.count(level, abs, Items.GRAVEL) >= 1L, 100, () -> {
            helper.assertValueEqual(2L, DropProbe.count(level, abs, Items.SAND), "拆除掉落沙 2");
            helper.assertValueEqual(1L, DropProbe.count(level, abs, Items.GRAVEL), "拆除掉落砾石 1");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void gravity_rack_is_fifo_and_persists_order(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(8, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.GRAVITY_RACK.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof LaneRackBlockEntity, "重力货架方块实体应存在");
        LaneRackBlockEntity be = (LaneRackBlockEntity) level.getBlockEntity(abs);
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, abs, Direction.UP);
        helper.assertTrue(handler != null, "应暴露 ItemHandler 能力");
        helper.assertTrue(Math.abs(be.readControl("MODE") - 1.0) < 1e-9, "重力式 MODE=1（FIFO）");

        // 先进先出：沙(2) → 砾石(1) → 土(1)
        helper.assertTrue(handler.insertItem(0, new ItemStack(Items.SAND, 2), false).isEmpty(), "入沙 2");
        helper.assertTrue(handler.insertItem(0, new ItemStack(Items.GRAVEL, 1), false).isEmpty(), "入砾石");
        helper.assertTrue(handler.insertItem(0, new ItemStack(Items.DIRT, 1), false).isEmpty(), "入土");
        be.setLabel("gravity-a");

        ItemStack preview = handler.extractItem(0, 2, true);
        helper.assertValueEqual(2, preview.getCount(), "模拟取货 2");
        helper.assertValueEqual(Items.SAND, preview.getItem(), "模拟取货不改存量且为最先进的沙");
        helper.assertTrue(Math.abs(be.readControl("OCCUPIED") - 3.0) < 1e-9, "模拟后仍 OCCUPIED=3");

        // 存读档：按巷道顺序恢复（含数量）
        CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
        LaneRackBlockEntity copy = new LaneRackBlockEntity(abs, MiStorageBlocks.GRAVITY_RACK.get().defaultBlockState());
        copy.loadWithComponents(saved, level.registryAccess());
        helper.assertValueEqual("gravity-a", copy.label(), "读档保留标签");
        helper.assertValueEqual(3, copy.rack().occupied(), "读档恢复 3 托");
        helper.assertTrue(copy.count(s -> s.is(Items.SAND)) == 2, "读档恢复沙数量 2");

        ItemStack first = handler.extractItem(0, 2, false);
        helper.assertValueEqual(Items.SAND, first.getItem(), "重力式先进先出：先出沙");
        helper.assertValueEqual(2, first.getCount(), "整堆取出沙 2");
        ItemStack second = handler.extractItem(0, 1, false);
        helper.assertValueEqual(Items.GRAVEL, second.getItem(), "再出砾石");
        ItemStack third = handler.extractItem(0, 1, false);
        helper.assertValueEqual(Items.DIRT, third.getItem(), "最后出土");
        helper.assertTrue(be.rack().isEmpty(), "原方块取完后空架");

        // 读档副本同样保持 FIFO 顺序
        ItemStack copyFirst = copy.extract(s -> true, 2, false);
        helper.assertValueEqual(Items.SAND, copyFirst.getItem(), "读档副本先出沙");
        helper.assertValueEqual(2, copyFirst.getCount(), "读档副本沙数量 2");
        ItemStack copySecond = copy.extract(s -> true, 1, false);
        helper.assertValueEqual(Items.GRAVEL, copySecond.getItem(), "读档副本按 FIFO 先出砾石");
        ItemStack copyThird = copy.extract(s -> true, 1, false);
        helper.assertValueEqual(Items.DIRT, copyThird.getItem(), "读档副本最后出土");
        helper.assertTrue(copy.rack().isEmpty(), "读档副本取完后空架");

        helper.succeed();
    }
}
