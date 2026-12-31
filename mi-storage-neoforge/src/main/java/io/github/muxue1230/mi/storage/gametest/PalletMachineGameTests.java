package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.logic.PalletPacking;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.menu.PalletMachineMenu;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

import java.util.UUID;

/** S1 码垛/拆垛：散件↔整托、一托一物、拆完回收空托、存读档、破坏掉落守恒。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class PalletMachineGameTests {

    private static final String TEMPLATE = "empty";

    public PalletMachineGameTests() {}

    private static PalletMachineBlockEntity place(GameTestHelper helper, BlockPos rel,
                                                  net.minecraft.world.level.block.Block block) {
        helper.setBlock(rel, block.defaultBlockState());
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof PalletMachineBlockEntity, "托盘机方块实体应存在");
        return (PalletMachineBlockEntity) level.getBlockEntity(abs);
    }

    // ---------------- 1. 码垛：16 堆散件 → 一托 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void palletizer_packs_full_pallet(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PalletMachineBlockEntity machine = place(helper, new BlockPos(2, 1, 2), MiStorageBlocks.PALLETIZER.get());
        IItemHandler handler = new InvWrapper(machine);
        helper.assertValueEqual(PalletMachineBlockEntity.SLOT_COUNT, handler.getSlots(), "16 散件槽 + 1 托盘槽");

        // 未满一托不产出；异种散料拒收
        helper.assertTrue(handler.insertItem(0, new ItemStack(Items.IRON_INGOT, 64), false).isEmpty(), "散件槽应能进料");
        helper.assertValueEqual(64, handler.insertItem(1, new ItemStack(Items.COPPER_INGOT, 64), false).getCount(),
                "一托一物：已有铁锭时拒收铜锭");
        helper.assertTrue(handler.insertItem(16, new ItemStack(Items.IRON_INGOT, 64), false).getCount() == 64,
                "托盘槽不应接受散件");
        helper.assertValueEqual(1, handler.insertItem(1, new ItemStack(Items.IRON_SWORD), false).getCount(),
                "不可堆叠物品不能码垛");
        machine.serverTick();
        helper.assertTrue(machine.palletSlot().isEmpty(), "未满 1024 个不应产出整托");

        // 再补 15 堆 → 1024 个，tick 后产出一托
        for (int slot = 1; slot < PalletPacking.PALLET_STACKS; slot++) {
            helper.assertTrue(handler.insertItem(slot, new ItemStack(Items.IRON_INGOT, 64), false).isEmpty(),
                    "第 " + slot + " 槽应能进料");
        }
        machine.serverTick();
        ItemStack pallet = machine.palletSlot();
        helper.assertFalse(pallet.isEmpty(), "满 1024 个应产出整托");
        helper.assertTrue(pallet.is(MiStorageBlocks.PALLET_ITEM.get()), "产出应是托盘物品");
        UUID id = PalletItem.palletId(pallet);
        helper.assertTrue(id != null, "整托应带托盘 UUID");
        PalletRecord record = PalletRegistry.get(level).get(id);
        helper.assertTrue(record != null, "登记簿应有该托记录");
        helper.assertTrue(record.item() == Items.IRON_INGOT, "记录物品应为铁锭");
        helper.assertValueEqual(1024, record.count(), "一托 16 堆 = 1024 个");
        for (int slot = 0; slot < PalletPacking.PALLET_STACKS; slot++) {
            helper.assertTrue(machine.getItem(slot).isEmpty(), "码垛后散件槽应清空");
        }
        helper.assertTrue(Math.abs(machine.readControl("MODE") - 0.0) < 1e-9, "码垛机 MODE=0");
        helper.assertTrue(Math.abs(machine.readControl("LOOSE") - 0.0) < 1e-9, "码垛后散件 LOOSE=0");
        helper.assertTrue(Math.abs(machine.readControl("PALLET") - 1.0) < 1e-9, "托盘槽占用 PALLET=1");
        helper.assertTrue(Math.abs(machine.readControl("SLOTS") - 17.0) < 1e-9, "ControlPoint SLOTS=17");
        helper.assertTrue(Math.abs(machine.readControl("OCCUPIED") - 1.0) < 1e-9, "ControlPoint OCCUPIED=1");
        helper.assertTrue(Math.abs(machine.readControl("TOTAL") - 1.0) < 1e-9, "ControlPoint TOTAL=1");

        // 托盘槽可取出整托，取出后不能再向托盘槽放散件
        ItemStack taken = handler.extractItem(16, 1, false);
        helper.assertTrue(taken.is(MiStorageBlocks.PALLET_ITEM.get()) && id.equals(PalletItem.palletId(taken)),
                "应能取出带同一 UUID 的整托");
        helper.assertTrue(machine.palletSlot().isEmpty(), "取出后托盘槽为空");
        helper.succeed();
    }

    // ---------------- 2. 拆垛：整托 → 散件 + 回收空托（含料笼跨 tick） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void depalletizer_unpacks_and_recycles_empty_pallet(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PalletMachineBlockEntity machine = place(helper, new BlockPos(2, 1, 2), MiStorageBlocks.DEPALLETIZER.get());
        IItemHandler handler = new InvWrapper(machine);

        // 标准托盘 1024 个铁锭
        UUID palletId = PalletRegistry.get(level).create(Items.IRON_INGOT, 1024, null);
        ItemStack pallet = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), palletId);
        helper.assertValueEqual(64, handler.insertItem(0, new ItemStack(Items.IRON_INGOT, 64), false).getCount(),
                "拆垛机散件槽不应接受散件");
        helper.assertTrue(handler.insertItem(16, pallet, false).isEmpty(), "托盘槽应接受带 UUID 的整托");
        helper.assertValueEqual(64, handler.insertItem(16, new ItemStack(Items.IRON_INGOT, 64), false).getCount(),
                "托盘槽不接受无 UUID 的散件");

        machine.serverTick();
        long out = 0;
        for (int slot = 0; slot < PalletPacking.PALLET_STACKS; slot++) {
            ItemStack stack = machine.getItem(slot);
            helper.assertTrue(stack.isEmpty() || stack.is(Items.IRON_INGOT), "拆出应是铁锭");
            out += stack.getCount();
        }
        helper.assertValueEqual(1024L, out, "应拆出 1024 个铁锭");
        helper.assertTrue(PalletRegistry.get(level).get(palletId) == null, "拆完登记簿记录应移除");
        ItemStack emptyPallet = machine.palletSlot();
        helper.assertTrue(emptyPallet.is(MiStorageBlocks.PALLET_ITEM.get()) && PalletItem.palletId(emptyPallet) == null,
                "拆完托盘槽应变成空托");
        helper.assertTrue(handler.extractItem(16, 1, false).is(MiStorageBlocks.PALLET_ITEM.get()), "空托可取出回收");
        long ironOut = 0;
        for (int slot = 0; slot < PalletPacking.PALLET_STACKS; slot++) {
            ironOut += handler.extractItem(slot, 64, false).getCount();
        }
        helper.assertValueEqual(1024L, ironOut, "取走第一托拆出的 1024 个铁锭");

        // 物料笼 27 堆 = 1728 个：一次放不下 16 槽，跨 tick 增量拆
        UUID cageId = PalletRegistry.get(level).create(Items.GOLD_INGOT, 1728, null,
                MiStorageBlocks.CAGE_ITEM.get(), 27);
        ItemStack cage = PalletItem.withPallet(MiStorageBlocks.CAGE_ITEM.get(), cageId);
        helper.assertTrue(handler.insertItem(16, cage, false).isEmpty(), "托盘槽应接受料笼");
        machine.serverTick();
        long first = 0;
        for (int slot = 0; slot < PalletPacking.PALLET_STACKS; slot++) {
            first += machine.getItem(slot).getCount();
        }
        helper.assertValueEqual(1024L, first, "一次最多拆 16 槽 = 1024 个");
        PalletRecord remaining = PalletRegistry.get(level).get(cageId);
        helper.assertTrue(remaining != null, "未拆完记录应保留");
        helper.assertValueEqual(704, remaining.count(), "1728 - 1024 = 704");
        helper.assertTrue(remaining.container() == MiStorageBlocks.CAGE_ITEM.get()
                && remaining.capacityStacks() == 27, "部分拆垛不得丢容器/容量");

        // 取走全部 16 槽散件腾出空间，再 tick → 拆完，原位换空料笼
        long extracted = 0;
        for (int slot = 0; slot < PalletPacking.PALLET_STACKS; slot++) {
            extracted += handler.extractItem(slot, 64, false).getCount();
        }
        helper.assertValueEqual(1024L, extracted, "取走 16 槽 = 1024 个");
        machine.serverTick();
        long totalOut = 0;
        for (int slot = 0; slot < PalletPacking.PALLET_STACKS; slot++) {
            totalOut += machine.getItem(slot).getCount();
        }
        helper.assertValueEqual(704L, totalOut, "剩余 704 全部拆出");
        helper.assertValueEqual(1728L, extracted + totalOut, "守恒：已取 + 拆出 == 原托 1728");
        helper.assertTrue(PalletRegistry.get(level).get(cageId) == null, "拆完记录移除");
        ItemStack emptyCage = machine.palletSlot();
        helper.assertTrue(emptyCage.is(MiStorageBlocks.CAGE_ITEM.get()) && PalletItem.palletId(emptyCage) == null,
                "拆完应回收空料笼");
        helper.succeed();
    }

    // ---------------- 3. 存读档 + 破坏掉落守恒 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void pallet_machine_save_load_and_drop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        PalletMachineBlockEntity machine = place(helper, rel, MiStorageBlocks.PALLETIZER.get());
        IItemHandler handler = new InvWrapper(machine);
        helper.assertTrue(handler.insertItem(0, new ItemStack(Items.GOLD_INGOT, 64), false).isEmpty(), "进 64 金锭");
        helper.assertTrue(handler.insertItem(1, new ItemStack(Items.GOLD_INGOT, 30), false).isEmpty(), "进 30 金锭");

        // 存读档
        CompoundTag tag = machine.saveWithFullMetadata(level.registryAccess());
        BlockPos abs = helper.absolutePos(rel);
        PalletMachineBlockEntity copy = new PalletMachineBlockEntity(abs, level.getBlockState(abs));
        copy.loadWithComponents(tag, level.registryAccess());
        helper.assertValueEqual(64, copy.getItem(0).getCount(), "读档后槽 0 一致");
        helper.assertValueEqual(30, copy.getItem(1).getCount(), "读档后槽 1 一致");
        helper.assertTrue(copy.getItem(0).is(Items.GOLD_INGOT), "读档后物品种类一致");

        // 破坏方块：全部内容掉落（守恒）；掉落走 QueuedDrops 分 tick 生成，等 5 tick 后核对
        helper.assertTrue(level.destroyBlock(abs, false), "破坏码垛机应成功");
        GametestWait.waitUntil(helper,
                () -> DropProbe.count(level, abs, Items.GOLD_INGOT) >= 94L, 100, () -> {
            long dropped = DropProbe.count(level, abs, Items.GOLD_INGOT);
            helper.assertValueEqual(94L, dropped, "破坏应掉落全部 94 个散件");
            helper.succeed();
        });
    }

    // ---------------- 4. 能力路径托盘槽上限 1（不吞货） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void pallet_machine_capability_clamps_pallet_slot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        PalletMachineBlockEntity machine = place(helper, rel, MiStorageBlocks.DEPALLETIZER.get());
        BlockPos abs = helper.absolutePos(rel);
        IItemHandler handler = level.getCapability(
                net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
                abs, net.minecraft.core.Direction.UP);
        helper.assertTrue(handler != null, "拆垛机应暴露 ItemHandler 能力");
        helper.assertValueEqual(1, handler.getSlotLimit(PalletMachineBlockEntity.PALLET_SLOT),
                "托盘槽单格上限应为 1");

        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, 128, null);
        ItemStack two = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
        two.setCount(2);
        ItemStack leftover = handler.insertItem(PalletMachineBlockEntity.PALLET_SLOT, two, false);
        helper.assertValueEqual(1, leftover.getCount(), "一次塞 2 个同 UUID 整托应退回 1 个（不吞货）");
        helper.assertValueEqual(1, machine.palletSlot().getCount(), "托盘槽只应保留 1 个");
        helper.assertTrue(id.equals(PalletItem.palletId(machine.palletSlot())), "保留的整托 UUID 一致");
        helper.assertValueEqual(2, machine.palletSlot().getCount() + leftover.getCount(),
                "守恒：槽内 1 + 退回 1 == 原 2");
        helper.succeed();
    }

    // ---------------- 5. 界面：Shift 搬运与托盘槽规则 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void pallet_machine_gui_quickmove_and_slot_rules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PalletMachineBlockEntity palletizer = place(helper, new BlockPos(2, 1, 2), MiStorageBlocks.PALLETIZER.get());
        Player player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        player.getInventory().clearContent();
        PalletMachineMenu menu = new PalletMachineMenu(0, player.getInventory(), palletizer);
        helper.assertValueEqual(PalletMachineBlockEntity.SLOT_COUNT + 36, menu.slots.size(),
                "界面应为 17 容器槽 + 36 玩家槽");

        // 快捷栏放 64 铁，Shift 点击搬入散件槽
        player.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        menu.quickMoveStack(player, PalletMachineBlockEntity.SLOT_COUNT + 27);
        helper.assertValueEqual(64, palletizer.getItem(0).getCount(), "Shift 点击应把 64 铁搬入散件槽");
        helper.assertTrue(player.getInventory().getItem(0).isEmpty(), "玩家快捷栏应清空");

        // 手持散件点击托盘槽：槽位 mayPlace 委托容器 canPlaceItem → 拒绝（托盘槽不收散件）
        helper.assertFalse(palletizer.canPlaceItem(PalletMachineBlockEntity.PALLET_SLOT,
                new ItemStack(Items.IRON_INGOT)), "canPlaceItem 应拒绝托盘槽放散件");
        helper.assertFalse(menu.slots.get(PalletMachineBlockEntity.PALLET_SLOT)
                        .mayPlace(new ItemStack(Items.IRON_INGOT)),
                "托盘槽 Slot.mayPlace 应委托 canPlaceItem 拒绝散件");
        menu.setCarried(new ItemStack(Items.IRON_INGOT, 8));
        menu.clicked(PalletMachineBlockEntity.PALLET_SLOT, 0, ClickType.PICKUP, player);
        helper.assertTrue(palletizer.palletSlot().isEmpty(), "托盘槽不应接受散件");
        helper.assertValueEqual(8, menu.getCarried().getCount(), "被拒后光标应保持 8 铁");

        // 散件槽：拒收托盘物品、拒收异种散料（一托一物）
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, 1024, null);
        menu.setCarried(PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id));
        menu.clicked(1, 0, ClickType.PICKUP, player);
        helper.assertTrue(palletizer.getItem(1).isEmpty(), "散件槽不应接受整托物品");
        menu.setCarried(new ItemStack(Items.COPPER_INGOT, 8));
        menu.clicked(1, 0, ClickType.PICKUP, player);
        helper.assertTrue(palletizer.getItem(1).isEmpty(), "已有铁锭时散件槽不应接受铜锭");
        helper.assertValueEqual(8, menu.getCarried().getCount(), "被拒的铜锭应留在光标");

        // 托盘槽有整托：Shift 点击取出到玩家背包并保留 pallet_id
        palletizer.setItem(PalletMachineBlockEntity.PALLET_SLOT,
                PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id));
        menu.setCarried(ItemStack.EMPTY);
        player.getInventory().clearContent();
        menu.quickMoveStack(player, PalletMachineBlockEntity.PALLET_SLOT);
        helper.assertTrue(palletizer.palletSlot().isEmpty(), "Shift 点击后托盘槽应清空");
        boolean found = false;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (id.equals(PalletItem.palletId(s))) {
                found = true;
            }
        }
        helper.assertTrue(found, "整托应进入玩家背包并保留 pallet_id");

        // 拆垛机界面：散件槽拒收手动放入；托盘槽只收登记簿有记录的整托
        PalletMachineBlockEntity depalletizer = place(helper, new BlockPos(4, 1, 2),
                MiStorageBlocks.DEPALLETIZER.get());
        player.getInventory().clearContent();
        PalletMachineMenu depMenu = new PalletMachineMenu(1, player.getInventory(), depalletizer);
        depMenu.setCarried(new ItemStack(Items.IRON_INGOT, 8));
        depMenu.clicked(0, 0, ClickType.PICKUP, player);
        helper.assertTrue(depalletizer.getItem(0).isEmpty(), "拆垛机散件槽不应接受手动放入");
        depMenu.clicked(PalletMachineBlockEntity.PALLET_SLOT, 0, ClickType.PICKUP, player);
        helper.assertTrue(depalletizer.palletSlot().isEmpty(), "拆垛机托盘槽不应接受散件");
        UUID unknown = UUID.randomUUID();
        depMenu.setCarried(PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), unknown));
        depMenu.clicked(PalletMachineBlockEntity.PALLET_SLOT, 0, ClickType.PICKUP, player);
        helper.assertTrue(depalletizer.palletSlot().isEmpty(), "拆垛机托盘槽不应接受登记簿无记录的整托");
        UUID id2 = PalletRegistry.get(level).create(Items.IRON_INGOT, 64, null);
        depMenu.setCarried(PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id2));
        depMenu.clicked(PalletMachineBlockEntity.PALLET_SLOT, 0, ClickType.PICKUP, player);
        helper.assertTrue(id2.equals(PalletItem.palletId(depalletizer.palletSlot())),
                "拆垛机托盘槽应接受有记录的整托");
        depMenu.setCarried(ItemStack.EMPTY);
        depalletizer.clearContent();
        palletizer.clearContent();
        player.getInventory().clearContent();
        helper.succeed();
    }

    // ---------------- 6. 界面托盘槽单格上限 1：放多只空托不吞货 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void pallet_machine_gui_pallet_slot_clamps_empty_pallet_stack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PalletMachineBlockEntity palletizer = place(helper, new BlockPos(2, 1, 2), MiStorageBlocks.PALLETIZER.get());
        Player player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        player.getInventory().clearContent();
        PalletMachineMenu menu = new PalletMachineMenu(0, player.getInventory(), palletizer);

        // 1. 光标拿着 8 只空托盘左键点击托盘槽：只放入 1 只，光标保留 7 只（不得吞掉 7 只）
        menu.setCarried(new ItemStack(MiStorageBlocks.PALLET_ITEM.get(), 8));
        menu.clicked(PalletMachineBlockEntity.PALLET_SLOT, 0, ClickType.PICKUP, player);
        helper.assertValueEqual(1, palletizer.palletSlot().getCount(), "托盘槽只应放入 1 只空托盘");
        helper.assertValueEqual(7, menu.getCarried().getCount(), "其余 7 只空托盘应留在光标，不得被吞");

        // 2. Shift 搬运 8 只空托盘到空托盘槽：同样只搬 1 只，快捷栏保留 7 只
        palletizer.setItem(PalletMachineBlockEntity.PALLET_SLOT, ItemStack.EMPTY);
        menu.setCarried(ItemStack.EMPTY);
        player.getInventory().setItem(0, new ItemStack(MiStorageBlocks.PALLET_ITEM.get(), 8));
        menu.quickMoveStack(player, PalletMachineBlockEntity.SLOT_COUNT + 27);
        helper.assertValueEqual(1, palletizer.palletSlot().getCount(), "Shift 搬运到托盘槽只应放入 1 只");
        helper.assertValueEqual(7, player.getInventory().getItem(0).getCount(), "其余 7 只空托盘应留在快捷栏");

        palletizer.clearContent();
        player.getInventory().clearContent();
        helper.succeed();
    }
}
