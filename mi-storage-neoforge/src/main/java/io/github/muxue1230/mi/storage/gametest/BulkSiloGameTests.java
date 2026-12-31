package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.bulk.SiloGeometry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.silo.BulkSiloBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * S2a：大型筒仓验收。
 *
 * <p>覆盖：外壳几何成型（外径 5、高 8 → 72 m³ → 18432 个容量）；拆一块外壳即失效、
 * 补回恢复且存量保留；未成型拒收但可出料；ItemHandler 顶进底出方向限制；
 * ControlPoint 读控制点；存读档恢复存量与容量。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class BulkSiloGameTests {
    private static final String TEMPLATE = "empty";

    public BulkSiloGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void bulk_silo_forms_from_shell_and_stores_bulk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos relController = new BlockPos(3, 1, 3);
        helper.setBlock(relController, MiStorageBlocks.BULK_SILO.get());
        BlockPos abs = helper.absolutePos(relController);
        helper.assertTrue(level.getBlockEntity(abs) instanceof BulkSiloBlockEntity, "大型筒仓方块实体应存在");
        BulkSiloBlockEntity silo = (BulkSiloBlockEntity) level.getBlockEntity(abs);
        helper.assertFalse(silo.formed(), "只有控制器时不应成型");

        // 搭 d=5、h=8 的圆柱外壳（4*5-4 = 16 格/层 × 8 层 = 128 块外壳）
        int diameter = 5;
        int height = 8;
        for (int[] cell : SiloGeometry.ringOffsets(diameter)) {
            for (int y = 0; y < height; y++) {
                helper.setBlock(relController.offset(cell[0], y, cell[1]), MiStorageBlocks.SILO_SHELL.get());
            }
        }
        helper.assertTrue(silo.formed(), "外壳围成后应成型");
        helper.assertValueEqual(diameter, silo.diameter(), "外径 5");
        helper.assertValueEqual(height, silo.height(), "高度 8");
        helper.assertValueEqual(72L, silo.volumeM3(), "净截面 9 × 高 8 = 72 m³");
        helper.assertValueEqual(18432L, silo.capacityItems(), "72 × 4 堆/m³ × 64 = 18432");

        // ItemHandler 能力：顶进底出，只收散料
        IItemHandler up = level.getCapability(Capabilities.ItemHandler.BLOCK, abs, Direction.UP);
        IItemHandler down = level.getCapability(Capabilities.ItemHandler.BLOCK, abs, Direction.DOWN);
        helper.assertTrue(up != null && down != null, "应暴露 ItemHandler 能力");
        helper.assertTrue(down.insertItem(0, new ItemStack(Items.SAND, 64), true).getCount() == 64,
                "底面不能进料");

        ItemStack leftover = up.insertItem(0, new ItemStack(Items.SAND, 20000), false);
        helper.assertValueEqual(1568, leftover.getCount(), "容量 18432，超出 1568 退回");
        helper.assertValueEqual(18432L, silo.items(), "沙存量到容量上限");
        helper.assertValueEqual(Items.SAND, silo.storedItem(), "记录散料种类");

        ItemStack wheat = up.insertItem(0, new ItemStack(Items.WHEAT, 10), false);
        helper.assertValueEqual(10, wheat.getCount(), "一仓一料：换料拒收");

        ItemStack taken = down.extractItem(0, 1000, false);
        helper.assertValueEqual(64, taken.getCount(), "底面单次出料不超过槽位上限 64");
        helper.assertValueEqual(Items.SAND, taken.getItem(), "出料为沙");
        helper.assertValueEqual(18368L, silo.items(), "出料后存量 18368");
        // 继续分批取出 936 个（单次仍 ≤ 64）→ 存量回到 17432
        long remaining = 936L;
        while (remaining > 0L) {
            remaining -= down.extractItem(0, (int) Math.min(64L, remaining), false).getCount();
        }
        helper.assertValueEqual(0L, remaining, "分批共取出 936");
        helper.assertValueEqual(17432L, silo.items(), "出料后存量 17432");
        helper.assertTrue(up.extractItem(0, 64, true).isEmpty(), "顶面不能出料");

        // ControlPoint / 标签
        silo.setLabel("silo-tower");
        helper.assertValueEqual("silo-tower", silo.label(), "标签");
        helper.assertTrue(Math.abs(silo.readControl("ITEMS") - 17432.0) < 1e-9, "ITEMS=17432");
        helper.assertTrue(Math.abs(silo.readControl("STACKS") - 272.0) < 1e-9, "STACKS=272");
        helper.assertTrue(Math.abs(silo.readControl("CAPACITY") - 18432.0) < 1e-9, "CAPACITY=18432");
        helper.assertTrue(Math.abs(silo.readControl("FORMED") - 1.0) < 1e-9, "FORMED=1");
        helper.assertTrue(Math.abs(silo.readControl("DIAMETER") - 5.0) < 1e-9, "DIAMETER=5");
        helper.assertTrue(Math.abs(silo.readControl("HEIGHT") - 8.0) < 1e-9, "HEIGHT=8");
        helper.assertTrue(Math.abs(silo.readControl("VOLUME") - 72.0) < 1e-9, "VOLUME=72");

        // 拆掉一块外壳 → 失效：拒收新料、保留存量、仍可出料
        BlockPos shellRel = relController.offset(2, 7, 2);
        helper.setBlock(shellRel, Blocks.AIR.defaultBlockState());
        helper.assertFalse(silo.formed(), "缺一块外壳即失效");
        helper.assertValueEqual(0L, silo.capacityItems(), "未成型容量为 0");
        helper.assertTrue(up.insertItem(0, new ItemStack(Items.SAND, 100), true).getCount() == 100,
                "未成型拒收新料");
        ItemStack drainAnyway = down.extractItem(0, 100, false);
        helper.assertValueEqual(64, drainAnyway.getCount(), "未成型仍可出料（单次 ≤ 64）");
        helper.assertValueEqual(36, down.extractItem(0, 36, false).getCount(), "再取 36 补足 100");
        helper.assertValueEqual(17332L, silo.items(), "存量 17332");

        // 补回外壳 → 恢复成型，存量与容量保留
        helper.setBlock(shellRel, MiStorageBlocks.SILO_SHELL.get());
        helper.assertTrue(silo.formed(), "补回外壳后恢复成型");
        helper.assertValueEqual(18432L, silo.capacityItems(), "容量恢复 18432");
        helper.assertValueEqual(17332L, silo.items(), "存量保留 17332");

        // 存读档：读档后按现成外壳重新校验几何并恢复存量
        CompoundTag saved = silo.saveWithFullMetadata(level.registryAccess());
        BulkSiloBlockEntity copy = new BulkSiloBlockEntity(abs, MiStorageBlocks.BULK_SILO.get().defaultBlockState());
        copy.loadWithComponents(saved, level.registryAccess());
        copy.setLevel(level);
        helper.assertValueEqual("silo-tower", copy.label(), "读档保留标签");
        helper.assertTrue(copy.formed(), "读档后重新识别外壳成型");
        helper.assertValueEqual(18432L, copy.capacityItems(), "读档容量 18432");
        helper.assertValueEqual(17332L, copy.items(), "读档存量 17332");
        helper.assertValueEqual(Items.SAND, copy.storedItem(), "读档保留散料种类");

        // 清空仓内散料：避免用例清理区域拆除控制器时把 17332 沙灌入全局掉落队列影响并发用例
        while (silo.items() > 0L) {
            silo.extract(s -> true, 64, false);
        }
        helper.assertValueEqual(0L, silo.items(), "用例结束前清空存量");

        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void bulk_silo_break_drops_stored_bulk_conserved(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(3, 1, 3);
        helper.setBlock(rel, MiStorageBlocks.BULK_SILO.get());
        BlockPos abs = helper.absolutePos(rel);
        BulkSiloBlockEntity silo = (BulkSiloBlockEntity) level.getBlockEntity(abs);
        for (int[] cell : SiloGeometry.ringOffsets(5)) {
            for (int y = 0; y < 8; y++) {
                helper.setBlock(rel.offset(cell[0], y, cell[1]), MiStorageBlocks.SILO_SHELL.get());
            }
        }
        helper.assertTrue(silo.formed(), "成型");
        ItemStack leftover = silo.insert(new ItemStack(Items.SAND, 150), false);
        helper.assertTrue(leftover.isEmpty(), "入库 150 沙全部收下");
        helper.assertValueEqual(150L, silo.items(), "存量 150");

        // 拆除控制器：仓内 150 沙拆成 64+64+22 三堆经掉落队列分 tick 生成
        helper.assertTrue(level.destroyBlock(abs, false), "拆除控制器应成功");
        GametestWait.waitUntil(helper,
                () -> DropProbe.count(level, abs, Items.SAND) >= 150L, 100, () -> {
            long dropped = DropProbe.take(level, abs, Items.SAND);
            helper.assertValueEqual(150L, dropped, "拆除掉落 150 沙（守恒）");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void bulk_silo_jam_blocks_simulated_and_real_output(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos relController = new BlockPos(3, 1, 3);
        helper.setBlock(relController, MiStorageBlocks.BULK_SILO.get());
        for (int[] cell : SiloGeometry.ringOffsets(5)) {
            for (int y = 0; y < 8; y++) {
                helper.setBlock(relController.offset(cell[0], y, cell[1]), MiStorageBlocks.SILO_SHELL.get());
            }
        }
        BlockPos abs = helper.absolutePos(relController);
        BulkSiloBlockEntity silo = (BulkSiloBlockEntity) level.getBlockEntity(abs);
        helper.assertTrue(silo.formed(), "成型");
        helper.assertTrue(silo.insert(new ItemStack(Items.GUNPOWDER, 64), false).isEmpty(), "火药入库");
        helper.assertTrue(silo.jammed(), "火药结拱");
        helper.assertTrue(silo.extract(s -> true, 64, true).isEmpty(), "结拱时模拟出料应为空");
        helper.assertTrue(silo.extract(s -> true, 64, false).isEmpty(), "结拱时真实出料应为空");
        helper.assertValueEqual(64L, silo.items(), "结拱期间存量不变");
        // 用振动器疏通并清空火药，避免用例清理区格拆除控制器时把库存灌入掉落队列
        BlockPos vibRel = relController.above();
        helper.setBlock(vibRel, MiStorageBlocks.VIBRATOR.get());
        helper.setBlock(vibRel.above(), Blocks.REDSTONE_BLOCK);
        while (silo.items() > 0L) {
            silo.extract(s -> true, 64, false);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void bulk_silo_vibrator_clears_jam(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos relController = new BlockPos(3, 1, 3);
        helper.setBlock(relController, MiStorageBlocks.BULK_SILO.get());
        for (int[] cell : SiloGeometry.ringOffsets(5)) {
            for (int y = 0; y < 8; y++) {
                helper.setBlock(relController.offset(cell[0], y, cell[1]), MiStorageBlocks.SILO_SHELL.get());
            }
        }
        BlockPos abs = helper.absolutePos(relController);
        BulkSiloBlockEntity silo = (BulkSiloBlockEntity) level.getBlockEntity(abs);
        helper.assertTrue(silo.formed(), "成型");

        // 火药（粒度 85）一装即结拱；无振动器时不出料
        helper.assertTrue(silo.insert(new ItemStack(Items.GUNPOWDER, 64), false).isEmpty(), "火药入库");
        helper.assertTrue(silo.jammed(), "火药结拱");
        helper.assertTrue(silo.extract(s -> true, 64, false).isEmpty(), "结拱时不出料");

        // 控制器正上方放振动器并用红石块供电 → 疏通
        BlockPos vibRel = relController.above();
        helper.setBlock(vibRel, MiStorageBlocks.VIBRATOR.get());
        helper.setBlock(vibRel.above(), Blocks.REDSTONE_BLOCK);
        helper.assertFalse(silo.jammed(), "通电振动器应疏通大型筒仓结拱");
        ItemStack taken = silo.extract(s -> true, 64, false);
        helper.assertValueEqual(64, taken.getCount(), "疏通后可出料 64");
        helper.assertValueEqual(Items.GUNPOWDER, taken.getItem(), "出料为火药");
        helper.assertValueEqual(0L, silo.items(), "出料后清空");

        // 已通电振动器邻接时，进料瞬间即自动疏通
        helper.assertTrue(silo.insert(new ItemStack(Items.GUNPOWDER, 32), false).isEmpty(), "再进 32 火药");
        helper.assertFalse(silo.jammed(), "邻接通电振动器时进料不残留堵塞");
        helper.assertValueEqual(32, silo.extract(s -> true, 64, false).getCount(), "直接可出料 32");
        helper.assertValueEqual(0L, silo.items(), "用例结束前清空存量");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void bulk_silo_shell_shrink_preserves_contents(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // d=7 外径占 7 格宽，抬高至 y=10 避免与地面 1..5 用例碰撞，并在结束前清理外壳
        BlockPos rel = new BlockPos(3, 10, 3);
        helper.setBlock(rel, MiStorageBlocks.BULK_SILO.get());
        BlockPos abs = helper.absolutePos(rel);
        BulkSiloBlockEntity silo = (BulkSiloBlockEntity) level.getBlockEntity(abs);
        // 同时砌外径 7 与内圈外径 5 的壳：拆掉外圈后内圈仍能独立成型
        for (int[] cell : SiloGeometry.ringOffsets(5)) {
            for (int y = 0; y < 8; y++) {
                helper.setBlock(rel.offset(cell[0], y, cell[1]), MiStorageBlocks.SILO_SHELL.get());
            }
        }
        for (int[] cell : SiloGeometry.ringOffsets(7)) {
            for (int y = 0; y < 8; y++) {
                helper.setBlock(rel.offset(cell[0], y, cell[1]), MiStorageBlocks.SILO_SHELL.get());
            }
        }
        helper.assertTrue(silo.formed(), "外径 7 外壳应成型");
        helper.assertValueEqual(7, silo.diameter(), "外径 7");
        helper.assertTrue(silo.capacityItems() > 18432L, "外径 7 容量大于外径 5");
        helper.assertTrue(silo.insert(new ItemStack(Items.SAND, 30000), false).isEmpty(),
                "外径 7 仓容得下 30000 沙");
        helper.assertValueEqual(30000L, silo.items(), "存量 30000");

        // 拆掉最外层（外径 7 边界）外壳 → 外径缩到 5（容量 18432），存量不得丢失
        for (int[] cell : SiloGeometry.ringOffsets(7)) {
            for (int y = 0; y < 8; y++) {
                helper.setBlock(rel.offset(cell[0], y, cell[1]), Blocks.AIR.defaultBlockState());
            }
        }
        helper.assertTrue(silo.formed(), "内圈外壳仍应成型");
        helper.assertValueEqual(5, silo.diameter(), "外径缩为 5");
        helper.assertValueEqual(18432L, silo.capacityItems(), "容量缩为 18432");
        helper.assertValueEqual(30000L, silo.items(), "容量缩小不得丢失存量");
        helper.assertValueEqual(64, silo.insert(new ItemStack(Items.SAND, 64), false).getCount(),
                "存量超容量期间拒收新料");

        long drained = 0L;
        while (silo.items() > 0L) {
            drained += silo.extract(s -> true, 64, false).getCount();
        }
        helper.assertValueEqual(30000L, drained, "出料合计 30000 守恒");
        helper.assertTrue(silo.insert(new ItemStack(Items.SAND, 100), false).isEmpty(), "清空后按新容量收料");
        helper.assertValueEqual(100L, silo.items(), "新进料 100");
        // 清空并拆除控制器与内圈外壳，避免残留或掉落物影响并发用例
        while (silo.items() > 0L) {
            silo.extract(s -> true, 64, false);
        }
        helper.setBlock(rel, Blocks.AIR.defaultBlockState());
        for (int[] cell : SiloGeometry.ringOffsets(5)) {
            for (int y = 0; y < 8; y++) {
                helper.setBlock(rel.offset(cell[0], y, cell[1]), Blocks.AIR.defaultBlockState());
            }
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void bulk_silo_empty_switches_material_and_unformed_load_conserves_contents(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(3, 1, 3);
        helper.setBlock(rel, MiStorageBlocks.BULK_SILO.get());
        for (int[] cell : SiloGeometry.ringOffsets(5)) {
            for (int y = 0; y < 8; y++) {
                helper.setBlock(rel.offset(cell[0], y, cell[1]), MiStorageBlocks.SILO_SHELL.get());
            }
        }
        BlockPos abs = helper.absolutePos(rel);
        BulkSiloBlockEntity silo = (BulkSiloBlockEntity) level.getBlockEntity(abs);
        helper.assertTrue(silo.formed(), "成型");

        // 1. 装沙 → 排空 → 允许换装砾石
        helper.assertTrue(silo.insert(new ItemStack(Items.SAND, 64), false).isEmpty(), "装 64 沙");
        helper.assertValueEqual(64, silo.insert(new ItemStack(Items.GRAVEL, 64), false).getCount(),
                "非空时拒收异种砾石");
        helper.assertValueEqual(64, silo.extract(s -> true, 64, false).getCount(), "排空 64 沙");
        helper.assertTrue(silo.storedItem() == null, "排空后 storedItem 应为 null");
        helper.assertTrue(silo.insert(new ItemStack(Items.GRAVEL, 96), false).isEmpty(),
                "排空后应允许换装 96 砾石");
        helper.assertValueEqual(Items.GRAVEL, silo.storedItem(), "换料后记录砾石");

        // 2. 存档后拆外壳令其未成型，读档进未成型控制器：仍可出料，且拆除时 100% 掉落守恒
        CompoundTag saved = silo.saveWithFullMetadata(level.registryAccess());
        while (silo.items() > 0L) {
            silo.extract(s -> true, 64, false);
        }
        for (int[] cell : SiloGeometry.ringOffsets(5)) {
            for (int y = 0; y < 8; y++) {
                helper.setBlock(rel.offset(cell[0], y, cell[1]), Blocks.AIR.defaultBlockState());
            }
        }
        helper.setBlock(rel, Blocks.AIR.defaultBlockState());
        helper.setBlock(rel, MiStorageBlocks.BULK_SILO.get());
        BulkSiloBlockEntity unformed = (BulkSiloBlockEntity) level.getBlockEntity(abs);
        unformed.loadWithComponents(saved, level.registryAccess());
        helper.assertFalse(unformed.formed(), "无外壳时应未成型");
        helper.assertValueEqual(96L, unformed.items(), "未成型读档应保留 96 砾石");
        helper.assertValueEqual(Items.GRAVEL, unformed.storedItem(), "未成型读档应保留散料种类");
        helper.assertValueEqual(32, unformed.extract(s -> true, 32, false).getCount(),
                "未成型读档应允许出料 32 砾石");
        helper.assertValueEqual(64L, unformed.items(), "剩余 64 砾石");

        helper.assertTrue(level.destroyBlock(abs, false), "拆除未成型控制器应成功");
        GametestWait.waitUntil(helper,
                () -> DropProbe.count(level, abs, Items.GRAVEL) >= 64L, 100, () -> {
            long dropped = DropProbe.take(level, abs, Items.GRAVEL);
            helper.assertValueEqual(64L, dropped, "未成型读档后拆除应守恒掉落剩余 64 砾石");
            helper.succeed();
        });
    }
}
