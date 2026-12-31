package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.storage.logic.SphereGeometry;
import io.github.muxue1230.mi.storage.logic.SphereTank;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * S3：球罐验收。
 *
 * <p>覆盖：球壳成型（外径 9 → 净容积 123 m³ → 容量 123000 mB）；拆一块外壳即失效
 * （拒收新料、容量 0、仍可出料）、补回恢复且存量保留；设计压力上限拒收；安全阀泄放 10%
 * 且罐压封顶在安全阀设定压力；ControlPoint 读数；存读档恢复存量/泄放计数。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class SphereTankGameTests {
    private static final String TEMPLATE = "empty";

    public SphereTankGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void sphere_tank_forms_pressure_protects_and_persists(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // 外径 9（r=4）置于 y=14（占据 y=10..18），与 y=1..5 用例及另外两个球罐用例垂直错开
        BlockPos relCenter = new BlockPos(3, 14, 3);
        helper.setBlock(relCenter, MiStorageBlocks.SPHERE_TANK.get());
        BlockPos abs = helper.absolutePos(relCenter);
        helper.assertTrue(level.getBlockEntity(abs) instanceof SphereTankBlockEntity, "球罐方块实体应存在");
        SphereTankBlockEntity be = (SphereTankBlockEntity) level.getBlockEntity(abs);
        helper.assertFalse(be.formed(), "只有控制器时不成型");

        // 搭外径 9 球壳（134 格）
        for (int[] offset : SphereGeometry.shellOffsets(9)) {
            helper.setBlock(relCenter.offset(offset[0], offset[1], offset[2]), MiStorageBlocks.SPHERE_SHELL.get());
        }
        helper.assertTrue(be.formed(), "球壳围成后应成型");
        helper.assertValueEqual(9, be.diameter(), "外径 9");
        helper.assertValueEqual(123, be.volumeM3(), "净容积 123 m³");
        helper.assertValueEqual(123_000L, be.capacityMb(), "容量 123000 mB");

        IFluidHandler handler = level.getCapability(Capabilities.FluidHandler.BLOCK, abs, Direction.UP);
        helper.assertTrue(handler != null, "应暴露 FluidHandler 能力");
        helper.assertValueEqual(123_000, handler.getTankCapacity(0), "能力容量 123000");

        // 常压水入库 5000；异种流体拒收
        helper.assertValueEqual(5000, handler.fill(new FluidStack(Fluids.WATER, 5000), IFluidHandler.FluidAction.EXECUTE),
                "水入库 5000");
        helper.assertValueEqual(0, handler.fill(new FluidStack(Fluids.LAVA, 100), IFluidHandler.FluidAction.EXECUTE),
                "不同流体拒收");
        helper.assertTrue(Math.abs(be.readControl("AMOUNT") - 5000.0) < 1e-9, "AMOUNT=5000");
        helper.assertTrue(Math.abs(be.readControl("CAPACITY") - 123_000.0) < 1e-9, "CAPACITY=123000");
        helper.assertTrue(Math.abs(be.readControl("FORMED") - 1.0) < 1e-9, "FORMED=1");
        helper.assertTrue(Math.abs(be.readControl("DIAMETER") - 9.0) < 1e-9, "DIAMETER=9");
        helper.assertTrue(Math.abs(be.readControl("VOLUME") - 123.0) < 1e-9, "VOLUME=123");
        helper.assertTrue(Math.abs(be.readControl("MAX_PRESSURE_BAR") - SphereTank.MAX_PRESSURE_BAR) < 1e-9,
                "MAX_PRESSURE_BAR=1.6");
        helper.assertTrue(Math.abs(be.readControl("SAFETY_VALVE_BAR") - SphereTank.SAFETY_VALVE_BAR) < 1e-9,
                "SAFETY_VALVE_BAR=1.3");

        // 超过设计压力上限（1.7 bar）：本次拒收 + 罐体损毁 + 罐内 5000 全部泄放
        TemperedFluid over = new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT,
                Units.bar(SphereTank.MAX_PRESSURE_BAR + 0.1), TemperedFluid.DEFAULT_PURITY);
        helper.assertValueEqual(0L, be.receive(over, true), "模拟超压拒收且不损毁");
        helper.assertFalse(be.ruptured(), "模拟不改变损毁态");
        helper.assertValueEqual(5000L, be.amount(), "模拟不改存量");
        helper.assertValueEqual(0L, be.receive(over, false), "超过设计压力上限拒收");
        helper.assertTrue(be.ruptured(), "超压损毁");
        helper.assertTrue(Math.abs(be.readControl("RUPTURED") - 1.0) < 1e-9, "RUPTURED=1");
        helper.assertValueEqual(0L, be.amount(), "损毁后罐内清空");
        helper.assertValueEqual(5000L, be.vented(), "罐内 5000 全部泄放计入 VENTED");
        helper.assertValueEqual(0L, be.receive(new TemperedFluid(Fluids.WATER, 500, Temperature.AMBIENT,
                Units.bar(1.0), TemperedFluid.DEFAULT_PURITY), false), "损毁态拒收一切来料");

        // 修复后恢复可用，再按正常流程验证安全阀
        helper.assertTrue(be.repair(), "修复损毁");
        helper.assertFalse(be.ruptured(), "修复后不再损毁");
        helper.assertTrue(Math.abs(be.readControl("RUPTURED")) < 1e-9, "RUPTURED=0");
        helper.assertValueEqual(5000, handler.fill(new FluidStack(Fluids.WATER, 5000), IFluidHandler.FluidAction.EXECUTE),
                "修复后重新入库 5000");
        helper.assertValueEqual(5000L, be.amount(), "存量 5000");

        // 高于安全阀设定压力（1.4 bar）但低于上限：收下 1000，泄放 10% = 100，实存 +900
        TemperedFluid valve = new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT,
                Units.bar(SphereTank.SAFETY_VALVE_BAR + 0.1), TemperedFluid.DEFAULT_PURITY);
        helper.assertValueEqual(1000L, be.receive(valve, false), "阀起跳仍收下 1000");
        helper.assertValueEqual(5900L, be.amount(), "实存 5000 + 900 = 5900");
        helper.assertValueEqual(5100L, be.vented(), "VENTED=5000（损毁泄放）+100（安全阀）");
        helper.assertTrue(Math.abs(be.readControl("PRESSURE_BAR") - SphereTank.SAFETY_VALVE_BAR) < 1e-6,
                "罐压封顶在安全阀设定压力 1.3 bar，实际=" + be.readControl("PRESSURE_BAR"));
        helper.assertTrue(Math.abs(be.readControl("VENTED") - 5100.0) < 1e-9, "VENTED 读数 5100");

        // 拆一块外壳 → 失效：容量 0、拒收新料、仍可出料
        BlockPos shellRel = relCenter.offset(4, 0, 0);
        helper.setBlock(shellRel, Blocks.AIR.defaultBlockState());
        helper.assertFalse(be.formed(), "缺一块球壳即失效");
        helper.assertValueEqual(0L, be.capacityMb(), "未成型容量 0");
        helper.assertValueEqual(0, handler.fill(new FluidStack(Fluids.WATER, 100), IFluidHandler.FluidAction.EXECUTE),
                "未成型拒收新料");
        FluidStack drainAnyway = handler.drain(100, IFluidHandler.FluidAction.EXECUTE);
        helper.assertValueEqual(100, drainAnyway.getAmount(), "未成型仍可出料");
        helper.assertValueEqual(5800L, be.amount(), "存量 5800");

        // 补回外壳 → 恢复成型，存量保留
        helper.setBlock(shellRel, MiStorageBlocks.SPHERE_SHELL.get());
        helper.assertTrue(be.formed(), "补回球壳后恢复成型");
        helper.assertValueEqual(123_000L, be.capacityMb(), "容量恢复 123000");
        helper.assertValueEqual(5800L, be.amount(), "存量保留 5800");

        // 存读档：读档后按现成球壳重建罐体并恢复存量/泄放计数/标签
        be.setLabel("sphere-a");
        CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
        SphereTankBlockEntity copy = new SphereTankBlockEntity(abs, MiStorageBlocks.SPHERE_TANK.get().defaultBlockState());
        copy.loadWithComponents(saved, level.registryAccess());
        copy.setLevel(level);
        helper.assertValueEqual("sphere-a", copy.label(), "读档保留标签");
        helper.assertTrue(copy.formed(), "读档后重新识别球壳成型");
        helper.assertValueEqual(123_000L, copy.capacityMb(), "读档容量 123000");
        helper.assertValueEqual(5800L, copy.amount(), "读档存量 5800");
        helper.assertValueEqual(5100L, copy.vented(), "读档泄放计数 5100");
        helper.assertFalse(copy.ruptured(), "读档保留未损毁状态");
        helper.assertTrue(Math.abs(copy.readControl("PRESSURE_BAR") - SphereTank.SAFETY_VALVE_BAR) < 1e-6,
                "读档保留罐压 1.3 bar");

        be.drain(be.amount(), false);
        helper.setBlock(relCenter, Blocks.AIR.defaultBlockState());
        for (int[] offset : SphereGeometry.shellOffsets(9)) {
            helper.setBlock(relCenter.offset(offset[0], offset[1], offset[2]), Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void sphere_tank_shell_shrink_preserves_contents(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // 外径 15（r=7）置于 y=26（占据 y=19..33），与其他球罐与地面用例零重叠
        BlockPos relCenter = new BlockPos(3, 26, 3);
        helper.setBlock(relCenter, MiStorageBlocks.SPHERE_TANK.get());
        BlockPos abs = helper.absolutePos(relCenter);
        SphereTankBlockEntity be = (SphereTankBlockEntity) level.getBlockEntity(abs);
        // 同时砌外径 15 与内圈外径 9 球壳：拆掉外圈后内圈仍能独立成型
        for (int[] offset : SphereGeometry.shellOffsets(9)) {
            helper.setBlock(relCenter.offset(offset[0], offset[1], offset[2]), MiStorageBlocks.SPHERE_SHELL.get());
        }
        for (int[] offset : SphereGeometry.shellOffsets(15)) {
            helper.setBlock(relCenter.offset(offset[0], offset[1], offset[2]), MiStorageBlocks.SPHERE_SHELL.get());
        }
        helper.assertTrue(be.formed(), "外径 15 球壳应成型");
        helper.assertValueEqual(15, be.diameter(), "外径 15");
        helper.assertValueEqual(925_000L, be.capacityMb(), "外径 15 容量 925000 mB");
        TemperedFluid water = new TemperedFluid(Fluids.WATER, 200_000, Temperature.AMBIENT, Units.bar(1.0),
                TemperedFluid.DEFAULT_PURITY);
        helper.assertValueEqual(200_000L, be.receive(water, false), "入库 200000 mB");
        helper.assertValueEqual(200_000L, be.amount(), "存量 200000");

        // 拆掉外径 15 外壳 → 缩成外径 9（容量 123000），存量不得丢失
        java.util.Set<String> inner = new java.util.HashSet<>();
        for (int[] offset : SphereGeometry.shellOffsets(9)) {
            inner.add(offset[0] + "," + offset[1] + "," + offset[2]);
        }
        for (int[] offset : SphereGeometry.shellOffsets(15)) {
            if (inner.contains(offset[0] + "," + offset[1] + "," + offset[2])) {
                continue;
            }
            helper.setBlock(relCenter.offset(offset[0], offset[1], offset[2]), Blocks.AIR.defaultBlockState());
        }
        helper.assertTrue(be.formed(), "内圈球壳仍应成型");
        helper.assertValueEqual(9, be.diameter(), "外径缩为 9");
        helper.assertValueEqual(123_000L, be.capacityMb(), "容量缩为 123000");
        helper.assertValueEqual(200_000L, be.amount(), "容量缩小不得丢失存量");
        TemperedFluid extra = new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT, Units.bar(1.0),
                TemperedFluid.DEFAULT_PURITY);
        helper.assertValueEqual(0L, be.receive(extra, false), "超容量期间拒收新料");
        helper.assertValueEqual(200_000L, be.amount(), "拒收后存量不变");
        helper.assertValueEqual(200_000L, be.drain(200_000, false).amount(), "超容量存量可全部抽出");
        helper.assertValueEqual(0L, be.amount(), "抽空");
        helper.assertValueEqual(1000L, be.receive(extra, false), "清空后按新容量收料");
        helper.assertValueEqual(1000L, be.amount(), "新进料 1000");
        be.drain(1000, false);
        helper.setBlock(relCenter, Blocks.AIR.defaultBlockState());
        for (int[] offset : SphereGeometry.shellOffsets(9)) {
            helper.setBlock(relCenter.offset(offset[0], offset[1], offset[2]), Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    /** 损毁态玩家修复路径：手持 Core 扳手（mi:wrench）右键球罐控制器清除 RUPTURED，非扳手不生效。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void sphere_tank_wrench_repairs_rupture(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // 外径 9（r=4）置于 y=38（占据 y=34..42），与其他球罐与地面用例零重叠
        BlockPos relCenter = new BlockPos(3, 38, 3);
        helper.setBlock(relCenter, MiStorageBlocks.SPHERE_TANK.get());
        BlockPos abs = helper.absolutePos(relCenter);
        for (int[] offset : SphereGeometry.shellOffsets(9)) {
            helper.setBlock(relCenter.offset(offset[0], offset[1], offset[2]), MiStorageBlocks.SPHERE_SHELL.get());
        }
        SphereTankBlockEntity be = level.getBlockEntity(abs) instanceof SphereTankBlockEntity t ? t : null;
        helper.assertTrue(be != null && be.formed(), "球壳围成后应成型");

        TemperedFluid over = new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT,
                Units.bar(SphereTank.MAX_PRESSURE_BAR + 0.1), TemperedFluid.DEFAULT_PURITY);
        helper.assertValueEqual(0L, be.receive(over, false), "超压拒收");
        helper.assertTrue(be.ruptured(), "超压后应损毁");

        Item wrench = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("mi", "wrench"));
        helper.assertTrue(wrench != null, "Core 应注册 mi:wrench");
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
        BlockState state = level.getBlockState(abs);

        // 非扳手不修复
        ItemStack stick = new ItemStack(Items.STICK);
        player.setItemInHand(InteractionHand.MAIN_HAND, stick);
        state.useItemOn(stick, level, player, InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(be.ruptured(), "非扳手右键不应修复损毁态");

        // 扳手右键修复
        ItemStack wrenchStack = new ItemStack(wrench);
        player.setItemInHand(InteractionHand.MAIN_HAND, wrenchStack);
        state.useItemOn(wrenchStack, level, player, InteractionHand.MAIN_HAND, hit);
        helper.assertFalse(be.ruptured(), "扳手右键应清除损毁态");
        helper.assertTrue(Math.abs(be.readControl("RUPTURED")) < 1e-9, "RUPTURED 归 0");
        helper.assertValueEqual(1000L, be.receive(new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT,
                Units.bar(1.0), TemperedFluid.DEFAULT_PURITY), false), "修复后恢复收料");
        helper.assertValueEqual(1000L, be.amount(), "修复后存量 1000");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        be.drain(be.amount(), false);
        helper.setBlock(relCenter, Blocks.AIR.defaultBlockState());
        for (int[] offset : SphereGeometry.shellOffsets(9)) {
            helper.setBlock(relCenter.offset(offset[0], offset[1], offset[2]), Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    /** 未成型读档守恒：拆壳后读档仍保留存量与损毁态，拒收新料但允许出料与扳手修复。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void sphere_tank_unformed_load_conserves_fluid_and_allows_drain_and_repair(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos relCenter = new BlockPos(3, 48, 3);
        BlockPos abs = helper.absolutePos(relCenter);
        try {
            helper.setBlock(relCenter, MiStorageBlocks.SPHERE_TANK.get());
            for (int[] offset : SphereGeometry.shellOffsets(9)) {
                helper.setBlock(relCenter.offset(offset[0], offset[1], offset[2]), MiStorageBlocks.SPHERE_SHELL.get());
            }
            SphereTankBlockEntity formed = (SphereTankBlockEntity) level.getBlockEntity(abs);
            helper.assertTrue(formed != null && formed.formed(), "球罐应成型");
            TemperedFluid water = new TemperedFluid(Fluids.WATER, 15_000, Temperature.AMBIENT,
                    Units.bar(1.0), TemperedFluid.DEFAULT_PURITY);
            helper.assertValueEqual(15_000L, formed.receive(water, false), "注水 15000 mB");
            CompoundTag savedFluid = formed.saveWithFullMetadata(level.registryAccess());

            // 触发超压损毁再存档，验证损毁态未成型读档也能修复
            TemperedFluid over = new TemperedFluid(Fluids.WATER, 1000, Temperature.AMBIENT,
                    Units.bar(SphereTank.MAX_PRESSURE_BAR + 0.1), TemperedFluid.DEFAULT_PURITY);
            helper.assertValueEqual(0L, formed.receive(over, false), "超压拒收");
            helper.assertTrue(formed.ruptured(), "应进入损毁态");
            CompoundTag savedRuptured = formed.saveWithFullMetadata(level.registryAccess());

            // 拆除全部球壳与控制器，重建孤立未成型控制器并读档
            helper.setBlock(relCenter, Blocks.AIR.defaultBlockState());
            for (int[] offset : SphereGeometry.shellOffsets(9)) {
                helper.setBlock(relCenter.offset(offset[0], offset[1], offset[2]), Blocks.AIR.defaultBlockState());
            }
            helper.setBlock(relCenter, MiStorageBlocks.SPHERE_TANK.get());
            SphereTankBlockEntity unformed = (SphereTankBlockEntity) level.getBlockEntity(abs);
            helper.assertTrue(unformed != null && !unformed.formed(), "孤立控制器应未成型");

            // 1. 有液存档读入未成型控制器：保留 15000 mB、拒收新料、允许出料
            unformed.loadWithComponents(savedFluid, level.registryAccess());
            helper.assertFalse(unformed.formed(), "读档后仍未成型");
            helper.assertValueEqual(15_000L, unformed.amount(), "未成型读档应立即暴露 15000 mB 存量");
            helper.assertValueEqual(15_000L, unformed.offer().amount(), "未成型读档 offer 应可见");
            helper.assertValueEqual(0L, unformed.receive(water, false), "未成型仍应拒收新料");
            helper.assertValueEqual(5_000L, unformed.drain(5_000, false).amount(), "未成型读档应允许出料 5000 mB");
            helper.assertValueEqual(10_000L, unformed.amount(), "出料后剩余 10000 mB");
            helper.assertValueEqual(10_000L, unformed.drain(10_000, false).amount(), "可抽空剩余 10000 mB");
            helper.assertValueEqual(0L, unformed.amount(), "抽空后为 0");

            // 2. 损毁态存档读入未成型控制器：可读取 ruptured 且可 repair
            unformed.loadWithComponents(savedRuptured, level.registryAccess());
            helper.assertTrue(unformed.ruptured(), "未成型读档应保留损毁态");
            helper.assertTrue(unformed.repair(), "未成型读档的损毁态应允许修复");
            helper.assertFalse(unformed.ruptured(), "修复后损毁态清除");
        } finally {
            helper.setBlock(relCenter, Blocks.AIR.defaultBlockState());
            for (int[] offset : SphereGeometry.shellOffsets(9)) {
                helper.setBlock(relCenter.offset(offset[0], offset[1], offset[2]), Blocks.AIR.defaultBlockState());
            }
        }
        helper.succeed();
    }
}
