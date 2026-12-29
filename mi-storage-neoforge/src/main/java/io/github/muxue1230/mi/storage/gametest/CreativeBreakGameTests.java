package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.block.CrateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.lanerack.LaneRackBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.miniload.MiniLoadBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.silo.SiloBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * 玩家破坏语义：工业箱 / 码垛机 / 货架控制器在创造模式破坏不掉内容（标记已处理，
 * 避免 onRemove 兜底再掉）；生存模式仍正常掉落。
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class CreativeBreakGameTests {
    private static final String TEMPLATE = "empty";

    public CreativeBreakGameTests() {}

    private static void breakAsPlayer(GameTestHelper helper, BlockPos rel, Player player) {
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(rel);
        BlockState state = level.getBlockState(abs);
        state.getBlock().playerWillDestroy(level, abs, state, player);
        level.removeBlock(abs, false);
    }

    private static long countNear(GameTestHelper helper, BlockPos origin, Item item) {
        // 只扫本格 1 格内，避免并行用例的掉落物串区
        return DropProbe.take(helper.getLevel(), helper.absolutePos(origin), item);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void creative_break_no_contents_for_crate_machine_rack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 工业箱（创造）：64 铁
        BlockPos crateRel = new BlockPos(2, 1, 2);
        helper.setBlock(crateRel, MiStorageBlocks.CRATE_IRON.get());
        CrateBlockEntity crate = (CrateBlockEntity) level.getBlockEntity(helper.absolutePos(crateRel));
        crate.setItem(0, new ItemStack(Items.IRON_INGOT, 64));

        // 码垛机（创造）：64 金
        BlockPos machineRel = new BlockPos(4, 1, 2);
        helper.setBlock(machineRel, MiStorageBlocks.PALLETIZER.get());
        PalletMachineBlockEntity machine =
                (PalletMachineBlockEntity) level.getBlockEntity(helper.absolutePos(machineRel));
        machine.setItem(0, new ItemStack(Items.GOLD_INGOT, 64));

        // 货架控制器（创造）：32 铜
        BlockPos rackRel = new BlockPos(2, 1, 4);
        helper.setBlock(rackRel, MiStorageBlocks.RACK_CONTROLLER.get());
        RackControllerBlockEntity rack =
                (RackControllerBlockEntity) level.getBlockEntity(helper.absolutePos(rackRel));
        helper.assertTrue(rack.insert(new ItemStack(Items.COPPER_INGOT, 32), false).isEmpty(), "货架入库铜 32");

        // 生存对照：16 绿宝石应正常掉落
        BlockPos survivalRel = new BlockPos(4, 1, 4);
        helper.setBlock(survivalRel, MiStorageBlocks.CRATE_IRON.get());
        CrateBlockEntity survivalCrate = (CrateBlockEntity) level.getBlockEntity(helper.absolutePos(survivalRel));
        survivalCrate.setItem(0, new ItemStack(Items.EMERALD, 16));

        Player creative = helper.makeMockPlayer(GameType.CREATIVE);
        creative.getAbilities().instabuild = true;
        helper.assertTrue(creative.isCreative(), "mock 玩家应为创造模式");
        breakAsPlayer(helper, crateRel, creative);
        breakAsPlayer(helper, machineRel, creative);
        breakAsPlayer(helper, rackRel, creative);

        Player survival = helper.makeMockPlayer(GameType.SURVIVAL);
        survival.getAbilities().instabuild = false;
        helper.assertFalse(survival.isCreative(), "mock 玩家不应是创造模式");
        breakAsPlayer(helper, survivalRel, survival);

        // 掉落走 QueuedDrops 分 tick 生成；条件等待生存掉落到位后再断言创造侧为 0
        // 注意：轮询条件用只读的 DropProbe.count，countNear 会 take 清空掉落物
        GametestWait.waitUntil(helper,
                () -> DropProbe.count(helper.getLevel(), helper.absolutePos(survivalRel), Items.EMERALD) >= 16L,
                100, () -> {
            helper.assertValueEqual(0L, countNear(helper, crateRel, Items.IRON_INGOT),
                    "创造破坏工业箱不应掉内容");
            helper.assertValueEqual(0L, countNear(helper, machineRel, Items.GOLD_INGOT),
                    "创造破坏码垛机不应掉内容");
            helper.assertValueEqual(0L, countNear(helper, rackRel, Items.COPPER_INGOT),
                    "创造破坏货架不应掉内容");
            helper.assertValueEqual(0L, countNear(helper, rackRel, MiStorageBlocks.PALLET_ITEM.get()),
                    "创造破坏货架不应掉托盘");
            helper.assertValueEqual(16L, countNear(helper, survivalRel, Items.EMERALD),
                    "生存破坏工业箱应掉落 16 绿宝石");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void creative_break_no_contents_for_storage_hosts_and_units(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 相对坐标全部 ≤5：empty 模板 1x1x1 的并行格间距只有 6，rel≥6 会踩进右侧邻居格里
        // （此前 siloRel=(7,1,1) 与邻居用例的方块/掉落物重叠，导致并行抖动）
        BlockPos asrsRel = new BlockPos(1, 1, 1);
        helper.setBlock(asrsRel, MiStorageBlocks.ASRS_SINGLE.get());
        AsrsBlockEntity asrs = (AsrsBlockEntity) level.getBlockEntity(helper.absolutePos(asrsRel));
        helper.assertTrue(asrs.insert(new ItemStack(Items.IRON_INGOT, 8), false).isEmpty(), "立体仓库入库 8 铁");

        BlockPos miniloadRel = new BlockPos(3, 1, 1);
        helper.setBlock(miniloadRel, MiStorageBlocks.MINILOAD.get());
        MiniLoadBlockEntity miniload =
                (MiniLoadBlockEntity) level.getBlockEntity(helper.absolutePos(miniloadRel));
        helper.assertTrue(miniload.insert(new ItemStack(Items.GOLD_INGOT, 8), false).isEmpty(),
                "料箱穿梭库入库 8 金");

        BlockPos laneRel = new BlockPos(5, 1, 1);
        helper.setBlock(laneRel, MiStorageBlocks.DRIVE_IN_RACK.get());
        LaneRackBlockEntity lane = (LaneRackBlockEntity) level.getBlockEntity(helper.absolutePos(laneRel));
        helper.assertTrue(lane.insert(new ItemStack(Items.COPPER_INGOT, 8), false).isEmpty(),
                "驶入式货架入库 8 铜");

        BlockPos siloRel = new BlockPos(1, 1, 3);
        helper.setBlock(siloRel, MiStorageBlocks.SILO.get());
        SiloBlockEntity silo = (SiloBlockEntity) level.getBlockEntity(helper.absolutePos(siloRel));
        helper.assertTrue(silo.insert(new ItemStack(Items.SAND, 16), false).isEmpty(), "料仓入库 16 沙");

        ItemStack weighPallet = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), UUID.randomUUID());
        BlockPos weighRel = new BlockPos(3, 1, 3);
        helper.setBlock(weighRel, MiStorageBlocks.WEIGH_SCALE.get());
        WeighScaleBlockEntity weigh = (WeighScaleBlockEntity) level.getBlockEntity(helper.absolutePos(weighRel));
        helper.assertTrue(weigh.insert(weighPallet.copy(), false).isEmpty(), "称重台放整托");

        ItemStack scanPallet = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), UUID.randomUUID());
        BlockPos scanRel = new BlockPos(5, 1, 3);
        helper.setBlock(scanRel, MiStorageBlocks.SCAN_GATE.get());
        ScanGateBlockEntity scan = (ScanGateBlockEntity) level.getBlockEntity(helper.absolutePos(scanRel));
        helper.assertTrue(scan.insert(scanPallet.copy(), false).isEmpty(), "扫描门放整托");

        ItemStack rollerPallet = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), UUID.randomUUID());
        BlockPos rollerRel = new BlockPos(1, 1, 5);
        helper.setBlock(rollerRel, MiStorageBlocks.ROLLER.get());
        RollerBlockEntity roller = (RollerBlockEntity) level.getBlockEntity(helper.absolutePos(rollerRel));
        helper.assertTrue(roller.insert(rollerPallet.copy(), false).isEmpty(), "辊筒放整托");

        ItemStack sorterPallet = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), UUID.randomUUID());
        BlockPos sorterRel = new BlockPos(3, 1, 5);
        helper.setBlock(sorterRel, MiStorageBlocks.SORTER.get());
        SorterBlockEntity sorter = (SorterBlockEntity) level.getBlockEntity(helper.absolutePos(sorterRel));
        helper.assertTrue(sorter.insert(sorterPallet.copy(), false).isEmpty(), "分拣器放整托");

        // 清掉这些格附近可能残留的旧掉落物，再同步破坏并立刻断言：
        // 创造破坏走 markContentsDropped → onRemove 不再入队，没有分 tick 掉落，同步断言可避开并行用例竞态
        DropProbe.take(level, helper.absolutePos(asrsRel), Items.IRON_INGOT);
        DropProbe.take(level, helper.absolutePos(miniloadRel), Items.GOLD_INGOT);
        DropProbe.take(level, helper.absolutePos(laneRel), Items.COPPER_INGOT);
        DropProbe.take(level, helper.absolutePos(siloRel), Items.SAND);
        DropProbe.take(level, helper.absolutePos(weighRel), MiStorageBlocks.PALLET_ITEM.get());
        DropProbe.take(level, helper.absolutePos(scanRel), MiStorageBlocks.PALLET_ITEM.get());
        DropProbe.take(level, helper.absolutePos(rollerRel), MiStorageBlocks.PALLET_ITEM.get());
        DropProbe.take(level, helper.absolutePos(sorterRel), MiStorageBlocks.PALLET_ITEM.get());

        Player creative = helper.makeMockPlayer(GameType.CREATIVE);
        creative.getAbilities().instabuild = true;
        breakAsPlayer(helper, asrsRel, creative);
        breakAsPlayer(helper, miniloadRel, creative);
        breakAsPlayer(helper, laneRel, creative);
        breakAsPlayer(helper, siloRel, creative);
        breakAsPlayer(helper, weighRel, creative);
        breakAsPlayer(helper, scanRel, creative);
        breakAsPlayer(helper, rollerRel, creative);
        breakAsPlayer(helper, sorterRel, creative);

        helper.assertValueEqual(0L, countNear(helper, asrsRel, Items.IRON_INGOT), "创造破坏立体仓库不应掉内容");
        helper.assertValueEqual(0L, countNear(helper, miniloadRel, Items.GOLD_INGOT), "创造破坏料箱库不应掉内容");
        helper.assertValueEqual(0L, countNear(helper, laneRel, Items.COPPER_INGOT), "创造破坏驶入式货架不应掉内容");
        helper.assertValueEqual(0L, countNear(helper, siloRel, Items.SAND), "创造破坏料仓不应掉散料");
        helper.assertValueEqual(0L, countNear(helper, weighRel, MiStorageBlocks.PALLET_ITEM.get()),
                "创造破坏称重台不应掉托盘");
        helper.assertValueEqual(0L, countNear(helper, scanRel, MiStorageBlocks.PALLET_ITEM.get()),
                "创造破坏扫描门不应掉托盘");
        helper.assertValueEqual(0L, countNear(helper, rollerRel, MiStorageBlocks.PALLET_ITEM.get()),
                "创造破坏辊筒不应掉托盘");
        helper.assertValueEqual(0L, countNear(helper, sorterRel, MiStorageBlocks.PALLET_ITEM.get()),
                "创造破坏分拣器不应掉托盘");
        helper.succeed();
    }
}
