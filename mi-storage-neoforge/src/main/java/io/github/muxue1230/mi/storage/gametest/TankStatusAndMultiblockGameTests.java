package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.logic.SphereGeometry;
import io.github.muxue1230.mi.storage.logic.SphereTank;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.gas.GasHolderBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.tank.AtmTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.tank.TankStatusHelper;
import io.github.muxue1230.mi.storage.port.MultiblockRackLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * M3 验收：
 * 1. 四类储罐（常压罐 / 气柜 / 低温罐 / 球罐）空手右键状态读数（CONSUME 且翻译键/参数数量精确匹配）；
 * 2. 货架段方块（RackBayBlock）未成型直通、空托盘不消耗、MultiblockRackLookup 边界安全。
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class TankStatusAndMultiblockGameTests {
    private static final String TEMPLATE = "empty";

    public TankStatusAndMultiblockGameTests() {}

    private static BlockHitResult hit(BlockPos abs) {
        return new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
    }

    private static void assertTranslatable(GameTestHelper helper, BlockEntity be,
                                           String expectedKey, int expectedArgCount) {
        Component msg = TankStatusHelper.statusComponent(be);
        helper.assertTrue(msg != null && msg.getContents() instanceof TranslatableContents,
                "statusComponent 应返回 TranslatableContents，实际: " + msg);
        TranslatableContents tc = (TranslatableContents) msg.getContents();
        helper.assertValueEqual(expectedKey, tc.getKey(), "储罐状态翻译键不匹配");
        helper.assertValueEqual(expectedArgCount, tc.getArgs().length,
                "储罐状态翻译参数数量不匹配 (" + expectedKey + ")");
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void tanks_empty_hand_status_readout(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

        helper.assertTrue(TankStatusHelper.statusComponent(null) == null,
                "null 方块实体的 statusComponent 应为 null");

        BlockPos atmRel = new BlockPos(2, 1, 2);
        BlockPos gasRel = new BlockPos(3, 1, 2);
        BlockPos cryoRel = new BlockPos(4, 1, 2);
        BlockPos unformedSphereRel = new BlockPos(5, 1, 2);
        BlockPos formedSphereRel = new BlockPos(3, 50, 3);

        AtmTankBlockEntity atm = null;
        GasHolderBlockEntity gas = null;
        CryoTankBlockEntity cryo = null;
        SphereTankBlockEntity formedSphere = null;

        try {
            // 1. 常压罐 / 气柜 / 低温罐：空罐 → 注入流体后已填罐
            helper.setBlock(atmRel, MiStorageBlocks.ATM_TANK.get());
            helper.setBlock(gasRel, MiStorageBlocks.GAS_HOLDER.get());
            helper.setBlock(cryoRel, MiStorageBlocks.CRYO_TANK.get());

            BlockPos atmAbs = helper.absolutePos(atmRel);
            BlockPos gasAbs = helper.absolutePos(gasRel);
            BlockPos cryoAbs = helper.absolutePos(cryoRel);

            atm = (AtmTankBlockEntity) level.getBlockEntity(atmAbs);
            gas = (GasHolderBlockEntity) level.getBlockEntity(gasAbs);
            cryo = (CryoTankBlockEntity) level.getBlockEntity(cryoAbs);
            helper.assertTrue(atm != null && gas != null && cryo != null, "三类储罐方块实体应就绪");

            helper.assertValueEqual(InteractionResult.CONSUME,
                    level.getBlockState(atmAbs).useWithoutItem(level, player, hit(atmAbs)),
                    "空常压罐空手右键应返回 CONSUME");
            assertTranslatable(helper, atm, TankStatusHelper.KEY_EMPTY, 1);

            helper.assertValueEqual(InteractionResult.CONSUME,
                    level.getBlockState(gasAbs).useWithoutItem(level, player, hit(gasAbs)),
                    "空气柜空手右键应返回 CONSUME");
            assertTranslatable(helper, gas, TankStatusHelper.KEY_EMPTY, 1);

            helper.assertValueEqual(InteractionResult.CONSUME,
                    level.getBlockState(cryoAbs).useWithoutItem(level, player, hit(cryoAbs)),
                    "空低温罐空手右键应返回 CONSUME");
            assertTranslatable(helper, cryo, TankStatusHelper.KEY_EMPTY, 1);

            TemperedFluid water = new TemperedFluid(Fluids.WATER, 5000, Temperature.AMBIENT,
                    Units.bar(1.0), TemperedFluid.DEFAULT_PURITY);
            helper.assertTrue(atm.receive(water, false) > 0, "常压罐注水");
            helper.assertTrue(gas.receive(water, false) > 0, "气柜注水");
            helper.assertTrue(cryo.receive(water, false) > 0, "低温罐注水");

            helper.assertValueEqual(InteractionResult.CONSUME,
                    level.getBlockState(atmAbs).useWithoutItem(level, player, hit(atmAbs)),
                    "有液常压罐空手右键应返回 CONSUME");
            assertTranslatable(helper, atm, TankStatusHelper.KEY_STATUS, 6);

            helper.assertValueEqual(InteractionResult.CONSUME,
                    level.getBlockState(gasAbs).useWithoutItem(level, player, hit(gasAbs)),
                    "有液气柜空手右键应返回 CONSUME");
            assertTranslatable(helper, gas, TankStatusHelper.KEY_STATUS, 6);

            helper.assertValueEqual(InteractionResult.CONSUME,
                    level.getBlockState(cryoAbs).useWithoutItem(level, player, hit(cryoAbs)),
                    "有液低温罐空手右键应返回 CONSUME");
            assertTranslatable(helper, cryo, TankStatusHelper.KEY_STATUS, 6);

            // 2. 球罐：未成型 → 已成型空罐 → 已成型有液 → 超压损毁
            helper.setBlock(unformedSphereRel, MiStorageBlocks.SPHERE_TANK.get());
            BlockPos unformedAbs = helper.absolutePos(unformedSphereRel);
            SphereTankBlockEntity unformedSphere = (SphereTankBlockEntity) level.getBlockEntity(unformedAbs);
            helper.assertTrue(unformedSphere != null && !unformedSphere.formed(), "孤立球罐应未成型");
            helper.assertValueEqual(InteractionResult.CONSUME,
                    level.getBlockState(unformedAbs).useWithoutItem(level, player, hit(unformedAbs)),
                    "未成型球罐空手右键应返回 CONSUME");
            assertTranslatable(helper, unformedSphere, TankStatusHelper.KEY_UNFORMED, 0);

            helper.setBlock(formedSphereRel, MiStorageBlocks.SPHERE_TANK.get());
            BlockPos formedAbs = helper.absolutePos(formedSphereRel);
            for (int[] offset : SphereGeometry.shellOffsets(9)) {
                helper.setBlock(formedSphereRel.offset(offset[0], offset[1], offset[2]),
                        MiStorageBlocks.SPHERE_SHELL.get());
            }
            formedSphere = (SphereTankBlockEntity) level.getBlockEntity(formedAbs);
            helper.assertTrue(formedSphere != null && formedSphere.formed(), "外径 9 球罐应成型");

            helper.assertValueEqual(InteractionResult.CONSUME,
                    level.getBlockState(formedAbs).useWithoutItem(level, player, hit(formedAbs)),
                    "已成型空球罐空手右键应返回 CONSUME");
            assertTranslatable(helper, formedSphere, TankStatusHelper.KEY_EMPTY, 1);

            helper.assertTrue(formedSphere.receive(water, false) > 0, "已成型球罐注水");
            helper.assertValueEqual(InteractionResult.CONSUME,
                    level.getBlockState(formedAbs).useWithoutItem(level, player, hit(formedAbs)),
                    "已成型有液球罐空手右键应返回 CONSUME");
            assertTranslatable(helper, formedSphere, TankStatusHelper.KEY_STATUS, 6);

            TemperedFluid overpressure = new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT,
                    Units.bar(SphereTank.MAX_PRESSURE_BAR + 0.1), TemperedFluid.DEFAULT_PURITY);
            helper.assertValueEqual(0L, formedSphere.receive(overpressure, false), "超压拒收并触发损毁");
            helper.assertTrue(formedSphere.ruptured(), "球罐应进入损毁态");
            helper.assertValueEqual(InteractionResult.CONSUME,
                    level.getBlockState(formedAbs).useWithoutItem(level, player, hit(formedAbs)),
                    "损毁球罐空手右键应返回 CONSUME");
            assertTranslatable(helper, formedSphere, TankStatusHelper.KEY_RUPTURED, 0);
        } finally {
            if (atm != null && atm.tank().amount() > 0) {
                atm.tank().drain(atm.tank().amount(), false);
            }
            if (gas != null && gas.holder().amount() > 0) {
                gas.take(gas.holder().amount());
            }
            if (cryo != null && cryo.tank().amount() > 0) {
                cryo.tank().drain(cryo.tank().amount(), false);
            }
            if (formedSphere != null && formedSphere.amount() > 0) {
                formedSphere.drain(formedSphere.amount(), false);
            }
            helper.setBlock(formedSphereRel, Blocks.AIR.defaultBlockState());
            for (int[] offset : SphereGeometry.shellOffsets(9)) {
                helper.setBlock(formedSphereRel.offset(offset[0], offset[1], offset[2]),
                        Blocks.AIR.defaultBlockState());
            }
            helper.setBlock(atmRel, Blocks.AIR.defaultBlockState());
            helper.setBlock(gasRel, Blocks.AIR.defaultBlockState());
            helper.setBlock(cryoRel, Blocks.AIR.defaultBlockState());
            helper.setBlock(unformedSphereRel, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void rack_bay_unformed_and_empty_pallet_pass_cleanly(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos bayRel = new BlockPos(2, 1, 4);
        BlockPos bayAbs = helper.absolutePos(bayRel);

        try {
            helper.setBlock(bayRel, MiStorageBlocks.RACK_BAY.get());
            BlockState state = level.getBlockState(bayAbs);

            // 未成型时：散件应直通，不消耗物品
            ItemStack iron = new ItemStack(Items.IRON_INGOT, 8);
            player.setItemInHand(InteractionHand.MAIN_HAND, iron);
            ItemInteractionResult looseRes = state.useItemOn(
                    player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND, hit(bayAbs));
            helper.assertValueEqual(ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION, looseRes,
                    "未成型货架段手持散件应返回 PASS_TO_DEFAULT_BLOCK_INTERACTION");
            helper.assertValueEqual(8, player.getMainHandItem().getCount(), "未成型时不应消耗散件");

            // 空托盘 / 空物料笼（无 pallet_id）：应直通且不消耗、不建 UUID
            ItemStack emptyPallet = new ItemStack(MiStorageBlocks.PALLET_ITEM.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, emptyPallet);
            ItemInteractionResult emptyPalletRes = state.useItemOn(
                    player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND, hit(bayAbs));
            helper.assertValueEqual(ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION, emptyPalletRes,
                    "空托盘右键货架段应返回 PASS_TO_DEFAULT_BLOCK_INTERACTION");
            helper.assertValueEqual(1, player.getMainHandItem().getCount(), "空托盘不应被消耗");
            helper.assertTrue(PalletItem.palletId(player.getMainHandItem()) == null,
                    "空托盘不应被写入 pallet_id");

            ItemStack emptyCage = new ItemStack(MiStorageBlocks.CAGE_ITEM.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, emptyCage);
            ItemInteractionResult emptyCageRes = state.useItemOn(
                    player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND, hit(bayAbs));
            helper.assertValueEqual(ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION, emptyCageRes,
                    "空物料笼右键货架段应返回 PASS_TO_DEFAULT_BLOCK_INTERACTION");
            helper.assertValueEqual(1, player.getMainHandItem().getCount(), "空物料笼不应被消耗");

            // 未成型时：已装载整托也应安全直通而不消耗
            UUID palletId = PalletRegistry.get(level).create(Items.IRON_INGOT, 64, null);
            ItemStack loadedPallet = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), palletId);
            player.setItemInHand(InteractionHand.MAIN_HAND, loadedPallet);
            ItemInteractionResult loadedRes = state.useItemOn(
                    player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND, hit(bayAbs));
            helper.assertValueEqual(ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION, loadedRes,
                    "未成型货架段手持整托应返回 PASS_TO_DEFAULT_BLOCK_INTERACTION");
            helper.assertValueEqual(1, player.getMainHandItem().getCount(), "未成型时不应消耗整托");

            // MultiblockRackLookup 对未成型与未加载坐标的安全契约（不加载区块）
            PalletRecord record = PalletRegistry.get(level).get(palletId);
            helper.assertTrue(MultiblockRackLookup.extractPallet(level, bayAbs, 0) == null,
                    "未成型货架段 extractPallet 应返回 null");
            helper.assertTrue(MultiblockRackLookup.extractPallet(level, bayAbs, -1) == null,
                    "负数 loc extractPallet 应返回 null");
            helper.assertValueEqual(-1, MultiblockRackLookup.insertPallet(level, bayAbs, record),
                    "未成型货架段 insertPallet 应返回 -1");

            BlockPos farUnloaded = new BlockPos(300_000, 64, 300_000);
            helper.assertFalse(level.isLoaded(farUnloaded), "远端坐标初始未加载");
            helper.assertTrue(MultiblockRackLookup.extractPallet(level, farUnloaded, 0) == null,
                    "未加载坐标 extractPallet 应返回 null");
            helper.assertValueEqual(-1, MultiblockRackLookup.insertPallet(level, farUnloaded, record),
                    "未加载坐标 insertPallet 应返回 -1");
            helper.assertFalse(level.isLoaded(farUnloaded), "MultiblockRackLookup 不得加载未加载区块");

            PalletRegistry.get(level).remove(palletId);
        } finally {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            helper.setBlock(bayRel, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }
}
