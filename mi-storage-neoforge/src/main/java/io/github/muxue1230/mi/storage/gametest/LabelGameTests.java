package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.block.CrateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.label.LabelItem;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** S1 标签物品：贴到工业箱/货架控制器/托盘、空白清除、文本来源与扫描门联动。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class LabelGameTests {

    private static final String TEMPLATE = "empty";

    public LabelGameTests() {}

    private static InteractionResult applyLabel(GameTestHelper helper, BlockPos rel, ItemStack label) {
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(rel);
        UseOnContext context = new UseOnContext(level, null, InteractionHand.MAIN_HAND, label,
                new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false));
        return label.useOn(context);
    }

    // ---------------- 1. 工业箱 / 货架控制器 / 托盘记录 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void label_applies_to_crate_rack_and_pallet(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 工业箱（DataLabeled）
        BlockPos crateRel = new BlockPos(2, 1, 2);
        helper.setBlock(crateRel, MiStorageBlocks.CRATE_IRON.get().defaultBlockState());
        BlockPos crateAbs = helper.absolutePos(crateRel);
        helper.assertTrue(level.getBlockEntity(crateAbs) instanceof CrateBlockEntity, "工业箱方块实体应存在");
        CrateBlockEntity crate = (CrateBlockEntity) level.getBlockEntity(crateAbs);

        ItemStack label = LabelItem.withText(MiStorageBlocks.LABEL_ITEM.get(), "  ZONE-A \n");
        helper.assertTrue(applyLabel(helper, crateRel, label) == InteractionResult.CONSUME, "标签应贴成功");
        helper.assertValueEqual("ZONE-A", crate.label(), "清洗后写入工业箱标签");
        helper.assertTrue(label.isEmpty(), "生存模式贴标签消耗 1 个");

        // 空白标签清除
        ItemStack blank = new ItemStack(MiStorageBlocks.LABEL_ITEM.get());
        helper.assertTrue(applyLabel(helper, crateRel, blank) == InteractionResult.CONSUME, "空白标签也可贴");
        helper.assertValueEqual("", crate.label(), "空白标签清除标签");
        helper.assertTrue(blank.isEmpty(), "空白标签同样消耗");

        // 货架控制器（DataLabeled）
        BlockPos rackRel = new BlockPos(4, 1, 2);
        helper.setBlock(rackRel, MiStorageBlocks.RACK_CONTROLLER.get().defaultBlockState());
        helper.assertTrue(level.getBlockEntity(helper.absolutePos(rackRel)) instanceof RackControllerBlockEntity,
                "货架控制器方块实体应存在");
        RackControllerBlockEntity rack = (RackControllerBlockEntity) level.getBlockEntity(helper.absolutePos(rackRel));
        ItemStack rackLabel = LabelItem.withText(MiStorageBlocks.LABEL_ITEM.get(), "RACK-1");
        applyLabel(helper, rackRel, rackLabel);
        helper.assertValueEqual("RACK-1", rack.label(), "写入货架控制器标签");

        // 托盘方块：更新登记簿记录标签，不动物品/数量
        BlockPos palletRel = new BlockPos(2, 1, 4);
        helper.setBlock(palletRel, MiStorageBlocks.PALLET.get().defaultBlockState());
        helper.assertTrue(level.getBlockEntity(helper.absolutePos(palletRel)) instanceof PalletBlockEntity,
                "托盘方块实体应存在");
        PalletBlockEntity pallet = (PalletBlockEntity) level.getBlockEntity(helper.absolutePos(palletRel));
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, 128, null);
        pallet.setPalletId(id);
        ItemStack palletLabel = LabelItem.withText(MiStorageBlocks.LABEL_ITEM.get(), "ZONE-COLD");
        applyLabel(helper, palletRel, palletLabel);
        PalletRecord record = PalletRegistry.get(level).get(id);
        helper.assertTrue(record != null, "登记簿应有该托记录");
        helper.assertValueEqual("ZONE-COLD", record.label(), "写入托盘记录标签");
        helper.assertValueEqual(128, record.count(), "贴标签不改数量");
        helper.assertTrue(record.item() == Items.IRON_INGOT, "贴标签不改物品种类");

        // 物料笼：贴标签不得丢掉承载容器/容量（否则后续取回会退化成托盘）
        BlockPos cageRel = new BlockPos(4, 1, 4);
        helper.setBlock(cageRel, MiStorageBlocks.CAGE.get().defaultBlockState());
        PalletBlockEntity cageBe = (PalletBlockEntity) level.getBlockEntity(helper.absolutePos(cageRel));
        UUID cageId = PalletRegistry.get(level).create(Items.GOLD_INGOT, 864, null,
                MiStorageBlocks.CAGE_ITEM.get(), 27);
        cageBe.setPalletId(cageId);
        applyLabel(helper, cageRel, LabelItem.withText(MiStorageBlocks.LABEL_ITEM.get(), "CAGE-A"));
        PalletRecord cageRecord = PalletRegistry.get(level).get(cageId);
        helper.assertTrue(cageRecord != null, "笼记录应保留");
        helper.assertValueEqual("CAGE-A", cageRecord.label(), "物料笼贴标签");
        helper.assertTrue(cageRecord.container() == MiStorageBlocks.CAGE_ITEM.get()
                && cageRecord.capacityStacks() == 27, "贴标签不得丢容器/容量");
        helper.succeed();
    }

    // ---------------- 2. 文本来源 + 扫描门读取标签 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void label_drives_scan_gate_and_custom_name_fallback(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 无组件时退回铁砧重命名得到的自定义名
        ItemStack renamed = new ItemStack(MiStorageBlocks.LABEL_ITEM.get());
        renamed.set(DataComponents.CUSTOM_NAME, Component.literal("COLD"));
        helper.assertValueEqual("COLD", LabelItem.textOf(renamed), "无组件时退回自定义名");

        // 显式组件优先于自定义名
        ItemStack explicit = LabelItem.withText(MiStorageBlocks.LABEL_ITEM.get(), "ZONE-COLD");
        explicit.set(DataComponents.CUSTOM_NAME, Component.literal("IGNORED"));
        helper.assertValueEqual("ZONE-COLD", LabelItem.textOf(explicit), "组件优先于自定义名");

        // 给世界里的托盘贴标签
        BlockPos palletRel = new BlockPos(2, 1, 2);
        helper.setBlock(palletRel, MiStorageBlocks.PALLET.get().defaultBlockState());
        PalletBlockEntity pallet = (PalletBlockEntity) level.getBlockEntity(helper.absolutePos(palletRel));
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, 256, null);
        pallet.setPalletId(id);
        applyLabel(helper, palletRel, explicit);

        // 扫描门：按 label 过滤命中发脉冲，数据点读到标签
        BlockPos gateRel = new BlockPos(4, 1, 2);
        helper.setBlock(gateRel, MiStorageBlocks.SCAN_GATE.get().defaultBlockState());
        helper.assertTrue(level.getBlockEntity(helper.absolutePos(gateRel)) instanceof ScanGateBlockEntity,
                "扫描门方块实体应存在");
        ScanGateBlockEntity gate = (ScanGateBlockEntity) level.getBlockEntity(helper.absolutePos(gateRel));
        gate.setFilter("label:COLD");
        ItemStack palletItem = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
        helper.assertTrue(gate.insert(palletItem, false).isEmpty(), "扫描门应收整托");
        helper.assertTrue(gate.matchesFilter(gate.record()), "贴标签后的整托应命中 label:COLD");
        helper.assertTrue(gate.pulseTicks() > 0, "命中过滤应发红石脉冲");

        StringBuilder labelPoint = new StringBuilder();
        DataPointSink sink = new DataPointSink() {
            @Override public void put(String key, long value) { }
            @Override public void put(String key, double value) { }
            @Override public void put(String key, boolean value) { }
            @Override public void put(String key, String value) {
                if ("label".equals(key)) {
                    labelPoint.append(value);
                }
            }
        };
        gate.writeDataPoints(sink);
        helper.assertValueEqual("ZONE-COLD", labelPoint.toString(), "数据点 label 应为托盘标签");
        gate.extract(s -> true, 1, false);

        // 空白标签右键托盘方块 / 标签右键 ASRS 方块均应直通，不得被 ManualIO 或 PalletBlock 吞成货物
        net.minecraft.world.entity.player.Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        BlockPos palletAbs = helper.absolutePos(palletRel);
        ItemStack blankLabel = new ItemStack(MiStorageBlocks.LABEL_ITEM.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, blankLabel);
        var palletRes = level.getBlockState(palletAbs).useItemOn(
                player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(palletAbs), Direction.UP, palletAbs, false));
        helper.assertValueEqual(net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION,
                palletRes, "空白标签右键托盘方块应直通给 LabelItem.useOn");
        helper.assertValueEqual(1, player.getMainHandItem().getCount(), "空白标签不应被装上托盘");

        BlockPos asrsRel = new BlockPos(4, 1, 4);
        helper.setBlock(asrsRel, MiStorageBlocks.ASRS_SINGLE.get().defaultBlockState());
        BlockPos asrsAbs = helper.absolutePos(asrsRel);
        ItemStack asrsLabel = LabelItem.withText(MiStorageBlocks.LABEL_ITEM.get(), "ASRS-1");
        player.setItemInHand(InteractionHand.MAIN_HAND, asrsLabel);
        var asrsRes = level.getBlockState(asrsAbs).useItemOn(
                player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(asrsAbs), Direction.UP, asrsAbs, false));
        helper.assertValueEqual(net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION,
                asrsRes, "标签右键 ASRS 应直通给 LabelItem.useOn，不得被 ManualIO 吞进库存");
        helper.assertValueEqual(1, player.getMainHandItem().getCount(), "标签不应被吞进 ASRS");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.succeed();
    }
}
