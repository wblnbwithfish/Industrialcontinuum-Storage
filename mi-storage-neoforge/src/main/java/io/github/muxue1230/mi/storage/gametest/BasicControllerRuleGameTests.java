package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.control.DataLabeled;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.block.CrateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;

/**
 * G2a 闭环验收：Core 基础控制器规则「读库存 → 启停/调节设施」。
 *
 * <p>用 Storage 货架控制器作为数据设备（实现 {@code ControlPoint} + {@code DataLabeled}），
 * 相邻放置 Core 的 {@code mi:basic_controller} 与 {@code mi:valve}：规则
 * {@code IF rackg2a.OCCUPIED > 0 THEN VALVE valveg2a 100 ELSE VALVE valveg2a 0}。
 * 货架有库存时阀门开度应被规则置 100，清空库存后下一轮扫描应置 0。</p>
 *
 * <p>不 import 任何 Core 实现包：Core 方块按注册 id 取，控制器/阀门方块实体通过反射调用
 * {@code setProgram / buildError / runtimeError / opening}，数据设备接口走 mi-api 的
 * {@code DataLabeled}。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class BasicControllerRuleGameTests {
    private static final String TEMPLATE = "empty";

    public BasicControllerRuleGameTests() {}

    private static Block coreBlock(String path) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("mi", path));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void basic_controller_rule_reads_rack_and_drives_valve(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block controllerBlock = coreBlock("basic_controller");
        Block valveBlock = coreBlock("valve");
        helper.assertTrue(controllerBlock != Blocks.AIR, "Core 方块 mi:basic_controller 应存在");
        helper.assertTrue(valveBlock != Blocks.AIR, "Core 方块 mi:valve 应存在");

        // 布局：控制器居中，货架与阀门相邻（数据网络直接收集相邻设备）
        BlockPos ctrlRel = new BlockPos(2, 1, 2);
        BlockPos rackRel = new BlockPos(3, 1, 2);
        BlockPos valveRel = new BlockPos(2, 1, 3);
        helper.setBlock(ctrlRel, controllerBlock.defaultBlockState());
        helper.setBlock(rackRel, MiStorageBlocks.RACK_CONTROLLER.get());
        helper.setBlock(valveRel, valveBlock.defaultBlockState());
        BlockPos ctrlAbs = helper.absolutePos(ctrlRel);
        BlockPos rackAbs = helper.absolutePos(rackRel);
        BlockPos valveAbs = helper.absolutePos(valveRel);

        helper.assertTrue(level.getBlockEntity(rackAbs) instanceof RackControllerBlockEntity, "货架控制器方块实体应存在");
        RackControllerBlockEntity rack = (RackControllerBlockEntity) level.getBlockEntity(rackAbs);
        helper.assertTrue(rack.storage().insert(new ItemStack(Items.IRON_INGOT, 100), false).isEmpty(), "货架入库 100 铁");
        rack.setLabel("rackg2a");

        BlockEntity valveBe = level.getBlockEntity(valveAbs);
        helper.assertTrue(valveBe instanceof DataLabeled, "Core 阀门方块实体应实现 DataLabeled");
        ((DataLabeled) valveBe).setLabel("valveg2a");

        BlockEntity ctrlBe = level.getBlockEntity(ctrlAbs);
        helper.assertTrue(ctrlBe != null, "基础控制器方块实体应存在");
        try {
            Method setProgram = ctrlBe.getClass().getMethod("setProgram", String.class);
            Method buildError = ctrlBe.getClass().getMethod("buildError");
            Method opening = valveBe.getClass().getMethod("opening");
            String program = "#!MI-PLC 2\n"
                    + "#@language basic\n"
                    + "#@name g2a-storage\n"
                    + "#@target basic\n"
                    + "IF rackg2a.OCCUPIED > 0 THEN VALVE valveg2a 100 ELSE VALVE valveg2a 0\n";
            setProgram.invoke(ctrlBe, program);
            helper.assertTrue("".equals(buildError.invoke(ctrlBe)),
                    "规则应编译通过，buildError=" + buildError.invoke(ctrlBe));
            helper.runAfterDelay(30, () -> {
                try {
                    helper.assertTrue(((Integer) opening.invoke(valveBe)) == 100,
                            "货架有库存 → 规则读 OCCUPIED>0 → 阀门开到 100，实际=" + opening.invoke(valveBe));
                } catch (ReflectiveOperationException e) {
                    helper.fail("反射读阀门开度失败: " + e);
                }
                // 清空货架库存，下一轮扫描应走 ELSE 分支关阀
                rack.storage().extract(s -> true, 10000, false);
                helper.assertValueEqual(0L, rack.storage().summary().count(Items.IRON_INGOT), "货架已清空");
                helper.runAfterDelay(30, () -> {
                    try {
                        helper.assertTrue(((Integer) opening.invoke(valveBe)) == 0,
                                "货架清空 → 规则读 OCCUPIED=0 → 阀门关回 0，实际=" + opening.invoke(valveBe));
                    } catch (ReflectiveOperationException e) {
                        helper.fail("反射读阀门开度失败: " + e);
                    }
                    helper.succeed();
                });
            });
        } catch (ReflectiveOperationException e) {
            helper.fail("反射调用 Core 基础控制器失败: " + e);
        }
    }

    /** 工业箱实现 ControlPoint 后，同样可被基础控制器按标签规则读取库存并驱动阀门。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void basic_controller_rule_reads_crate_and_drives_valve(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block controllerBlock = coreBlock("basic_controller");
        Block valveBlock = coreBlock("valve");
        helper.assertTrue(controllerBlock != Blocks.AIR, "Core 方块 mi:basic_controller 应存在");
        helper.assertTrue(valveBlock != Blocks.AIR, "Core 方块 mi:valve 应存在");

        BlockPos ctrlRel = new BlockPos(2, 1, 2);
        BlockPos crateRel = new BlockPos(3, 1, 2);
        BlockPos valveRel = new BlockPos(2, 1, 3);
        helper.setBlock(ctrlRel, controllerBlock.defaultBlockState());
        helper.setBlock(crateRel, MiStorageBlocks.CRATE_IRON.get());
        helper.setBlock(valveRel, valveBlock.defaultBlockState());
        BlockPos ctrlAbs = helper.absolutePos(ctrlRel);
        BlockPos crateAbs = helper.absolutePos(crateRel);
        BlockPos valveAbs = helper.absolutePos(valveRel);

        helper.assertTrue(level.getBlockEntity(crateAbs) instanceof CrateBlockEntity, "工业箱方块实体应存在");
        CrateBlockEntity crate = (CrateBlockEntity) level.getBlockEntity(crateAbs);
        crate.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        crate.setItem(1, new ItemStack(Items.IRON_INGOT, 36));
        crate.setLabel("crateg2b");

        BlockEntity valveBe = level.getBlockEntity(valveAbs);
        helper.assertTrue(valveBe instanceof DataLabeled, "Core 阀门方块实体应实现 DataLabeled");
        ((DataLabeled) valveBe).setLabel("valveg2b");

        BlockEntity ctrlBe = level.getBlockEntity(ctrlAbs);
        helper.assertTrue(ctrlBe != null, "基础控制器方块实体应存在");
        try {
            Method setProgram = ctrlBe.getClass().getMethod("setProgram", String.class);
            Method buildError = ctrlBe.getClass().getMethod("buildError");
            Method opening = valveBe.getClass().getMethod("opening");
            String program = "#!MI-PLC 2\n"
                    + "#@language basic\n"
                    + "#@name g2b-crate\n"
                    + "#@target basic\n"
                    + "IF crateg2b.TOTAL > 0 THEN VALVE valveg2b 100 ELSE VALVE valveg2b 0\n";
            setProgram.invoke(ctrlBe, program);
            helper.assertTrue("".equals(buildError.invoke(ctrlBe)),
                    "工业箱规则应编译通过，buildError=" + buildError.invoke(ctrlBe));
            helper.runAfterDelay(30, () -> {
                try {
                    helper.assertTrue(((Integer) opening.invoke(valveBe)) == 100,
                            "工业箱有库存 → 规则读 TOTAL>0 → 阀门开到 100，实际=" + opening.invoke(valveBe));
                } catch (ReflectiveOperationException e) {
                    helper.fail("反射读阀门开度失败: " + e);
                }
                crate.clearContent();
                helper.runAfterDelay(30, () -> {
                    try {
                        helper.assertTrue(((Integer) opening.invoke(valveBe)) == 0,
                                "工业箱清空 → 规则读 TOTAL=0 → 阀门关回 0，实际=" + opening.invoke(valveBe));
                    } catch (ReflectiveOperationException e) {
                        helper.fail("反射读阀门开度失败: " + e);
                    }
                    helper.succeed();
                });
            });
        } catch (ReflectiveOperationException e) {
            helper.fail("反射调用 Core 基础控制器失败: " + e);
        }
    }
}
