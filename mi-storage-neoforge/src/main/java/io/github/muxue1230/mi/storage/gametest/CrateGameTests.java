package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.block.CrateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.menu.CrateMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** WP3 工业箱竖切验收。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class CrateGameTests {
    private static final String TEMPLATE = "empty";

    private static ItemStack iron(int count) {
        return new ItemStack(Items.IRON_INGOT, count);
    }

    private static CrateBlockEntity place(GameTestHelper helper, Block block) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, block.defaultBlockState());
        return helper.getBlockEntity(pos);
    }

    // ---------------- 1. 插入/取出 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void crate_insert_extract(GameTestHelper helper) {
        CrateBlockEntity crate = place(helper, MiStorageBlocks.CRATE_IRON.get());

        ItemStack leftover = crate.removeItem(0, 0);
        helper.assertTrue(leftover.isEmpty(), "空箱取出应为空");

        crate.setItem(0, iron(64));
        helper.assertValueEqual(64, crate.getItem(0).getCount(), "槽 0 应有 64 个铁锭");
        helper.assertTrue(!crate.isEmpty(), "有物品时不应为空");

        ItemStack taken = crate.removeItem(0, 16);
        helper.assertValueEqual(16, taken.getCount(), "应取出 16 个");
        helper.assertValueEqual(48, crate.getItem(0).getCount(), "槽 0 应剩 48 个");

        crate.clearContent();
        helper.assertTrue(crate.isEmpty(), "清空后应为空");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void crate_clamps_to_item_max_stack(GameTestHelper helper) {
        CrateBlockEntity crate = place(helper, MiStorageBlocks.CRATE_IRON.get());
        crate.setItem(0, new ItemStack(Items.ENDER_PEARL, 64));
        helper.assertValueEqual(16, crate.getItem(0).getCount(),
                "槽内容按物品单堆上限截断（末影珍珠 16）");
        crate.setItem(1, iron(64));
        helper.assertValueEqual(64, crate.getItem(1).getCount(), "普通 64 堆不受影响");
        crate.clearContent();
        helper.succeed();
    }

    // ---------------- 2. 锁定格拒异种 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void crate_locked_slot_rejects_other_items(GameTestHelper helper) {
        CrateBlockEntity crate = place(helper, MiStorageBlocks.CRATE_IRON.get());

        crate.setItem(0, iron(8));
        crate.toggleLock(0);
        helper.assertTrue(crate.isLocked(0), "空手点击后槽 0 应被锁定");
        helper.assertValueEqual(Items.IRON_INGOT, crate.lockedItem(0), "锁定的应是铁锭");

        helper.assertTrue(crate.canPlaceItem(0, iron(1)), "锁定格应接受同种物品");
        helper.assertFalse(crate.canPlaceItem(0, new ItemStack(Items.COPPER_INGOT)),
                "锁定格必须拒绝异种物品");

        crate.toggleLock(0);
        helper.assertFalse(crate.isLocked(0), "再次点击应解锁");
        helper.assertTrue(crate.canPlaceItem(0, new ItemStack(Items.COPPER_INGOT)),
                "解锁后应接受任意物品");
        crate.clearContent();
        helper.succeed();
    }

    // ---------------- 3. 三档容量 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void crate_tiers_have_expected_capacity(GameTestHelper helper) {
        CrateBlockEntity ironCrate = place(helper, MiStorageBlocks.CRATE_IRON.get());
        helper.assertValueEqual(54, ironCrate.getContainerSize(), "铁箱容量应为 54");

        CrateBlockEntity steelCrate = place(helper, MiStorageBlocks.CRATE_STEEL.get());
        helper.assertValueEqual(81, steelCrate.getContainerSize(), "钢箱容量应为 81");

        CrateBlockEntity stainlessCrate = place(helper, MiStorageBlocks.CRATE_STAINLESS.get());
        helper.assertValueEqual(108, stainlessCrate.getContainerSize(), "不锈钢箱容量应为 108");
        helper.succeed();
    }

    // ---------------- 4. save/load 往返 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void crate_save_load_roundtrip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CrateBlockEntity crate = place(helper, MiStorageBlocks.CRATE_STEEL.get());
        crate.setItem(3, iron(37));
        crate.setItem(80, new ItemStack(Items.GOLD_INGOT, 5));
        crate.setLock(3, Items.IRON_INGOT);
        crate.setLabel("货架 A-1");

        CompoundTag tag = crate.saveWithoutMetadata(level.registryAccess());
        BlockState state = crate.getBlockState();
        CrateBlockEntity restored = new CrateBlockEntity(crate.getBlockPos(), state);
        restored.loadWithComponents(tag, level.registryAccess());

        helper.assertValueEqual(81, restored.getContainerSize(), "读档后容量应一致");
        helper.assertValueEqual(37, restored.getItem(3).getCount(), "槽 3 数量应一致");
        helper.assertTrue(restored.getItem(3).is(Items.IRON_INGOT), "槽 3 物品应一致");
        helper.assertValueEqual(5, restored.getItem(80).getCount(), "槽 80 数量应一致");
        helper.assertTrue(restored.isLocked(3), "槽 3 的锁应保留");
        helper.assertValueEqual(Items.IRON_INGOT, restored.lockedItem(3), "锁定的物品应一致");
        helper.assertValueEqual("货架 A-1", restored.label(), "命名牌标签应保留");
        crate.clearContent();
        helper.succeed();
    }

    // ---------------- 5. 拆除掉落守恒 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void crate_dismantle_drops_contents(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, MiStorageBlocks.CRATE_IRON.get().defaultBlockState());
        CrateBlockEntity crate = helper.getBlockEntity(pos);
        crate.setItem(0, iron(64));
        crate.setItem(1, iron(16));
        helper.assertValueEqual(80, crate.getItem(0).getCount() + crate.getItem(1).getCount(), "拆除前应有 80 个");

        helper.destroyBlock(pos);

        // 掉落经 QueuedDrops 分 tick 生成；用条件等待而非固定 tick，避免服务端卡顿导致偶发漏算
        GametestWait.waitUntil(helper,
                () -> DropProbe.count(helper.getLevel(), helper.absolutePos(pos), Items.IRON_INGOT) >= 80L,
                100, () -> {
            long total = DropProbe.take(helper.getLevel(), helper.absolutePos(pos), Items.IRON_INGOT);
            helper.assertValueEqual(80L, total, "拆除后掉落的铁锭总量应为 80");
            helper.succeed();
        });
    }

    // ---------------- 6. 满载存读档一致 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void crate_full_load_roundtrip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CrateBlockEntity crate = place(helper, MiStorageBlocks.CRATE_IRON.get());
        int slots = crate.getContainerSize();
        for (int i = 0; i < slots; i++) {
            crate.setItem(i, iron(64));
            crate.setLock(i, Items.IRON_INGOT);
        }
        crate.setLabel("满载箱");

        CompoundTag tag = crate.saveWithoutMetadata(level.registryAccess());
        BlockState state = crate.getBlockState();
        CrateBlockEntity restored = new CrateBlockEntity(crate.getBlockPos(), state);
        restored.loadWithComponents(tag, level.registryAccess());

        helper.assertValueEqual(slots, restored.getContainerSize(), "读档后容量一致");
        int total = 0;
        for (int i = 0; i < slots; i++) {
            helper.assertValueEqual(64, restored.getItem(i).getCount(), "槽 " + i + " 应仍为 64");
            helper.assertTrue(restored.getItem(i).is(Items.IRON_INGOT), "槽 " + i + " 应仍为铁锭");
            helper.assertTrue(restored.isLocked(i), "槽 " + i + " 锁应保留");
            helper.assertValueEqual(Items.IRON_INGOT, restored.lockedItem(i), "槽 " + i + " 锁定物品一致");
            total += restored.getItem(i).getCount();
        }
        helper.assertValueEqual(slots * 64, total, "满载总量一致");
        helper.assertValueEqual("满载箱", restored.label(), "标签保留");
        helper.assertFalse(restored.isEmpty(), "读档后不应为空");
        crate.clearContent();
        helper.succeed();
    }

    // ---------------- 7. 原版漏斗对接 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void crate_hopper_compat(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();

        // 上漏斗推入工业箱
        BlockPos pushCrateRel = new BlockPos(2, 2, 2);
        helper.setBlock(pushCrateRel, MiStorageBlocks.CRATE_IRON.get());
        BlockPos pushHopperRel = new BlockPos(2, 3, 2);
        helper.setBlock(pushHopperRel, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        HopperBlockEntity pushHopper = (HopperBlockEntity) level.getBlockEntity(helper.absolutePos(pushHopperRel));
        pushHopper.setItem(0, iron(8));

        // 下漏斗从工业箱拉取
        BlockPos pullCrateRel = new BlockPos(4, 2, 2);
        helper.setBlock(pullCrateRel, MiStorageBlocks.CRATE_IRON.get());
        CrateBlockEntity pullCrate = (CrateBlockEntity) level.getBlockEntity(helper.absolutePos(pullCrateRel));
        pullCrate.setItem(0, iron(8));
        BlockPos pullHopperRel = new BlockPos(4, 1, 2);
        helper.setBlock(pullHopperRel, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST));
        HopperBlockEntity pullHopper = (HopperBlockEntity) level.getBlockEntity(helper.absolutePos(pullHopperRel));

        BlockPos pushCrateAbs = helper.absolutePos(pushCrateRel);
        BlockPos pullCrateAbs = helper.absolutePos(pullCrateRel);
        java.util.List<io.github.muxue1230.mi.api.storage.StorageEvent> events = new java.util.ArrayList<>();
        io.github.muxue1230.mi.api.storage.StorageEvent.Listener listener = events::add;
        io.github.muxue1230.mi.api.MiApi.storage().addListener(listener);
        try {
            events.clear();

            // 漏斗每 8 tick 传 1 个，8 个约 64 tick
            helper.runAfterDelay(100, () -> {
                try {
                    CrateBlockEntity pushCrate = (CrateBlockEntity) level.getBlockEntity(pushCrateAbs);
                    helper.assertValueEqual(8, pushCrate.getItem(0).getCount(), "上漏斗应把 8 铁推入工业箱");
                    helper.assertValueEqual(0, pullCrate.getItem(0).getCount(), "下漏斗应从工业箱拉走 8 铁");
                    helper.assertValueEqual(8, pullHopper.getItem(0).getCount(), "下漏斗应装有 8 铁");
                    long stores = events.stream()
                            .filter(e -> e.kind() == io.github.muxue1230.mi.api.storage.StorageEvent.Kind.STORE
                                    && pushCrateAbs.equals(e.warehouse())
                                    && e.stack().is(Items.IRON_INGOT))
                            .mapToLong(e -> e.stack().getCount()).sum();
                    long retrieves = events.stream()
                            .filter(e -> e.kind() == io.github.muxue1230.mi.api.storage.StorageEvent.Kind.RETRIEVE
                                    && pullCrateAbs.equals(e.warehouse())
                                    && e.stack().is(Items.IRON_INGOT))
                            .mapToLong(e -> e.stack().getCount()).sum();
                    helper.assertValueEqual(8L, stores, "漏斗推入应推 STORE 8（仓库坐标=工业箱）");
                    helper.assertValueEqual(8L, retrieves, "漏斗拉取应推 RETRIEVE 8（仓库坐标=工业箱）");
                    pushCrate.clearContent();
                    pullHopper.clearContent();
                    helper.succeed();
                } finally {
                    io.github.muxue1230.mi.api.MiApi.storage().removeListener(listener);
                }
            });
        } catch (Throwable t) {
            io.github.muxue1230.mi.api.MiApi.storage().removeListener(listener);
            throw t;
        }
    }

    // ---------------- 8. ItemHandler 端口限速 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void crate_item_handler_is_rate_limited(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, MiStorageBlocks.CRATE_IRON.get().defaultBlockState());
        CrateBlockEntity crate = helper.getBlockEntity(pos);
        BlockPos abs = helper.absolutePos(pos);
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, abs, Direction.UP);
        helper.assertTrue(handler != null, "工业箱应暴露 ItemHandler 能力");

        // 耗空当前 tick 的令牌：同一 tick 真实插入被限速拒绝
        long now = level.getGameTime();
        long drained = crate.bucket().available(now);
        helper.assertTrue(drained > 0, "初始令牌桶应有令牌");
        crate.bucket().take(drained, now);
        ItemStack rejected = handler.insertItem(0, iron(1), false);
        helper.assertValueEqual(1, rejected.getCount(), "同一 tick 令牌耗尽后 insert 应被限速拒绝");
        helper.assertTrue(crate.isEmpty(), "被限速的插入不应写入容器");

        // 下一 tick 恢复吞吐：模拟调用不消耗令牌
        helper.runAfterDelay(1, () -> {
            helper.assertTrue(handler.insertItem(0, iron(1), true).isEmpty(), "模拟插入不消耗令牌");
            ItemStack accepted = handler.insertItem(0, iron(1), false);
            helper.assertTrue(accepted.isEmpty(), "下一 tick insert 应恢复");
            helper.assertValueEqual(1, crate.getItem(0).getCount(), "容器应有 1 个铁锭");

            // 再次耗空令牌：同一 tick 取出被拒绝
            long now2 = level.getGameTime();
            crate.bucket().take(crate.bucket().available(now2), now2);
            ItemStack noExtract = handler.extractItem(0, 1, false);
            helper.assertTrue(noExtract.isEmpty(), "同一 tick 令牌耗尽后 extract 应被限速拒绝");
            helper.assertValueEqual(1, crate.getItem(0).getCount(), "被限速的取出不应减少容器");

            // 再下一 tick 取出恢复
            helper.runAfterDelay(1, () -> {
                ItemStack out = handler.extractItem(0, 1, false);
                helper.assertValueEqual(1, out.getCount(), "下一 tick extract 应恢复");
                helper.assertTrue(crate.isEmpty(), "取出后容器应为空");
                helper.succeed();
            });
        });
    }

    // ---------------- 9. 人工 GUI 操作推存储事件 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void crate_gui_manual_move_fires_storage_events(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, MiStorageBlocks.CRATE_IRON.get().defaultBlockState());
        CrateBlockEntity crate = helper.getBlockEntity(pos);
        BlockPos abs = helper.absolutePos(pos);
        Player player = FakePlayerFactory.getMinecraft(level);
        player.getInventory().clearContent();

        java.util.List<io.github.muxue1230.mi.api.storage.StorageEvent> events = new java.util.ArrayList<>();
        io.github.muxue1230.mi.api.storage.StorageEvent.Listener listener = events::add;
        io.github.muxue1230.mi.api.MiApi.storage().addListener(listener);
        try {
            events.clear();

            CrateMenu menu = new CrateMenu(0, player.getInventory(), crate);
            // 手持 16 铁左键点空槽：放入箱子 → STORE 16
            menu.setCarried(iron(16));
            menu.clicked(0, 0, ClickType.PICKUP, player);
            helper.assertValueEqual(16, crate.getItem(0).getCount(), "点击后槽 0 应有 16 铁");
            helper.assertValueEqual(16L, sumEvents(events, abs,
                    io.github.muxue1230.mi.api.storage.StorageEvent.Kind.STORE, Items.IRON_INGOT),
                    "GUI 放入应推 STORE 16");

            // 空手点击锁定格只切换锁定、不改内容 → 不推事件
            long eventsBefore = events.size();
            menu.clicked(0, 0, ClickType.PICKUP, player);
            helper.assertTrue(crate.isLocked(0), "空手点击应锁定槽 0");
            helper.assertValueEqual(eventsBefore, (long) events.size(), "仅切换锁定不应推存储事件");
            menu.clicked(0, 0, ClickType.PICKUP, player);
            helper.assertFalse(crate.isLocked(0), "再点应解锁");

            // 手持物品点击有物品的槽：应正常放入，不能误判空手而切换锁定
            events.clear();
            menu.setCarried(iron(16));
            menu.clicked(0, 0, ClickType.PICKUP, player);
            helper.assertValueEqual(32, crate.getItem(0).getCount(), "手持 16 铁点击应叠加到 32");
            helper.assertFalse(crate.isLocked(0), "手持物品点击不应切换锁定");
            helper.assertValueEqual(16L, sumEvents(events, abs,
                    io.github.muxue1230.mi.api.storage.StorageEvent.Kind.STORE, Items.IRON_INGOT),
                    "手持放入应推 STORE 16");

            // Shift 点击槽 0：箱子 → 玩家背包 → RETRIEVE 32
            events.clear();
            menu.quickMoveStack(player, 0);
            helper.assertTrue(crate.isEmpty(), "Shift 点击后箱子应清空");
            helper.assertValueEqual(32L, sumEvents(events, abs,
                    io.github.muxue1230.mi.api.storage.StorageEvent.Kind.RETRIEVE, Items.IRON_INGOT),
                    "GUI Shift 取出应推 RETRIEVE 32");

            // 玩家快捷栏放 8 铁，Shift 点击搬入箱子 → STORE 8
            player.getInventory().clearContent();
            player.getInventory().setItem(0, iron(8));
            events.clear();
            int hotbarMenuSlot = crate.getContainerSize() + 27; // 27 格主背包之后是快捷栏
            menu.quickMoveStack(player, hotbarMenuSlot);
            helper.assertValueEqual(8, crate.getItem(0).getCount(), "Shift 点击应把 8 铁搬入箱子");
            helper.assertValueEqual(8L, sumEvents(events, abs,
                    io.github.muxue1230.mi.api.storage.StorageEvent.Kind.STORE, Items.IRON_INGOT),
                    "GUI Shift 放入应推 STORE 8");

            crate.clearContent();
            player.getInventory().clearContent();
        } finally {
            io.github.muxue1230.mi.api.MiApi.storage().removeListener(listener);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void crate_gui_clamps_to_item_max_stack(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, MiStorageBlocks.CRATE_IRON.get().defaultBlockState());
        CrateBlockEntity crate = helper.getBlockEntity(pos);
        Player player = FakePlayerFactory.getMinecraft(helper.getLevel());
        player.getInventory().clearContent();
        CrateMenu menu = new CrateMenu(0, player.getInventory(), crate);

        menu.setCarried(new ItemStack(Items.ENDER_PEARL, 64));
        menu.clicked(0, 0, ClickType.PICKUP, player);
        helper.assertValueEqual(16, crate.getItem(0).getCount(), "槽内末影珍珠应截断为 16");
        helper.assertValueEqual(48, menu.getCarried().getCount(), "剩余 48 应留在光标，不丢货");

        player.getInventory().setItem(0, new ItemStack(Items.ENDER_PEARL, 64));
        menu.quickMoveStack(player, crate.getContainerSize() + 27);
        helper.assertValueEqual(16, crate.getItem(1).getCount(), "Shift 搬入应只放 16");
        helper.assertValueEqual(48, player.getInventory().getItem(0).getCount(),
                "Shift 搬入剩余 48 应留在玩家槽");

        crate.clearContent();
        player.getInventory().clearContent();
        helper.succeed();
    }

    // ---------------- 10. 锁定格经更新包同步客户端 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void crate_lock_state_syncs_via_update_tag(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CrateBlockEntity crate = place(helper, MiStorageBlocks.CRATE_IRON.get());
        crate.setItem(0, iron(12));
        crate.toggleLock(0);
        crate.setLock(2, Items.COPPER_INGOT);

        CompoundTag syncTag = crate.getUpdateTag(level.registryAccess());
        CrateBlockEntity clientCopy = new CrateBlockEntity(crate.getBlockPos(), crate.getBlockState());
        clientCopy.loadWithComponents(syncTag, level.registryAccess());
        helper.assertTrue(clientCopy.isLocked(0), "更新包应携带槽 0 锁定状态供 GUI 描边");
        helper.assertValueEqual(Items.IRON_INGOT, clientCopy.lockedItem(0), "槽 0 锁定物品应为铁锭");
        helper.assertTrue(clientCopy.isLocked(2), "更新包应携带槽 2 锁定状态");
        helper.assertValueEqual(Items.COPPER_INGOT, clientCopy.lockedItem(2), "槽 2 锁定物品应为铜锭");
        helper.assertFalse(clientCopy.isLocked(1), "未锁定槽不应被标记为锁定");
        helper.assertValueEqual(12, clientCopy.getItem(0).getCount(),
                "更新包应同时携带槽内容，避免客户端界面被清空");
        helper.assertTrue(crate.getUpdatePacket() != null, "应能构造客户端更新包");

        crate.toggleLock(0);
        CompoundTag afterUnlock = crate.getUpdateTag(level.registryAccess());
        CrateBlockEntity clientAfterUnlock = new CrateBlockEntity(crate.getBlockPos(), crate.getBlockState());
        clientAfterUnlock.loadWithComponents(afterUnlock, level.registryAccess());
        helper.assertFalse(clientAfterUnlock.isLocked(0), "解锁后更新包应同步为未锁定");
        helper.assertTrue(clientAfterUnlock.isLocked(2), "解锁槽 0 不应影响槽 2 的锁");

        crate.clearContent();
        helper.succeed();
    }

    // ---------------- 11. 界面锁定格拒收异种（Slot.mayPlace 委托容器） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void crate_gui_locked_slot_rejects_other_items(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, MiStorageBlocks.CRATE_IRON.get().defaultBlockState());
        CrateBlockEntity crate = helper.getBlockEntity(pos);
        Player player = FakePlayerFactory.getMinecraft(helper.getLevel());
        player.getInventory().clearContent();
        CrateMenu menu = new CrateMenu(0, player.getInventory(), crate);

        crate.setItem(0, iron(8));
        crate.toggleLock(0);

        // 手持铜锭点击锁定格：被拒，铜锭留在光标，铁锭不受影响
        menu.setCarried(new ItemStack(Items.COPPER_INGOT, 4));
        menu.clicked(0, 0, ClickType.PICKUP, player);
        helper.assertValueEqual(8, crate.getItem(0).getCount(), "锁定格铁锭数量不变");
        helper.assertTrue(crate.getItem(0).is(Items.IRON_INGOT), "锁定格仍为铁锭");
        helper.assertValueEqual(4, menu.getCarried().getCount(), "被拒铜锭留在光标");

        // 手持同种铁锭点击锁定格：接受
        menu.setCarried(iron(4));
        menu.clicked(0, 0, ClickType.PICKUP, player);
        helper.assertValueEqual(12, crate.getItem(0).getCount(), "锁定格接受同种铁锭叠加到 12");
        helper.assertTrue(menu.getCarried().isEmpty(), "同种铁锭全部放入");

        // Shift 点击玩家背包里的铜锭：只能进未锁槽 1，不能进锁定槽 0
        player.getInventory().setItem(0, new ItemStack(Items.COPPER_INGOT, 16));
        menu.quickMoveStack(player, crate.getContainerSize() + 27);
        helper.assertValueEqual(12, crate.getItem(0).getCount(), "Shift 搬运不应改动锁定槽 0");
        helper.assertTrue(crate.getItem(1).is(Items.COPPER_INGOT), "铜锭应进未锁槽 1");
        helper.assertValueEqual(16, crate.getItem(1).getCount(), "槽 1 收到 16 铜锭");

        crate.clearContent();
        player.getInventory().clearContent();
        helper.succeed();
    }

    private static long sumEvents(java.util.List<io.github.muxue1230.mi.api.storage.StorageEvent> events,
            BlockPos warehouse, io.github.muxue1230.mi.api.storage.StorageEvent.Kind kind,
            net.minecraft.world.item.Item item) {
        return events.stream()
                .filter(e -> e.kind() == kind && warehouse.equals(e.warehouse()) && e.stack().is(item))
                .mapToLong(e -> e.stack().getCount())
                .sum();
    }
}