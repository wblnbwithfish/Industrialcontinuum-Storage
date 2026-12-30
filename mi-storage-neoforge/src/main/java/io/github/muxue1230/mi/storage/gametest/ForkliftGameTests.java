package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.MiStorageEntities;
import io.github.muxue1230.mi.storage.neoforge.forklift.ForkliftEntity;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** S1 收尾：托盘叉车（拾放守恒 / 货架往返 / 可骑乘）。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class ForkliftGameTests {

    private static final String TEMPLATE = "empty";

    public ForkliftGameTests() {}

    private static ItemStack pallet(ServerLevel level, int count) {
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, count, null);
        return PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
    }

    private static ForkliftEntity spawnForklift(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(new BlockPos(2, 2, 2));
        ForkliftEntity f = new ForkliftEntity(MiStorageEntities.FORKLIFT.get(), level);
        f.moveTo(abs.getX() + 0.5D, abs.getY(), abs.getZ() + 0.5D, 0.0F, 0.0F);
        level.addFreshEntity(f);
        if (!level.getEntity(f.getId()).isAlive()) {
            helper.fail("叉车没生成出来");
        }
        return f;
    }

    private static RollerBlockEntity placeRoller(GameTestHelper helper, BlockPos rel) {
        helper.setBlock(rel, MiStorageBlocks.ROLLER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.EAST));
        if (helper.getLevel().getBlockEntity(helper.absolutePos(rel)) instanceof RollerBlockEntity r) {
            return r;
        }
        helper.fail("辊筒没创建");
        return null;
    }

    // ---------------- 1. 拾放守恒 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void forklift_pick_place_conservation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper);
        RollerBlockEntity from = placeRoller(helper, new BlockPos(1, 1, 1));
        RollerBlockEntity to = placeRoller(helper, new BlockPos(3, 1, 1));
        BlockPos fromAbs = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos toAbs = helper.absolutePos(new BlockPos(3, 1, 1));

        helper.assertTrue(from.insert(pallet(level, 64), false).isEmpty(), "源辊筒应有 1 个整托");
        helper.assertTrue(forklift.isEmpty(), "叉车初始应为空");

        // 拾取
        helper.assertTrue(forklift.pickFrom(level, fromAbs), "应从辊筒取到整托");
        helper.assertTrue(from.isEmpty(), "拾取后源辊筒应为空");
        helper.assertFalse(forklift.isEmpty(), "叉车应载着 1 托");
        helper.assertValueEqual(1, forklift.count(s -> true), "叉车槽应有 1 个单元");

        // 满槽时再拾取应被拒
        helper.assertFalse(forklift.pickFrom(level, toAbs), "叉车槽已占时不应再拾取");

        // 放置
        helper.assertTrue(forklift.placeInto(level, toAbs), "应能放进目标辊筒");
        helper.assertTrue(forklift.isEmpty(), "放置后叉车应为空");
        helper.assertFalse(to.isEmpty(), "目标辊筒应收到整托");

        // 守恒：全链路只有一个单元
        int total = (from.isEmpty() ? 0 : 1) + (forklift.isEmpty() ? 0 : 1) + (to.isEmpty() ? 0 : 1);
        helper.assertValueEqual(1, total, "守恒：源+叉车+目标 始终只有 1 个整托");
        to.extract(s -> true, 1, false);
        forklift.discard();
        helper.succeed();
    }

    // ---------------- 2. 货架往返（三表自洽） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void forklift_rack_roundtrip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper);

        BlockPos hostRel = new BlockPos(4, 1, 1);
        helper.setBlock(hostRel, MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos hostAbs = helper.absolutePos(hostRel);
        helper.assertTrue(level.getBlockEntity(hostAbs) instanceof RackControllerBlockEntity, "控制器应存在");
        RackControllerBlockEntity host = (RackControllerBlockEntity) level.getBlockEntity(hostAbs);
        RackStorage storage = host.storage();
        PalletRegistry registry = PalletRegistry.get(level);

        // 架上先放一托 96 个
        UUID id = registry.create(Items.IRON_INGOT, 96, null);
        helper.assertTrue(storage.insertPallet(registry.get(id)) >= 0, "整托应能上架");
        helper.assertValueEqual(1, storage.index().occupied(), "占用 1 库位");
        helper.assertValueEqual(96L, storage.summary().count(Items.IRON_INGOT), "summary 应记 96");

        java.util.List<io.github.muxue1230.mi.api.storage.StorageEvent> events = new java.util.ArrayList<>();
        io.github.muxue1230.mi.api.storage.StorageEvent.Listener listener = events::add;
        io.github.muxue1230.mi.api.MiApi.storage().addListener(listener);
        try {
            events.clear();

            // 架 → 车
            helper.assertTrue(forklift.pickFrom(level, hostAbs), "应从货架取到整托");
            helper.assertValueEqual(0, storage.index().occupied(), "取走后库位应释放");
            helper.assertValueEqual(0L, storage.summary().count(Items.IRON_INGOT), "汇总表应清零");
            helper.assertValueEqual(id, PalletItem.palletId(forklift.unit()),
                    "叉车上的托盘 UUID 应与原托一致");
            helper.assertTrue(registry.get(id) != null, "登记簿记录应保留");
            long retrieves = events.stream()
                    .filter(e -> e.kind() == io.github.muxue1230.mi.api.storage.StorageEvent.Kind.RETRIEVE
                            && hostAbs.equals(e.warehouse())
                            && id.equals(PalletItem.palletId(e.stack())))
                    .count();
            helper.assertValueEqual(1L, retrieves, "叉车取整托应推 RETRIEVE 事件（仓库坐标=控制器）");

            // 车 → 架
            helper.assertTrue(forklift.placeInto(level, hostAbs), "应能放回货架");
            helper.assertValueEqual(1, storage.index().occupied(), "放回后占用 1 库位");
            helper.assertValueEqual(96L, storage.summary().count(Items.IRON_INGOT), "summary 应恢复 96");
            helper.assertValueEqual(96L, storage.totalCount(), "总量应恢复 96");
            helper.assertTrue(forklift.isEmpty(), "放回后叉车应为空");
            long stores = events.stream()
                    .filter(e -> e.kind() == io.github.muxue1230.mi.api.storage.StorageEvent.Kind.STORE
                            && hostAbs.equals(e.warehouse())
                            && id.equals(PalletItem.palletId(e.stack())))
                    .count();
            helper.assertValueEqual(1L, stores, "叉车放整托应推 STORE 事件（仓库坐标=控制器）");
            PalletRecord back = registry.get(id);
            helper.assertTrue(back != null, "登记簿记录应仍在");
            helper.assertValueEqual(96, back.count(), "登记簿数量应仍为 96");

            // 物料笼整笼进架 / 叉车取放应保留笼身份与 27 堆容量
            helper.assertTrue(storage.extractPallet(0) != null, "清空原托盘库位");
            UUID cageId = registry.create(Items.GOLD_INGOT, 864, null, MiStorageBlocks.CAGE_ITEM.get(), 27);
            helper.assertTrue(storage.insertPallet(registry.get(cageId)) >= 0, "物料笼可上架");
            helper.assertTrue(forklift.pickFrom(level, hostAbs), "应从货架取到物料笼");
            helper.assertTrue(forklift.unit().is(MiStorageBlocks.CAGE_ITEM.get()), "取回仍是物料笼而非托盘");
            helper.assertTrue(forklift.placeInto(level, hostAbs), "物料笼应能放回");
            helper.assertTrue(storage.extractPallet(0) != null, "可整笼取出");
            PalletRecord cage = registry.get(cageId);
            helper.assertTrue(cage.container() == MiStorageBlocks.CAGE_ITEM.get() && cage.capacityStacks() == 27,
                    "登记簿保留笼容器与 27 堆");
        } finally {
            io.github.muxue1230.mi.api.MiApi.storage().removeListener(listener);
        }
        forklift.discard();
        helper.succeed();
    }

    // ---------------- 4. 破坏/移除掉出所载整托 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void forklift_destroy_drops_unit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper);
        PalletRegistry registry = PalletRegistry.get(level);

        java.util.UUID pid = registry.create(Items.IRON_INGOT, 48, null);
        ItemStack unit = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid);
        helper.assertTrue(forklift.insert(unit, false).isEmpty(), "叉车应装载 1 个整托");

        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(
                helper.absolutePos(new BlockPos(2, 2, 2))).inflate(8.0D);
        int before = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).size();

        // 破坏/移除叉车
        forklift.discard();

        int after = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).size();
        helper.assertValueEqual(before + 1, after, "叉车被移除应恰好掉出 1 个物品实体");
        helper.assertTrue(forklift.isEmpty(), "移除后叉车槽应已清空");

        boolean found = false;
        for (var item : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box)) {
            java.util.UUID dropped = PalletItem.palletId(item.getItem());
            if (pid.equals(dropped)) {
                found = true;
                item.discard();
            }
        }
        helper.assertTrue(found, "掉出的物品应是带原 pallet_id 的那个整托");
        helper.assertTrue(registry.get(pid) != null, "登记簿记录应保留（内容靠 UUID 回查）");
        helper.succeed();
    }

    // ---------------- 5. 玩家可骑乘叉车（真实断言，非诊断打印） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void forklift_player_can_ride(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper);
        // FakePlayer 覆写了 startRiding（恒 false），骑乘断言要用 GameTest 的 mock 玩家
        Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);

        helper.assertTrue(forklift.debugCanAddPassenger(player), "叉车应允许玩家作为乘客");
        helper.assertTrue(player.startRiding(forklift, true), "玩家 startRiding 叉车应成功");
        helper.assertTrue(player.getVehicle() == forklift, "玩家坐骑应为该叉车");
        helper.assertValueEqual(1, forklift.getPassengers().size(), "叉车应载有 1 名乘客");
        player.stopRiding();
        helper.assertFalse(player.isPassenger(), "下坐骑后玩家不应仍在乘客位");
        forklift.discard();
        helper.succeed();
    }

    // ---------------- 6. 区块卸载路径不掉托（防复制） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void forklift_unload_no_drop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper);
        PalletRegistry registry = PalletRegistry.get(level);

        java.util.UUID pid = registry.create(Items.IRON_INGOT, 24, null);
        ItemStack unit = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid);
        helper.assertTrue(forklift.insert(unit, false).isEmpty(), "叉车应装载 1 个整托");

        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(
                helper.absolutePos(new BlockPos(2, 2, 2))).inflate(8.0D);
        int before = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).size();

        // 区块卸载/存盘路径：不该掉托（掉了就是复制 —— 实体还会被存回磁盘）
        forklift.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);

        int after = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).size();
        helper.assertValueEqual(before, after, "UNLOADED_TO_CHUNK 路径不应掉出任何物品实体");
        helper.succeed();
    }

    // ---------------- 7. 地面托盘 / 物料笼方块拾放 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void forklift_picks_and_places_ground_pallet_blocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper);
        BlockPos cageRel = new BlockPos(1, 1, 1);
        helper.setBlock(cageRel, MiStorageBlocks.CAGE.get().defaultBlockState());
        BlockPos cageAbs = helper.absolutePos(cageRel);
        PalletBlockEntity cageBe = (PalletBlockEntity) level.getBlockEntity(cageAbs);
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, 864, null,
                MiStorageBlocks.CAGE_ITEM.get(), 27);
        cageBe.setPalletId(id);

        // 提走地面物料笼方块：方块移除、记录/容器随物品保留、不额外掉落
        helper.assertTrue(forklift.pickFrom(level, cageAbs), "应从地面物料笼方块取到整笼");
        helper.assertTrue(level.getBlockState(cageAbs).isAir(), "取走后地面方块应移除");
        helper.assertFalse(forklift.isEmpty(), "叉车应载着 1 笼");
        helper.assertTrue(forklift.unit().getItem() == MiStorageBlocks.CAGE_ITEM.get(), "提走的是物料笼物品");
        helper.assertValueEqual(id, PalletItem.palletId(forklift.unit()), "保留 pallet_id");
        AABB box = new AABB(cageAbs).inflate(1.5);
        helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, box).isEmpty(), "提走不应重复掉落");

        // 放到另一处空位 → 生成物料笼方块并绑定同一记录
        BlockPos dropRel = new BlockPos(4, 1, 1);
        BlockPos dropAbs = helper.absolutePos(dropRel);
        helper.assertTrue(forklift.placeInto(level, dropAbs), "应能把整笼放到地面空位");
        helper.assertTrue(forklift.isEmpty(), "放置后叉车为空");
        helper.assertTrue(level.getBlockState(dropAbs).is(MiStorageBlocks.CAGE.get()), "落位应是物料笼方块");
        PalletBlockEntity placed = (PalletBlockEntity) level.getBlockEntity(dropAbs);
        helper.assertValueEqual(id, placed.palletId(), "地面方块保留同一个 pallet_id");
        PalletRecord record = PalletRegistry.get(level).get(id);
        helper.assertTrue(record != null && record.count() == 864, "登记簿记录不变");

        // 叉车槽已空：空笼方块（无 pallet_id）也可提走并放回地面
        helper.assertTrue(forklift.isEmpty(), "放置后叉车槽应为空");
        BlockPos emptyRel = new BlockPos(4, 1, 3);
        helper.setBlock(emptyRel, MiStorageBlocks.CAGE.get().defaultBlockState());
        BlockPos emptyAbs = helper.absolutePos(emptyRel);
        helper.assertTrue(forklift.pickFrom(level, emptyAbs), "应从地面取回空笼");
        helper.assertTrue(PalletItem.palletId(forklift.unit()) == null, "空笼没有 pallet_id");
        helper.assertTrue(level.getBlockState(emptyAbs).isAir(), "取走后空位");
        helper.assertTrue(forklift.placeInto(level, emptyAbs), "空笼放回地面");
        helper.assertTrue(level.getBlockState(emptyAbs).is(MiStorageBlocks.CAGE.get()), "放回后仍是物料笼方块");
        forklift.discard();
        helper.succeed();
    }

    // ---------------- 8. 码垛机 / 拆垛机托盘槽拾放 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void forklift_picks_and_places_pallet_machine_slot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper);

        // 拆垛机：整托放进托盘槽，再原样取回（同一 tick 内完成，不会被拆垛 tick 消费）
        BlockPos depalRel = new BlockPos(1, 1, 1);
        helper.setBlock(depalRel, MiStorageBlocks.DEPALLETIZER.get().defaultBlockState());
        BlockPos depalAbs = helper.absolutePos(depalRel);
        PalletMachineBlockEntity depalletizer = (PalletMachineBlockEntity) level.getBlockEntity(depalAbs);
        UUID id = PalletRegistry.get(level).create(Items.IRON_INGOT, 512, null,
                MiStorageBlocks.PALLET_ITEM.get(), 16);
        helper.assertTrue(forklift.insert(PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id), false).isEmpty(),
                "叉车应装载 1 个整托");
        helper.assertTrue(forklift.placeInto(level, depalAbs), "应能把整托放进拆垛机托盘槽");
        helper.assertTrue(forklift.isEmpty(), "放入后叉车为空");
        helper.assertValueEqual(id, PalletItem.palletId(depalletizer.palletSlot()), "拆垛机托盘槽保留同一 pallet_id");
        helper.assertTrue(forklift.pickFrom(level, depalAbs), "应从拆垛机托盘槽取回整托");
        helper.assertTrue(depalletizer.palletSlot().isEmpty(), "取回后托盘槽为空");
        helper.assertValueEqual(id, PalletItem.palletId(forklift.unit()), "取回的整托保留 pallet_id");
        helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(depalAbs).inflate(2.0)).isEmpty(),
                "取放不应产生额外掉落");

        // 码垛机：托盘槽只出不进 —— 放置被拒；产出整托可被叉车取走
        helper.assertFalse(forklift.extract(s -> true, 1, false).isEmpty(), "卸下叉车槽内整托");
        BlockPos palRel = new BlockPos(4, 1, 1);
        helper.setBlock(palRel, MiStorageBlocks.PALLETIZER.get().defaultBlockState());
        BlockPos palAbs = helper.absolutePos(palRel);
        PalletMachineBlockEntity palletizer = (PalletMachineBlockEntity) level.getBlockEntity(palAbs);
        UUID id2 = PalletRegistry.get(level).create(Items.COPPER_INGOT, 1024, null,
                MiStorageBlocks.PALLET_ITEM.get(), 16);
        helper.assertTrue(forklift.insert(PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id2), false).isEmpty(),
                "叉车应装载第二托");
        helper.assertFalse(forklift.placeInto(level, palAbs), "码垛机托盘槽只出不进，放置应被拒");
        helper.assertFalse(forklift.isEmpty(), "被拒后整托留在叉车槽");
        helper.assertFalse(forklift.extract(s -> true, 1, false).isEmpty(), "清空叉车槽");
        palletizer.setItem(PalletMachineBlockEntity.PALLET_SLOT,
                PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id2));
        helper.assertTrue(forklift.pickFrom(level, palAbs), "应从码垛机托盘槽取出产出整托");
        helper.assertValueEqual(id2, PalletItem.palletId(forklift.unit()), "取出的产出整托保留 pallet_id");
        helper.assertTrue(palletizer.palletSlot().isEmpty(), "取走后码垛机托盘槽为空");
        forklift.discard();
        helper.succeed();
    }

    // ---------------- 9. 右键实体：普通右键骑乘 / 潜行右键上下架 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void forklift_interact_rides_and_sneak_uses_blocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper);
        helper.assertTrue(forklift.isPickable(), "叉车应可被右键射线选中");

        // 面前（玩家朝南 → 叉车南侧 rel(2,2,3)）放辊筒并装 1 托
        RollerBlockEntity front = placeRoller(helper, new BlockPos(2, 2, 3));
        helper.assertTrue(front.insert(pallet(level, 64), false).isEmpty(), "面前辊筒应有 1 个整托");

        Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        player.setYRot(0.0F);
        player.setShiftKeyDown(false);
        helper.assertTrue(player.interactOn(forklift, net.minecraft.world.InteractionHand.MAIN_HAND).consumesAction(),
                "普通右键叉车应骑乘");
        helper.assertTrue(player.getVehicle() == forklift, "玩家应骑在叉车上");
        player.stopRiding();

        // 潜行 + 右键：从面前辊筒取托（不骑乘）
        player.setShiftKeyDown(true);
        helper.assertTrue(player.interactOn(forklift, net.minecraft.world.InteractionHand.MAIN_HAND).consumesAction(),
                "潜行右键应从面前辊筒取整托");
        helper.assertFalse(forklift.isEmpty(), "叉车应载着 1 托");
        helper.assertTrue(front.isEmpty(), "面前辊筒取空");
        helper.assertTrue(player.getVehicle() == null, "潜行右键不应骑乘");

        // 潜行 + 右键：放回面前辊筒
        helper.assertTrue(player.interactOn(forklift, net.minecraft.world.InteractionHand.MAIN_HAND).consumesAction(),
                "潜行右键应把整托放回面前辊筒");
        helper.assertTrue(forklift.isEmpty(), "叉车槽清空");
        helper.assertFalse(front.isEmpty(), "面前辊筒收到整托");
        forklift.discard();
        helper.succeed();
    }

    // ---------------- 10. 骑乘驾驶：沿乘客朝向前进 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void forklift_rides_along_rider_facing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper);
        Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        player.setYRot(0.0F); // 朝南 (+Z)
        player.setShiftKeyDown(false);
        helper.assertTrue(player.startRiding(forklift, true), "玩家应骑上叉车");
        double x0 = forklift.getX();
        double z0 = forklift.getZ();
        forklift.tick();
        double dz = forklift.getZ() - z0;
        helper.assertTrue(dz > 0.0D, "朝南骑乘应沿 +Z 前进（实际 dz=" + dz + "）");
        helper.assertTrue(Math.abs(dz - ForkliftEntity.RIDE_SPEED) < 1e-6,
                "每 tick 前进 RIDE_SPEED（实际 dz=" + dz + "）");
        helper.assertTrue(Math.abs(forklift.getX() - x0) < 1e-6, "朝南时 X 不变");
        player.stopRiding();
        forklift.discard();
        helper.succeed();
    }

    // ---------------- 11. 存读档保留载货 / 生成物品 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void forklift_save_load_keeps_pallet(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper);
        UUID pid = PalletRegistry.get(level).create(Items.IRON_INGOT, 320, null);
        helper.assertTrue(forklift.insert(PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid), false).isEmpty(),
                "叉车应装载 1 个整托");
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        forklift.save(tag);
        ForkliftEntity loaded = new ForkliftEntity(MiStorageEntities.FORKLIFT.get(), level);
        loaded.load(tag);
        helper.assertFalse(loaded.isEmpty(), "读档后叉车应仍载着整托");
        helper.assertValueEqual(pid, PalletItem.palletId(loaded.unit()), "读档保留 pallet_id");
        helper.assertTrue(loaded.unit().is(MiStorageBlocks.PALLET_ITEM.get()), "读档保留容器物品");
        forklift.discard();
        loaded.discard();
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void forklift_spawn_item_spawns_entity(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        BlockPos clickRel = new BlockPos(3, 2, 3);
        BlockPos clickAbs = helper.absolutePos(clickRel);
        ItemStack stack = new ItemStack(MiStorageBlocks.FORKLIFT_SPAWN_ITEM.get());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
                net.minecraft.world.phys.Vec3.atCenterOf(clickAbs), Direction.DOWN, clickAbs, false);
        net.minecraft.world.item.context.UseOnContext ctx = new net.minecraft.world.item.context.UseOnContext(
                level, player, net.minecraft.world.InteractionHand.MAIN_HAND, stack, hit);
        helper.assertTrue(stack.getItem().useOn(ctx).consumesAction(), "右键地面应生成叉车");
        var spawned = level.getEntitiesOfClass(ForkliftEntity.class, new AABB(clickAbs).inflate(2.0),
                net.minecraft.world.entity.Entity::isAlive);
        helper.assertValueEqual(1, spawned.size(), "应生成 1 台叉车");
        helper.assertValueEqual(0, player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND).getCount(),
                "生存模式应消耗 1 个生成物品");
        spawned.forEach(net.minecraft.world.entity.Entity::discard);
        helper.succeed();
    }

    // ---------------- 12. 潜行右键：从紧邻方块搜索取放（不只玩家朝向侧） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void forklift_sneak_searches_adjacent_blocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper); // rel(2,2,2)
        BlockPos eastRel = new BlockPos(3, 2, 2);
        helper.setBlock(eastRel, MiStorageBlocks.PALLET.get().defaultBlockState());
        Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        player.setYRot(0.0F); // 朝南：托盘在东侧（非朝向侧）
        player.setShiftKeyDown(true);

        helper.assertTrue(player.interactOn(forklift, net.minecraft.world.InteractionHand.MAIN_HAND).consumesAction(),
                "潜行右键应能从非朝向侧相邻方块取到空托盘");
        helper.assertFalse(forklift.isEmpty(), "叉车应载着 1 个空托盘");
        helper.assertTrue(level.getBlockState(helper.absolutePos(eastRel)).isAir(), "东侧托盘方块应被取走");

        // 南侧（玩家朝向侧）放一个盔甲架占位：不应把托盘塞到实体脚下
        BlockPos southRel = new BlockPos(2, 2, 3);
        BlockPos southAbs = helper.absolutePos(southRel);
        net.minecraft.world.entity.decoration.ArmorStand stand =
                new net.minecraft.world.entity.decoration.ArmorStand(
                        net.minecraft.world.entity.EntityType.ARMOR_STAND, level);
        stand.moveTo(southAbs.getX() + 0.5D, southAbs.getY(), southAbs.getZ() + 0.5D, 0.0F, 0.0F);
        level.addFreshEntity(stand);
        helper.assertTrue(player.interactOn(forklift, net.minecraft.world.InteractionHand.MAIN_HAND).consumesAction(),
                "潜行右键应把托盘放到相邻空位");
        helper.assertTrue(forklift.isEmpty(), "放置后叉车为空");
        helper.assertTrue(level.getBlockState(southAbs).isAir(), "被盔甲架占着的格子不应放托盘");
        boolean placed = level.getBlockState(helper.absolutePos(new BlockPos(1, 2, 2))).is(MiStorageBlocks.PALLET.get())
                || level.getBlockState(helper.absolutePos(new BlockPos(3, 2, 2))).is(MiStorageBlocks.PALLET.get())
                || level.getBlockState(helper.absolutePos(new BlockPos(2, 3, 2))).is(MiStorageBlocks.PALLET.get())
                || level.getBlockState(helper.absolutePos(new BlockPos(2, 2, 1))).is(MiStorageBlocks.PALLET.get());
        helper.assertTrue(placed, "托盘应放到某个相邻空位");
        stand.discard();
        forklift.discard();
        helper.succeed();
    }
}
