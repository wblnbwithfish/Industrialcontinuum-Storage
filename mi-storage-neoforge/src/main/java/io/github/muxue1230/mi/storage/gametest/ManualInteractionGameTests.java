package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.block.CrateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.menu.AbstractStorageMenu;
import io.github.muxue1230.mi.storage.neoforge.menu.CrateMenu;
import io.github.muxue1230.mi.storage.neoforge.miniload.MiniLoadBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.silo.SiloBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * 人工右键取放（无管道/PLC 时也能试玩）：手持物品右键放入、空手右键取出一组；
 * 以及工业箱界面按可见行布局、超出 6 行的容器靠滚动条查看的槽位重排。
 *
 * <p>相对坐标收在 4..5：避开左侧邻居用例 rel 7..9 的串区（empty 模板格间距只有 6）。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class ManualInteractionGameTests {
    private static final String TEMPLATE = "empty";

    public ManualInteractionGameTests() {}

    private static ItemStack pallet(ServerLevel level, int count) {
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, count, null);
        return PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
    }

    private static BlockHitResult hit(BlockPos abs) {
        return new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
    }

    private static UUID palletIdInInventory(Player player) {
        for (ItemStack stack : player.getInventory().items) {
            UUID id = PalletItem.palletId(stack);
            if (id != null) {
                return id;
            }
        }
        return null;
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void roller_manual_insert_and_extract(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos rel = new BlockPos(4, 1, 4);
        helper.setBlock(rel, MiStorageBlocks.ROLLER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
        BlockPos abs = helper.absolutePos(rel);
        BlockState state = helper.getBlockState(rel);
        RollerBlockEntity roller = (RollerBlockEntity) level.getBlockEntity(abs);

        ItemStack unit = pallet(level, 64);
        UUID id = PalletItem.palletId(unit);
        player.setItemInHand(InteractionHand.MAIN_HAND, unit.copy());
        ItemInteractionResult placed = state.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND),
                level, player, InteractionHand.MAIN_HAND, hit(abs));
        helper.assertTrue(placed.consumesAction(), "手持整托右键辊筒应放入");
        helper.assertTrue(id.equals(PalletItem.palletId(roller.unit())), "辊筒上应是同一托");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "放入后手上整托应被收走");

        InteractionResult taken = state.useWithoutItem(level, player, hit(abs));
        helper.assertTrue(taken.consumesAction(), "空手右键辊筒应取出");
        helper.assertTrue(roller.isEmpty(), "取出后辊筒应空");
        helper.assertTrue(id.equals(palletIdInInventory(player)), "取出的整托应回到背包且 id 不变");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void sorter_manual_insert_and_sneak_extract(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos rel = new BlockPos(4, 1, 4);
        helper.setBlock(rel, MiStorageBlocks.SORTER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
        BlockPos abs = helper.absolutePos(rel);
        BlockState state = helper.getBlockState(rel);
        SorterBlockEntity sorter = (SorterBlockEntity) level.getBlockEntity(abs);

        ItemStack unit = pallet(level, 32);
        UUID id = PalletItem.palletId(unit);
        player.setItemInHand(InteractionHand.MAIN_HAND, unit.copy());
        ItemInteractionResult placed = state.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND),
                level, player, InteractionHand.MAIN_HAND, hit(abs));
        helper.assertTrue(placed.consumesAction(), "手持整托右键分拣器应放入");
        helper.assertTrue(id.equals(PalletItem.palletId(sorter.unit())), "分拣器上应是同一托");

        player.setShiftKeyDown(true);
        InteractionResult taken = state.useWithoutItem(level, player, hit(abs));
        player.setShiftKeyDown(false);
        helper.assertTrue(taken.consumesAction(), "潜行空手右键分拣器应取出整托");
        helper.assertTrue(sorter.isEmpty(), "取出后分拣器应空");
        helper.assertTrue(id.equals(palletIdInInventory(player)), "取出的整托应回到背包且 id 不变");

        // 不潜行空手右键仍是打开规则界面
        InteractionResult open = state.useWithoutItem(level, player, hit(abs));
        helper.assertTrue(open.consumesAction(), "不潜行空手右键分拣器应走打开界面");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void silo_manual_bulk_insert_and_extract(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos rel = new BlockPos(4, 1, 4);
        helper.setBlock(rel, MiStorageBlocks.SILO.get().defaultBlockState());
        BlockPos abs = helper.absolutePos(rel);
        BlockState state = helper.getBlockState(rel);
        SiloBlockEntity silo = (SiloBlockEntity) level.getBlockEntity(abs);

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SAND, 64));
        ItemInteractionResult poured = state.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND),
                level, player, InteractionHand.MAIN_HAND, hit(abs));
        helper.assertTrue(poured.consumesAction(), "手持沙右键料仓应倒入");
        helper.assertValueEqual(64L, silo.items(), "料仓应存入 64 个沙");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "倒入后手上的沙应被收走");

        InteractionResult scooped = state.useWithoutItem(level, player, hit(abs));
        helper.assertTrue(scooped.consumesAction(), "空手右键料仓应铲出一组");
        helper.assertValueEqual(0L, silo.items(), "铲出后料仓应空");
        helper.assertValueEqual(64, player.getInventory().countItem(Items.SAND), "铲出的沙应回到背包");

        // 非散料拒收：交回默认交互，不吞物品
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 8));
        ItemInteractionResult rejected = state.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND),
                level, player, InteractionHand.MAIN_HAND, hit(abs));
        helper.assertValueEqual(ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION, rejected,
                "铁锭不是散料，应拒收并交回默认交互");
        helper.assertValueEqual(8, player.getMainHandItem().getCount(), "拒收不得吞物品");
        helper.assertValueEqual(0L, silo.items(), "拒收后料仓仍为空");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void miniload_manual_loose_insert_and_extract(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos rel = new BlockPos(4, 1, 4);
        helper.setBlock(rel, MiStorageBlocks.MINILOAD.get().defaultBlockState());
        BlockPos abs = helper.absolutePos(rel);
        BlockState state = helper.getBlockState(rel);
        MiniLoadBlockEntity miniload = (MiniLoadBlockEntity) level.getBlockEntity(abs);

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 40));
        ItemInteractionResult stored = state.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND),
                level, player, InteractionHand.MAIN_HAND, hit(abs));
        helper.assertTrue(stored.consumesAction(), "手持石右键料箱穿梭库应入库");
        helper.assertValueEqual(40L, miniload.totalCount(), "料箱库应存 40 个石");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "入库后手上的石应被收走");

        InteractionResult taken = state.useWithoutItem(level, player, hit(abs));
        helper.assertTrue(taken.consumesAction(), "空手右键料箱穿梭库应取出");
        helper.assertValueEqual(0L, miniload.totalCount(), "取出后料箱库应空");
        helper.assertValueEqual(40, player.getInventory().countItem(Items.STONE), "取出的石应回到背包");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void asrs_manual_pallet_insert_and_extract(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos rel = new BlockPos(4, 1, 4);
        helper.setBlock(rel, MiStorageBlocks.ASRS_SINGLE.get().defaultBlockState());
        BlockPos abs = helper.absolutePos(rel);
        BlockState state = helper.getBlockState(rel);
        AsrsBlockEntity asrs = (AsrsBlockEntity) level.getBlockEntity(abs);

        ItemStack unit = pallet(level, 64);
        UUID id = PalletItem.palletId(unit);
        player.setItemInHand(InteractionHand.MAIN_HAND, unit.copy());
        ItemInteractionResult stored = state.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND),
                level, player, InteractionHand.MAIN_HAND, hit(abs));
        helper.assertTrue(stored.consumesAction(), "手持整托右键立体仓库应入库");
        helper.assertValueEqual(1, asrs.asrs().occupied(), "立体仓库应占 1 库位");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "入库后手上整托应被收走");

        InteractionResult taken = state.useWithoutItem(level, player, hit(abs));
        helper.assertTrue(taken.consumesAction(), "空手右键立体仓库应出库");
        helper.assertValueEqual(0, asrs.asrs().occupied(), "出库后库位应空");
        helper.assertTrue(id.equals(palletIdInInventory(player)), "出库的整托应回到背包且 id 不变");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void crate_gui_layout_uses_visible_rows_and_scroll(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        int[] tiers = {54, 81, 108};
        var blocks = new net.minecraft.world.level.block.Block[]{
                MiStorageBlocks.CRATE_IRON.get(),
                MiStorageBlocks.CRATE_STEEL.get(),
                MiStorageBlocks.CRATE_STAINLESS.get()};
        for (int t = 0; t < tiers.length; t++) {
            BlockPos rel = new BlockPos(4 + (t % 2), 1, 4 + (t / 2));
            helper.setBlock(rel, blocks[t].defaultBlockState());
            BlockPos abs = helper.absolutePos(rel);
            CrateBlockEntity crate = (CrateBlockEntity) level.getBlockEntity(abs);
            CrateMenu menu = new CrateMenu(0, player.getInventory(), crate);
            helper.assertValueEqual(tiers[t], menu.storageSlots(), "箱容量");
            // 玩家背包固定在可见区（最多 6 行）下方，不随总行数下移
            helper.assertValueEqual(18 + AbstractStorageMenu.MAX_VISIBLE_ROWS * 18 + 14,
                    menu.slots.get(tiers[t]).y, "玩家背包首槽 y 应固定在可见区下方");
            helper.assertValueEqual(18, menu.slots.get(0).y, "容器首行 y");
        }

        // 滚动：不锈钢箱 12 行，滚到第 3 行时只显示 3..8 行，其余槽挪到屏幕外且索引/容器槽号不变
        BlockPos rel = new BlockPos(4, 1, 5);
        CrateBlockEntity crate = (CrateBlockEntity) level.getBlockEntity(helper.absolutePos(rel));
        CrateMenu menu = new CrateMenu(0, player.getInventory(), crate);
        menu.setStorageSlotLayout(8, 18, 3, AbstractStorageMenu.MAX_VISIBLE_ROWS);
        helper.assertValueEqual(AbstractStorageMenu.HIDDEN_SLOT_Y, menu.slots.get(0).y, "第 0 行应滚出可见区");
        helper.assertValueEqual(AbstractStorageMenu.HIDDEN_SLOT_Y, menu.slots.get(26).y, "第 2 行应滚出可见区");
        Slot first = menu.slots.get(27);
        helper.assertValueEqual(18, first.y, "第 3 行应落在可见区首行");
        helper.assertValueEqual(27, first.index, "滚动后槽位索引不变");
        helper.assertValueEqual(27, first.getContainerSlot(), "滚动后容器槽号不变");
        helper.assertValueEqual(18 + 5 * 18, menu.slots.get(80).y, "第 8 行应落在可见区末行");
        helper.assertValueEqual(AbstractStorageMenu.HIDDEN_SLOT_Y, menu.slots.get(81).y, "第 9 行应滚出可见区");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void pallet_block_manual_load_and_unload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos rel = new BlockPos(4, 1, 4);
        helper.setBlock(rel, MiStorageBlocks.PALLET.get().defaultBlockState());
        BlockPos abs = helper.absolutePos(rel);
        BlockState state = helper.getBlockState(rel);
        PalletBlockEntity be = (PalletBlockEntity) level.getBlockEntity(abs);

        // 手持 64 铁锭右键：建记录并装货（托盘 16 堆容量）
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 64));
        ItemInteractionResult loaded = state.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND),
                level, player, InteractionHand.MAIN_HAND, hit(abs));
        helper.assertTrue(loaded.consumesAction(), "手持散件右键托盘应装货");
        helper.assertTrue(be.palletId() != null, "首次装货应建立托盘记录");
        PalletRecord record = PalletRegistry.get(level).get(be.palletId());
        helper.assertTrue(record != null, "登记簿应有该托记录");
        helper.assertValueEqual(64, record.count(), "装入 64 个");
        helper.assertValueEqual(Items.IRON_INGOT, record.item(), "记录物品种类");
        helper.assertTrue(record.container() == MiStorageBlocks.PALLET_ITEM.get() && record.capacityStacks() == 16,
                "托盘记录应带托盘容器与 16 堆容量");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "装货后手上应清空");

        // 再装一组
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 64));
        state.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), level, player,
                InteractionHand.MAIN_HAND, hit(abs));
        helper.assertValueEqual(128, PalletRegistry.get(level).get(be.palletId()).count(), "两组装 128 个");

        // 异种拒收且不吞物品
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COPPER_INGOT, 8));
        ItemInteractionResult wrong = state.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND),
                level, player, InteractionHand.MAIN_HAND, hit(abs));
        helper.assertValueEqual(ItemInteractionResult.FAIL, wrong, "一托一物：异种应拒收");
        helper.assertValueEqual(8, player.getMainHandItem().getCount(), "拒收不得吞物品");
        helper.assertValueEqual(128, PalletRegistry.get(level).get(be.palletId()).count(), "记录数量不变");

        // 空手右键：一次取回一组 64
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        InteractionResult taken = state.useWithoutItem(level, player, hit(abs));
        helper.assertTrue(taken.consumesAction(), "空手右键应取回一组");
        helper.assertValueEqual(64, player.getInventory().countItem(Items.IRON_INGOT), "取回 64 个铁锭");
        helper.assertValueEqual(64, PalletRegistry.get(level).get(be.palletId()).count(), "托盘剩 64 个");

        // 再取一次：记录清空并移除，托盘回到空托
        state.useWithoutItem(level, player, hit(abs));
        helper.assertValueEqual(128, player.getInventory().countItem(Items.IRON_INGOT), "再取 64 个共 128");
        helper.assertTrue(be.palletId() == null, "取空后托盘应回到空托");
        helper.assertTrue(PalletRegistry.get(level).get(record.id()) == null, "取空后登记簿记录应移除");

        // 满托上限：16 次 64 = 1024，第 17 组拒收
        for (int i = 0; i < 16; i++) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_INGOT, 64));
            state.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), level, player,
                    InteractionHand.MAIN_HAND, hit(abs));
        }
        helper.assertValueEqual(1024, PalletRegistry.get(level).get(be.palletId()).count(), "托盘满 16 堆 = 1024");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_INGOT, 64));
        ItemInteractionResult full = state.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND),
                level, player, InteractionHand.MAIN_HAND, hit(abs));
        helper.assertValueEqual(ItemInteractionResult.FAIL, full, "满托应拒收");
        helper.assertValueEqual(64, player.getMainHandItem().getCount(), "满托拒收不吞物品");

        // 物料笼：容量 27 堆
        BlockPos cageRel = new BlockPos(5, 1, 4);
        helper.setBlock(cageRel, MiStorageBlocks.CAGE.get().defaultBlockState());
        BlockPos cageAbs = helper.absolutePos(cageRel);
        PalletBlockEntity cageBe = (PalletBlockEntity) level.getBlockEntity(cageAbs);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_INGOT, 64));
        helper.getBlockState(cageRel).useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), level, player,
                InteractionHand.MAIN_HAND, hit(cageAbs));
        PalletRecord cageRecord = PalletRegistry.get(level).get(cageBe.palletId());
        helper.assertTrue(cageRecord != null && cageRecord.container() == MiStorageBlocks.CAGE_ITEM.get()
                && cageRecord.capacityStacks() == 27, "物料笼记录应带物料笼容器与 27 堆容量");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void pallet_block_sneak_pickup_keeps_id(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos rel = new BlockPos(4, 1, 4);
        helper.setBlock(rel, MiStorageBlocks.PALLET.get().defaultBlockState());
        BlockPos abs = helper.absolutePos(rel);
        BlockState state = helper.getBlockState(rel);
        PalletBlockEntity be = (PalletBlockEntity) level.getBlockEntity(abs);

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 64));
        state.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), level, player,
                InteractionHand.MAIN_HAND, hit(abs));
        UUID id = be.palletId();
        helper.assertTrue(id != null, "装货后应有托盘 UUID");

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setShiftKeyDown(true);
        InteractionResult picked = state.useWithoutItem(level, player, hit(abs));
        player.setShiftKeyDown(false);
        helper.assertTrue(picked.consumesAction(), "潜行空手右键应收起托盘方块");
        helper.assertTrue(level.getBlockState(abs).isAir(), "托盘方块应被收走");
        helper.assertTrue(id.equals(palletIdInInventory(player)), "收回的物品应保留同一 pallet_id");
        helper.assertTrue(PalletRegistry.get(level).get(id) != null, "收回物品后登记簿记录应保留");
        int palletCount = 0;
        for (ItemStack s : player.getInventory().items) {
            if (s.is(MiStorageBlocks.PALLET_ITEM.get())) {
                palletCount++;
            }
        }
        helper.assertValueEqual(1, palletCount, "背包里应只有 1 个整托物品（无重复掉落）");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void palletizer_accepts_empty_container_in_pallet_slot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(4, 1, 4);
        helper.setBlock(rel, MiStorageBlocks.PALLETIZER.get().defaultBlockState());
        BlockPos abs = helper.absolutePos(rel);
        PalletMachineBlockEntity palletizer = (PalletMachineBlockEntity) level.getBlockEntity(abs);

        helper.assertTrue(palletizer.canPlaceItem(PalletMachineBlockEntity.PALLET_SLOT,
                new ItemStack(MiStorageBlocks.PALLET_ITEM.get())), "托盘槽应接受空托盘");
        helper.assertTrue(palletizer.canPlaceItem(PalletMachineBlockEntity.PALLET_SLOT,
                new ItemStack(MiStorageBlocks.CAGE_ITEM.get())), "托盘槽应接受空物料笼");
        helper.assertFalse(palletizer.canPlaceItem(PalletMachineBlockEntity.PALLET_SLOT,
                new ItemStack(Items.IRON_INGOT)), "托盘槽仍拒收散件");

        // 空物料笼 + 16 槽 64 铁 → tick 产出带 UUID 的整笼，记录保留物料笼容器与 27 堆容量
        palletizer.setItem(PalletMachineBlockEntity.PALLET_SLOT, new ItemStack(MiStorageBlocks.CAGE_ITEM.get()));
        for (int slot = 0; slot < PalletMachineBlockEntity.LOOSE_SLOTS; slot++) {
            palletizer.setItem(slot, new ItemStack(Items.IRON_INGOT, 64));
        }
        palletizer.serverTick();
        ItemStack out = palletizer.palletSlot();
        UUID id = PalletItem.palletId(out);
        helper.assertTrue(out.is(MiStorageBlocks.CAGE_ITEM.get()) && id != null, "应产出带 UUID 的物料笼整托");
        PalletRecord record = PalletRegistry.get(level).get(id);
        helper.assertTrue(record != null, "应建登记簿记录");
        helper.assertValueEqual(1024, record.count(), "16 堆 = 1024 个");
        helper.assertTrue(record.container() == MiStorageBlocks.CAGE_ITEM.get() && record.capacityStacks() == 27,
                "记录保留物料笼容器与 27 堆容量");
        helper.succeed();
    }
}
