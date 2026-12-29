package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.block.CrateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 界面入口接线：各 GUI 方块空手右键（useWithoutItem）应返回消耗动作，且 BE 的 createMenu 可用。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class GuiOpenGameTests {

    private static final String TEMPLATE = "empty";

    public GuiOpenGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void gui_blocks_consume_right_click(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        Block[] blocks = {
                MiStorageBlocks.CRATE_IRON.get(),
                MiStorageBlocks.CRATE_STEEL.get(),
                MiStorageBlocks.CRATE_STAINLESS.get(),
                MiStorageBlocks.RACK_CONTROLLER.get(),
                MiStorageBlocks.SORTER.get(),
                MiStorageBlocks.SCAN_GATE.get(),
                MiStorageBlocks.COLD_ROOM.get(),
                MiStorageBlocks.HAZARD_STORE.get(),
                MiStorageBlocks.PALLETIZER.get(),
                MiStorageBlocks.DEPALLETIZER.get()
        };
        for (int i = 0; i < blocks.length; i++) {
            Block block = blocks[i];
            BlockPos rel = new BlockPos(1 + (i % 5), 1 + (i / 5), 1);
            helper.setBlock(rel, block.defaultBlockState());
            BlockPos abs = helper.absolutePos(rel);
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
            InteractionResult result = helper.getBlockState(rel).useWithoutItem(level, player, hit);
            helper.assertTrue(result.consumesAction(), block + " 右键空手应打开界面（消耗动作）");

            BlockEntity be = level.getBlockEntity(abs);
            // 货架/分拣器/扫描门/冷库/危险品库在方块 useWithoutItem 里用 SimpleMenuProvider 包装菜单，
            // 工业箱与码垛机由 BE（BaseContainerBlockEntity）实现 MenuProvider 并提供 createMenu。
            if (be instanceof MenuProvider provider) {
                AbstractContainerMenu menu = provider.createMenu(0, player.getInventory(), player);
                helper.assertTrue(menu != null, block + " createMenu 不应返回 null");
                helper.assertTrue(menu.slots.size() >= 36, block + " 菜单应含 36 个玩家槽");
                if (be instanceof CrateBlockEntity crate) {
                    helper.assertValueEqual(crate.getContainerSize() + 36, menu.slots.size(),
                            block + " 菜单槽数应为容器槽 + 36");
                }
                if (be instanceof PalletMachineBlockEntity) {
                    helper.assertValueEqual(PalletMachineBlockEntity.SLOT_COUNT + 36, menu.slots.size(),
                            block + " 菜单槽数应为 17 + 36");
                }
            }
        }
        helper.succeed();
    }
}
