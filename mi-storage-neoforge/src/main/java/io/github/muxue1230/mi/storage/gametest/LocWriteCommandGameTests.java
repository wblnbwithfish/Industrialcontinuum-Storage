package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.plc.PlcApi;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.logic.Asrs;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import io.github.muxue1230.mi.storage.plc.LocPutCommand;
import io.github.muxue1230.mi.storage.plc.LocTakeCommand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.List;

/**
 * S2b：LOC_* 写指令（loc_put / loc_take）世界内执行 + 存储事件推送验收。
 *
 * <p>覆盖：注册；货架宿主按标签写入/取出并实时改库存；SIMULATE 不改库存不推事件；
 * 取出超量返回部分与 leftover；工业箱（原版 Container）目标可写可读；
 * 不可写目标 FAILED；真实写入/取出经写侧句柄推 STORE / RETRIEVE 事件；
 * 驶入式货架能力写入/取出也推事件。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class LocWriteCommandGameTests {
    private static final String TEMPLATE = "empty";

    public LocWriteCommandGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void loc_put_take_write_and_fire_storage_events(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PlcApi plc = MiApi.plc();
        helper.assertTrue(plc != null, "Core 未安装，MiApi.plc() 为 null");
        helper.assertTrue(plc.command(LocPutCommand.ID).isPresent(), "loc_put 应注册");
        helper.assertTrue(plc.command(LocTakeCommand.ID).isPresent(), "loc_take 应注册");
        helper.assertTrue(MiApi.storage() != null, "MiApi.storage() 应可用");

        List<StorageEvent> events = new ArrayList<>();
        StorageEvent.Listener listener = events::add;
        MiApi.storage().addListener(listener);
        try {
            // 真实货架宿主：铁 1500，标签 rack-w
            BlockPos hostRel = new BlockPos(2, 1, 2);
            helper.setBlock(hostRel, MiStorageBlocks.RACK_CONTROLLER.get());
            BlockPos hostAbs = helper.absolutePos(hostRel);
            helper.assertTrue(level.getBlockEntity(hostAbs) instanceof RackControllerBlockEntity, "货架控制器方块实体应存在");
            RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(hostAbs);
            helper.assertTrue(host.storage().insert(new ItemStack(Items.IRON_INGOT, 1500), false).isEmpty(), "铁应入库");
            host.setLabel("rack-w");
            events.clear();

            LocPutCommand put = new LocPutCommand();
            LocTakeCommand take = new LocTakeCommand();
            LocCommandGameTests.StubPlcContext ctx = new LocCommandGameTests.StubPlcContext(level, hostAbs);

            // loc_put：按标签向货架写入 100 金
            CompoundTag putArgs = new CompoundTag();
            putArgs.putString("ITEM", "minecraft:gold_ingot");
            putArgs.putInt("QTY", 100);
            putArgs.putString("LABEL", "rack-w");
            CompoundTag out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, put.execute(ctx, putArgs, out), "loc_put 应完成");
            helper.assertValueEqual(1, out.getInt("ok"), "全部入库 ok=1");
            helper.assertValueEqual(100, out.getInt("inserted"), "入库 100");
            helper.assertValueEqual(0, out.getInt("leftover"), "无剩余");
            helper.assertValueEqual(100L, host.storage().summary().count(Items.GOLD_INGOT), "货架金 100");
            long storedGold = events.stream()
                    .filter(e -> e.kind() == StorageEvent.Kind.STORE
                            && hostAbs.equals(e.warehouse()) && e.stack().is(Items.GOLD_INGOT))
                    .mapToLong(e -> e.stack().getCount())
                    .sum();
            helper.assertValueEqual(100L, storedGold,
                    "写入应推 STORE 事件（warehouse=控制器坐标，金合计 100；100 会按整堆 64 + 36 分批）");

            // SIMULATE：试算不改库存、不推事件
            events.clear();
            CompoundTag simArgs = new CompoundTag();
            simArgs.putString("ITEM", "minecraft:gold_ingot");
            simArgs.putInt("QTY", 50);
            simArgs.putString("LABEL", "rack-w");
            simArgs.putInt("SIMULATE", 1);
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, put.execute(ctx, simArgs, out), "模拟入库应完成");
            helper.assertValueEqual(50, out.getInt("inserted"), "模拟可入库 50");
            helper.assertValueEqual(1, out.getInt("ok"), "模拟 ok=1");
            helper.assertValueEqual(100L, host.storage().summary().count(Items.GOLD_INGOT), "模拟不改库存");
            helper.assertTrue(events.isEmpty(), "模拟不推事件");

            // loc_take：取出 200 铁 → 货架剩 1300，推 RETRIEVE
            CompoundTag takeArgs = new CompoundTag();
            takeArgs.putString("ITEM", "minecraft:iron_ingot");
            takeArgs.putInt("QTY", 200);
            takeArgs.putString("LABEL", "rack-w");
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, take.execute(ctx, takeArgs, out), "loc_take 应完成");
            helper.assertValueEqual(1, out.getInt("ok"), "取满 ok=1");
            helper.assertValueEqual(200, out.getInt("taken"), "取出 200");
            helper.assertValueEqual(0, out.getInt("leftover"), "无剩余");
            helper.assertValueEqual(1300L, host.storage().summary().count(Items.IRON_INGOT), "货架铁剩 1300");
            long takenIron = events.stream()
                    .filter(e -> e.kind() == StorageEvent.Kind.RETRIEVE
                            && hostAbs.equals(e.warehouse()) && e.stack().is(Items.IRON_INGOT))
                    .mapToLong(e -> e.stack().getCount())
                    .sum();
            helper.assertValueEqual(200L, takenIron, "取出应推 RETRIEVE 事件（铁合计 200）");

            // SIMULATE 超量取出：按真实可用量报 taken，不循环重复计入同一批库存
            events.clear();
            CompoundTag simTakeArgs = new CompoundTag();
            simTakeArgs.putString("ITEM", "minecraft:iron_ingot");
            simTakeArgs.putInt("QTY", 2000);
            simTakeArgs.putString("LABEL", "rack-w");
            simTakeArgs.putInt("SIMULATE", 1);
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, take.execute(ctx, simTakeArgs, out), "模拟超量取出应完成");
            helper.assertValueEqual(0, out.getInt("ok"), "库存不足模拟 ok=0");
            helper.assertValueEqual(1300, out.getInt("taken"), "模拟只报真实可用 1300");
            helper.assertValueEqual(700, out.getInt("leftover"), "模拟余量 700");
            helper.assertValueEqual(1300L, host.storage().summary().count(Items.IRON_INGOT), "模拟取出不改库存");
            helper.assertTrue(events.isEmpty(), "模拟取出不推事件");

            // loc_take 超量：取尽现有 1300，ok=0，leftover=86999
            events.clear();
            takeArgs.putInt("QTY", 99999);
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, take.execute(ctx, takeArgs, out), "超量取出也应完成");
            helper.assertValueEqual(0, out.getInt("ok"), "未取满 ok=0");
            helper.assertValueEqual(1300, out.getInt("taken"), "取尽 1300");
            helper.assertValueEqual(98699, out.getInt("leftover"), "剩余需求 99999 - 1300 = 98699");
            helper.assertValueEqual(0L, host.storage().summary().count(Items.IRON_INGOT), "铁已取空");
            long drainedIron = events.stream()
                    .filter(e -> e.kind() == StorageEvent.Kind.RETRIEVE
                            && hostAbs.equals(e.warehouse()) && e.stack().is(Items.IRON_INGOT))
                    .mapToLong(e -> e.stack().getCount())
                    .sum();
            helper.assertValueEqual(1300L, drainedIron, "超量取出推 RETRIEVE 事件（铁合计 1300）");

            // 原版 Container 目标（工业箱）：按坐标写入/取出
            BlockPos crateRel = new BlockPos(4, 1, 2);
            helper.setBlock(crateRel, MiStorageBlocks.CRATE_IRON.get());
            BlockPos crateAbs = helper.absolutePos(crateRel);
            helper.assertTrue(level.getBlockEntity(crateAbs) instanceof Container, "工业箱应为 Container");
            Container crate = (Container) level.getBlockEntity(crateAbs);
            events.clear();
            CompoundTag cratePut = new CompoundTag();
            cratePut.putString("ITEM", "minecraft:sand");
            cratePut.putInt("QTY", 10);
            cratePut.putInt("x", crateAbs.getX());
            cratePut.putInt("y", crateAbs.getY());
            cratePut.putInt("z", crateAbs.getZ());
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, put.execute(ctx, cratePut, out), "容器入库应完成");
            helper.assertValueEqual(10, out.getInt("inserted"), "工业箱入库 10 沙");
            helper.assertValueEqual(1, out.getInt("ok"), "工业箱入库 ok=1");
            int crateSand = 0;
            for (int i = 0; i < crate.getContainerSize(); i++) {
                ItemStack slotStack = crate.getItem(i);
                if (slotStack.is(Items.SAND)) {
                    crateSand += slotStack.getCount();
                }
            }
            helper.assertValueEqual(10, crateSand, "工业箱实际有 10 沙");
            helper.assertTrue(events.stream().anyMatch(e -> e.kind() == StorageEvent.Kind.STORE
                            && crateAbs.equals(e.warehouse()) && e.stack().is(Items.SAND) && e.stack().getCount() == 10),
                    "容器写入推 STORE 事件");

            // 容器 SIMULATE 超量取出：只报现有 10，不改容器
            events.clear();
            CompoundTag simCrateTake = new CompoundTag();
            simCrateTake.putString("ITEM", "minecraft:sand");
            simCrateTake.putInt("QTY", 20);
            simCrateTake.putInt("SIMULATE", 1);
            simCrateTake.putInt("x", crateAbs.getX());
            simCrateTake.putInt("y", crateAbs.getY());
            simCrateTake.putInt("z", crateAbs.getZ());
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, take.execute(ctx, simCrateTake, out), "容器模拟取出应完成");
            helper.assertValueEqual(0, out.getInt("ok"), "容器库存不足模拟 ok=0");
            helper.assertValueEqual(10, out.getInt("taken"), "容器模拟只报现有 10");
            helper.assertValueEqual(10, out.getInt("leftover"), "容器模拟余量 10");
            helper.assertTrue(events.isEmpty(), "容器模拟不推事件");

            events.clear();
            CompoundTag crateTake = new CompoundTag();
            crateTake.putString("ITEM", "minecraft:sand");
            crateTake.putInt("QTY", 10);
            crateTake.putInt("x", crateAbs.getX());
            crateTake.putInt("y", crateAbs.getY());
            crateTake.putInt("z", crateAbs.getZ());
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, take.execute(ctx, crateTake, out), "容器出库应完成");
            helper.assertValueEqual(10, out.getInt("taken"), "工业箱取出 10 沙");
            helper.assertValueEqual(1, out.getInt("ok"), "工业箱出库 ok=1");
            helper.assertTrue(crate.isEmpty(), "工业箱已空");
            helper.assertTrue(events.stream().anyMatch(e -> e.kind() == StorageEvent.Kind.RETRIEVE
                            && crateAbs.equals(e.warehouse()) && e.stack().is(Items.SAND) && e.stack().getCount() == 10),
                    "容器取出推 RETRIEVE 事件");

            // 容器 SIMULATE 容量不足：只剩 32 空位时写 100 沙 → 只报 32，不改容器
            for (int i = 0; i < crate.getContainerSize(); i++) {
                crate.setItem(i, new ItemStack(Items.SAND, 64));
            }
            crate.setItem(crate.getContainerSize() - 1, new ItemStack(Items.SAND, 32));
            events.clear();
            CompoundTag simCratePut = new CompoundTag();
            simCratePut.putString("ITEM", "minecraft:sand");
            simCratePut.putInt("QTY", 100);
            simCratePut.putInt("SIMULATE", 1);
            simCratePut.putInt("x", crateAbs.getX());
            simCratePut.putInt("y", crateAbs.getY());
            simCratePut.putInt("z", crateAbs.getZ());
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, put.execute(ctx, simCratePut, out), "容器满箱模拟入库应完成");
            helper.assertValueEqual(0, out.getInt("ok"), "容器容量不足模拟 ok=0");
            helper.assertValueEqual(32, out.getInt("inserted"), "容器模拟只报真实空位 32");
            helper.assertValueEqual(68, out.getInt("leftover"), "容器模拟余量 68");
            helper.assertValueEqual(32, crate.getItem(crate.getContainerSize() - 1).getCount(), "模拟不改容器");
            helper.assertTrue(events.isEmpty(), "容器模拟入库不推事件");
            crate.clearContent();

            // 不可写目标（普通石头）→ FAILED + error
            BlockPos stoneRel = new BlockPos(2, 1, 4);
            helper.setBlock(stoneRel, Blocks.STONE);
            BlockPos stoneAbs = helper.absolutePos(stoneRel);
            CompoundTag badArgs = new CompoundTag();
            badArgs.putString("ITEM", "minecraft:sand");
            badArgs.putInt("QTY", 1);
            badArgs.putInt("x", stoneAbs.getX());
            badArgs.putInt("y", stoneAbs.getY());
            badArgs.putInt("z", stoneAbs.getZ());
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.FAILED, put.execute(ctx, badArgs, out), "不可写目标应失败");
            helper.assertTrue(out.getString("error").contains("目标不可写入"), "错误信息应说明目标不可写");

            // 驶入式货架能力写入/取出也推存储事件
            BlockPos rackRel = new BlockPos(4, 1, 4);
            helper.setBlock(rackRel, MiStorageBlocks.DRIVE_IN_RACK.get());
            BlockPos rackAbs = helper.absolutePos(rackRel);
            IItemHandler rackHandler = level.getCapability(Capabilities.ItemHandler.BLOCK, rackAbs, Direction.UP);
            helper.assertTrue(rackHandler != null, "驶入式货架应暴露 ItemHandler 能力");
            events.clear();
            helper.assertTrue(rackHandler.insertItem(0, new ItemStack(Items.DIRT, 1), false).isEmpty(), "驶入式货架入库");
            helper.assertTrue(events.stream().anyMatch(e -> e.kind() == StorageEvent.Kind.STORE
                            && rackAbs.equals(e.warehouse()) && e.stack().is(Items.DIRT) && e.stack().getCount() == 1),
                    "驶入式货架入库推 STORE 事件");
            events.clear();
            ItemStack dirt = rackHandler.extractItem(0, 1, false);
            helper.assertValueEqual(Items.DIRT, dirt.getItem(), "驶入式货架取出土");
            helper.assertTrue(events.stream().anyMatch(e -> e.kind() == StorageEvent.Kind.RETRIEVE
                            && rackAbs.equals(e.warehouse()) && e.stack().is(Items.DIRT) && e.stack().getCount() == 1),
                    "驶入式货架取出推 RETRIEVE 事件");

            host.storage().drain();
        } finally {
            MiApi.storage().removeListener(listener);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void loc_take_worn_asrs_simulate_matches_execute(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos asrsRel = new BlockPos(2, 1, 2);
        helper.setBlock(asrsRel, MiStorageBlocks.ASRS_SINGLE.get());
        BlockPos asrsAbs = helper.absolutePos(asrsRel);
        helper.assertTrue(level.getBlockEntity(asrsAbs) instanceof AsrsBlockEntity, "AS/RS 方块实体应存在");
        AsrsBlockEntity be = (AsrsBlockEntity) level.getBlockEntity(asrsAbs);

        try {
            helper.assertTrue(be.insert(new ItemStack(Items.IRON_INGOT, 32), false).isEmpty(), "入库 32 铁");
            be.asrs().setWearSteps(Asrs.WEAR_CAPACITY_STEPS);
            helper.assertTrue(be.asrs().wornOut(), "AS/RS 应处于磨完状态");

            LocTakeCommand take = new LocTakeCommand();
            LocCommandGameTests.StubPlcContext ctx = new LocCommandGameTests.StubPlcContext(level, asrsAbs);

            // 场景 A：仅库位有货（出库暂存为空）→ SIMULATE=1 与 SIMULATE=0 均返回 0
            CompoundTag simRackOnly = new CompoundTag();
            simRackOnly.putString("ITEM", "minecraft:iron_ingot");
            simRackOnly.putInt("QTY", 10);
            simRackOnly.putInt("SIMULATE", 1);
            simRackOnly.putInt("x", asrsAbs.getX());
            simRackOnly.putInt("y", asrsAbs.getY());
            simRackOnly.putInt("z", asrsAbs.getZ());
            CompoundTag out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, take.execute(ctx, simRackOnly, out),
                    "磨完 AS/RS 模拟出库应完成");
            helper.assertValueEqual(0, out.getInt("ok"), "磨完库位不可取 ok=0");
            helper.assertValueEqual(0, out.getInt("taken"), "磨完库位模拟 taken=0");
            helper.assertValueEqual(10, out.getInt("leftover"), "磨完库位模拟 leftover=10");

            CompoundTag execRackOnly = simRackOnly.copy();
            execRackOnly.putInt("SIMULATE", 0);
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, take.execute(ctx, execRackOnly, out),
                    "磨完 AS/RS 真实出库应完成");
            helper.assertValueEqual(0, out.getInt("ok"), "磨完库位真实不可取 ok=0");
            helper.assertValueEqual(0, out.getInt("taken"), "磨完库位真实 taken=0");
            helper.assertValueEqual(10, out.getInt("leftover"), "磨完库位真实 leftover=10");
            helper.assertValueEqual(32L, be.countItem(Items.IRON_INGOT), "库位 32 铁未动");

            // 场景 B：出库暂存有 5 铁 → SIMULATE=1 与 SIMULATE=0 均只取暂存的 5 铁
            be.asrs().restoreOutput(new ItemStack(Items.IRON_INGOT, 5));
            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, take.execute(ctx, simRackOnly, out),
                    "含暂存磨完模拟出库应完成");
            helper.assertValueEqual(0, out.getInt("ok"), "仅暂存 5 < 10 时 ok=0");
            helper.assertValueEqual(5, out.getInt("taken"), "模拟只报暂存 5");
            helper.assertValueEqual(5, out.getInt("leftover"), "模拟余量 5");
            helper.assertValueEqual(5, be.asrs().output().getCount(), "模拟不改暂存");

            out = new CompoundTag();
            helper.assertValueEqual(PlcCommand.Status.DONE, take.execute(ctx, execRackOnly, out),
                    "含暂存磨完真实出库应完成");
            helper.assertValueEqual(0, out.getInt("ok"), "仅取暂存 5 < 10 时 ok=0");
            helper.assertValueEqual(5, out.getInt("taken"), "真实只取出暂存 5");
            helper.assertValueEqual(5, out.getInt("leftover"), "真实余量 5");
            helper.assertTrue(be.asrs().outputEmpty(), "暂存已取空");
            helper.assertValueEqual(32L, be.countItem(Items.IRON_INGOT), "库位 32 铁仍未动");
        } finally {
            be.cancelQueue();
            be.asrs().clear();
            helper.setBlock(asrsRel, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }
}
