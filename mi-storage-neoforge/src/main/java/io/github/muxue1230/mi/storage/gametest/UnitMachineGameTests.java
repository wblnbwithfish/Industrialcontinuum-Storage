package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 单托盘单元设施（称重台 / 扫描门 / 分拣器 / 辊筒）的能力暴露与拆除守恒。
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class UnitMachineGameTests {
    private static final String TEMPLATE = "empty";

    public UnitMachineGameTests() {}

    private static ItemStack pallet(ServerLevel level, int count) {
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, count, null);
        return PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void weigh_and_scan_expose_unit_item_handler(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 称重台
        BlockPos weighRel = new BlockPos(2, 1, 2);
        helper.setBlock(weighRel, MiStorageBlocks.WEIGH_SCALE.get());
        BlockPos weighAbs = helper.absolutePos(weighRel);
        helper.assertTrue(level.getBlockEntity(weighAbs) instanceof WeighScaleBlockEntity, "称重台方块实体应存在");
        WeighScaleBlockEntity scale = (WeighScaleBlockEntity) level.getBlockEntity(weighAbs);

        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, weighAbs, Direction.UP);
        helper.assertTrue(handler != null, "称重台应暴露 Capabilities.ItemHandler.BLOCK");
        helper.assertValueEqual(1, handler.getSlots(), "单槽");
        helper.assertValueEqual(8, handler.insertItem(0, new ItemStack(Items.IRON_INGOT, 8), false).getCount(),
                "散件应被拒收");
        helper.assertTrue(scale.isEmpty(), "散件不上台");

        ItemStack unit = pallet(level, 64);
        UUID id = PalletItem.palletId(unit);
        helper.assertTrue(handler.insertItem(0, unit.copy(), false).isEmpty(), "整托应入台");
        helper.assertFalse(scale.isEmpty(), "台上有托");
        helper.assertTrue(id.equals(PalletItem.palletId(handler.getStackInSlot(0))), "槽内是同一托");
        helper.assertValueEqual(64, scale.loadCount(), "台面读数 64");
        helper.assertValueEqual(1, handler.insertItem(0, pallet(level, 8), false).getCount(),
                "已占位时拒收第二托");
        ItemStack out = handler.extractItem(0, 1, false);
        helper.assertTrue(id.equals(PalletItem.palletId(out)), "取出同一托");
        helper.assertTrue(scale.isEmpty(), "取出后空台");

        // 填充比例按该托物品的满载容量换算：末影珍珠一托 256，128 件 → 红石 8
        UUID pearlId = PalletRegistry.get(level).create(Items.ENDER_PEARL, 128, null);
        ItemStack pearlUnit = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pearlId);
        helper.assertTrue(handler.insertItem(0, pearlUnit.copy(), false).isEmpty(), "末影珍珠整托入台");
        helper.assertValueEqual(128, scale.loadCount(), "台面读数 128");
        helper.assertValueEqual(8, scale.redstoneStrength(), "末影珍珠 128/256 应输出红石 8");
        helper.assertTrue(handler.extractItem(0, 1, false).is(MiStorageBlocks.PALLET_ITEM.get()),
                "取出末影珍珠托");
        helper.assertTrue(scale.isEmpty(), "取出后空台");

        // 物料笼满载 27 堆 = 1728：864 件（50%）→ 红石 8（不能按托盘 1024 算成 13）
        UUID cageId = PalletRegistry.get(level).create(Items.GOLD_INGOT, 864, null);
        ItemStack cageUnit = PalletItem.withPallet(MiStorageBlocks.CAGE_ITEM.get(), cageId);
        helper.assertTrue(handler.insertItem(0, cageUnit.copy(), false).isEmpty(), "物料笼整笼入台");
        helper.assertValueEqual(864, scale.loadCount(), "台面读数 864");
        helper.assertValueEqual(8, scale.redstoneStrength(), "物料笼 864/1728 应输出红石 8");
        helper.assertTrue(handler.extractItem(0, 1, false).is(MiStorageBlocks.CAGE_ITEM.get()),
                "取出物料笼");
        helper.assertTrue(scale.isEmpty(), "取出后空台");

        // 扫描门
        BlockPos scanRel = new BlockPos(4, 1, 2);
        helper.setBlock(scanRel, MiStorageBlocks.SCAN_GATE.get());
        BlockPos scanAbs = helper.absolutePos(scanRel);
        helper.assertTrue(level.getBlockEntity(scanAbs) instanceof ScanGateBlockEntity, "扫描门方块实体应存在");
        ScanGateBlockEntity gate = (ScanGateBlockEntity) level.getBlockEntity(scanAbs);
        IItemHandler gateHandler = level.getCapability(Capabilities.ItemHandler.BLOCK, scanAbs, null);
        helper.assertTrue(gateHandler != null, "扫描门应暴露 Capabilities.ItemHandler.BLOCK");
        helper.assertValueEqual(1, gateHandler.getSlots(), "单槽");
        helper.assertValueEqual(8, gateHandler.insertItem(0, new ItemStack(Items.IRON_INGOT, 8), false).getCount(),
                "散件应被拒收");
        ItemStack gateUnit = pallet(level, 32);
        UUID gateId = PalletItem.palletId(gateUnit);
        helper.assertTrue(gateHandler.insertItem(0, gateUnit.copy(), false).isEmpty(), "整托应入门");
        helper.assertFalse(gate.isEmpty(), "门上有托");
        helper.assertTrue(gateId.equals(PalletItem.palletId(gateHandler.getStackInSlot(0))), "槽内是同一托");
        ItemStack gateOut = gateHandler.extractItem(0, 1, false);
        helper.assertTrue(gateId.equals(PalletItem.palletId(gateOut)), "取出同一托");
        helper.assertTrue(gate.isEmpty(), "取出后空门");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void roller_line_passes_through_weigh_and_scan(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rollerARel = new BlockPos(1, 1, 2);
        BlockPos weighRel = new BlockPos(2, 1, 2);
        BlockPos rollerCRel = new BlockPos(3, 1, 2);
        BlockPos scanRel = new BlockPos(4, 1, 2);
        BlockPos rollerBRel = new BlockPos(5, 1, 2);
        helper.setBlock(rollerARel, MiStorageBlocks.ROLLER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.EAST));
        helper.setBlock(weighRel, MiStorageBlocks.WEIGH_SCALE.get());
        helper.setBlock(rollerCRel, MiStorageBlocks.ROLLER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.EAST));
        helper.setBlock(scanRel, MiStorageBlocks.SCAN_GATE.get());
        helper.setBlock(rollerBRel, MiStorageBlocks.ROLLER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.EAST));
        RollerBlockEntity rollerA = (RollerBlockEntity) level.getBlockEntity(helper.absolutePos(rollerARel));
        WeighScaleBlockEntity scale = (WeighScaleBlockEntity) level.getBlockEntity(helper.absolutePos(weighRel));
        RollerBlockEntity rollerC = (RollerBlockEntity) level.getBlockEntity(helper.absolutePos(rollerCRel));
        ScanGateBlockEntity gate = (ScanGateBlockEntity) level.getBlockEntity(helper.absolutePos(scanRel));
        RollerBlockEntity rollerB = (RollerBlockEntity) level.getBlockEntity(helper.absolutePos(rollerBRel));

        ItemStack unit = pallet(level, 64);
        UUID id = PalletItem.palletId(unit);
        helper.assertTrue(rollerA.insert(unit.copy(), false).isEmpty(), "整托上辊筒 A");
        for (int i = 0; i < 50 && !rollerA.isEmpty(); i++) {
            rollerA.serverTick();
        }
        helper.assertTrue(rollerA.isEmpty(), "辊筒 A 应把整托推入称重台");
        helper.assertTrue(id.equals(PalletItem.palletId(scale.unit())), "称重台接到同一托");
        helper.assertValueEqual(64, scale.loadCount(), "称重台读数 64");

        for (int i = 0; i < 60; i++) {
            rollerC.serverTick();
        }
        helper.assertTrue(rollerC.isEmpty(), "辊筒 C 从称重台取走并推入扫描门");
        helper.assertTrue(scale.isEmpty(), "称重台已空");
        helper.assertTrue(id.equals(PalletItem.palletId(gate.unit())), "扫描门接到同一托");

        rollerB.serverTick();
        helper.assertTrue(gate.isEmpty(), "辊筒 B 应从扫描门拉走整托");
        helper.assertTrue(id.equals(PalletItem.palletId(rollerB.unit())), "辊筒 B 载同一托");
        ItemStack out = rollerB.extract(s -> true, 1, false);
        helper.assertTrue(id.equals(PalletItem.palletId(out)), "从辊筒 B 取出同一托");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void sorter_roller_weigh_scan_drop_unit_on_break(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // 分散摆放且朝北（北侧为空），避免相邻设施互相转运
        BlockPos sorterRel = new BlockPos(2, 1, 2);
        helper.setBlock(sorterRel, MiStorageBlocks.SORTER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
        BlockPos rollerRel = new BlockPos(4, 1, 2);
        helper.setBlock(rollerRel, MiStorageBlocks.ROLLER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
        BlockPos weighRel = new BlockPos(2, 1, 4);
        helper.setBlock(weighRel, MiStorageBlocks.WEIGH_SCALE.get());
        BlockPos scanRel = new BlockPos(4, 1, 4);
        helper.setBlock(scanRel, MiStorageBlocks.SCAN_GATE.get());

        BlockPos[] abs = {
                helper.absolutePos(sorterRel),
                helper.absolutePos(rollerRel),
                helper.absolutePos(weighRel),
                helper.absolutePos(scanRel)};
        UUID[] ids = new UUID[4];
        for (int i = 0; i < 4; i++) {
            BlockEntity be = level.getBlockEntity(abs[i]);
            helper.assertTrue(be instanceof ItemEndpoint, "设施 #" + i + " 应实现 ItemEndpoint");
            ItemStack unit = pallet(level, 16);
            ids[i] = PalletItem.palletId(unit);
            helper.assertTrue(((ItemEndpoint) be).insert(unit.copy(), false).isEmpty(),
                    "设施 #" + i + " 应接收整托");
        }

        for (int i = 0; i < 4; i++) {
            helper.assertTrue(level.destroyBlock(abs[i], false), "拆除设施 #" + i + " 应成功");
        }
        // 掉落走 QueuedDrops 分 tick 生成：等 4 个托盘都出现再核对
        Set<UUID> expected = new HashSet<>(java.util.Arrays.asList(ids));
        AABB box = new AABB(abs[0]).inflate(8.0);
        GametestWait.waitUntil(helper, () -> {
            Set<UUID> seen = new HashSet<>();
            for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, box)) {
                UUID id = PalletItem.palletId(entity.getItem());
                if (id != null && expected.contains(id)) {
                    seen.add(id);
                }
            }
            return seen.size() >= 4;
        }, 100, () -> {
            Set<UUID> dropped = new HashSet<>();
            for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, box)) {
                UUID id = PalletItem.palletId(entity.getItem());
                // 只认本用例的四个托盘，别动相邻用例的掉落
                if (id != null && expected.contains(id)) {
                    dropped.add(id);
                    entity.discard();
                }
            }
            for (int i = 0; i < 4; i++) {
                helper.assertTrue(dropped.contains(ids[i]), "设施 #" + i + " 上的整托拆除后应掉落");
            }
            helper.succeed();
        });
    }
}
