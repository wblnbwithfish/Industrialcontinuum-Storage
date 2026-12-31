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
        // 越界高度与远端未加载坐标放置应被拒绝且不得吞掉叉车所载整托或加载区块
        helper.assertTrue(forklift.pickFrom(level, emptyAbs), "先再取起空笼做越界测试");
        BlockPos outOfBounds = new BlockPos(emptyAbs.getX(), level.getMaxBuildHeight() + 5, emptyAbs.getZ());
        helper.assertFalse(forklift.placeInto(level, outOfBounds), "越界高度放置应返回 false");
        BlockPos farUnloaded = new BlockPos(300_000, emptyAbs.getY(), 300_000);
        helper.assertFalse(level.isLoaded(farUnloaded), "远端坐标初始未加载");
        helper.assertFalse(forklift.placeInto(level, farUnloaded), "未加载远端放置应返回 false");
        helper.assertFalse(level.isLoaded(farUnloaded), "placeInto 不得加载未加载区块");
        helper.assertFalse(forklift.isEmpty(), "放置失败后叉车所载容器不得被吞掉");
        helper.assertTrue(forklift.placeInto(level, emptyAbs), "回到合法空位仍可放下");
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

    // ---------------- 10. 汽车式骑乘驾驶（W/S/A/D、滑行刹停、倒车反向转向、不跟鼠标视角） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 160)
    public void forklift_car_style_driving_and_steering(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper);
        // 在叉车正下方铺平实心地面避免重力下落干扰水平位移判定
        for (int x = 0; x <= 5; x++) {
            for (int z = 0; z <= 5; z++) {
                helper.setBlock(new BlockPos(x, 1, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            }
        }
        BlockPos startAbs = helper.absolutePos(new BlockPos(2, 2, 2));
        forklift.moveTo(startAbs.getX() + 0.5D, startAbs.getY(), startAbs.getZ() + 0.5D, 0.0F, 0.0F);
        Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        player.setYRot(90.0F); // 鼠标刻意朝西，验证汽车式驾驶不跟视角乱跑
        player.setShiftKeyDown(false);
        helper.assertTrue(player.startRiding(forklift, true), "玩家应骑上叉车");

        // 无输入保持静止
        double x0 = forklift.getX();
        double z0 = forklift.getZ();
        forklift.tick();
        forklift.tick();
        helper.assertTrue(Math.abs(forklift.getZ() - z0) < 1e-6 && Math.abs(forklift.getX() - x0) < 1e-6,
                "无按键输入时叉车应保持静止");

        // 按 W 前进（应沿车头 +Z 前进，不受玩家 90° 视角影响）
        forklift.setDrivingInput(1.0F, 0.0F);
        for (int i = 0; i < 6; i++) {
            forklift.tick();
        }
        helper.assertTrue(forklift.getZ() - z0 > 0.2D, "按 W 应沿车头 +Z 前进");
        helper.assertTrue(Math.abs(forklift.getX() - x0) < 1e-3, "无转向时 X 应基本不变（不跟鼠标视角）");
        helper.assertTrue(forklift.forwardSpeed() > 0.0D, "前进速度应为正");

        // 松手滑行刹停
        forklift.setDrivingInput(0.0F, 0.0F);
        for (int i = 0; i < 15; i++) {
            forklift.tick();
        }
        helper.assertTrue(Math.abs(forklift.forwardSpeed()) < 1e-6, "松开油门后应自动滑行刹停");

        // 按 A 前进左转（yRot 减小），乘客视角同步跟转
        float carYawBefore = forklift.getYRot();
        float riderYawBefore = player.getYRot();
        forklift.setDrivingInput(1.0F, 1.0F);
        forklift.tick();
        helper.assertTrue(forklift.getYRot() < carYawBefore - 1.0F, "前进按 A 应左转（yRot 减小）");
        helper.assertTrue(player.getYRot() < riderYawBefore - 1.0F, "乘客朝向应随车身转向同步偏转");

        // 按 S 先刹车归零再倒车（倒车速度为负）
        double speedBeforeS = forklift.forwardSpeed();
        double zBeforeS = forklift.getZ();
        forklift.setDrivingInput(-1.0F, 0.0F);
        double minReverseSpeed = 0.0D;
        int hCollTick = -1;
        for (int i = 0; i < 15; i++) {
            forklift.tick();
            minReverseSpeed = Math.min(minReverseSpeed, forklift.forwardSpeed());
            if (forklift.horizontalCollision && hCollTick < 0) {
                hCollTick = i;
            }
        }
        BlockPos behindPos = BlockPos.containing(forklift.getX(), forklift.getY() + 0.2, forklift.getZ() - 0.6);
        BlockPos behindPos2 = BlockPos.containing(forklift.getX(), forklift.getY() + 0.2, forklift.getZ() - 0.51);
        helper.assertTrue(minReverseSpeed < -0.05D && forklift.getZ() < zBeforeS - 0.2D,
                "长按 S 应从前进刹停并进入倒车: before=" + speedBeforeS
                        + " after=" + forklift.forwardSpeed()
                        + " min=" + minReverseSpeed
                        + " zBefore=" + zBeforeS
                        + " zAfter=" + forklift.getZ()
                        + " hCollTick=" + hCollTick
                        + " behind=" + level.getBlockState(behindPos)
                        + " behind2=" + level.getBlockState(behindPos2)
                        + " bb=" + forklift.getBoundingBox()
                        + " yaw=" + forklift.getYRot());

        // 若未撞到边界，继续校验倒车按 A 反向转向（yRot 增大）
        float revYawBefore = forklift.getYRot();
        forklift.setDrivingInput(-1.0F, 1.0F);
        forklift.tick();
        if (!forklift.horizontalCollision) {
            helper.assertTrue(forklift.getYRot() > revYawBefore + 1.0F, "倒车按 A 应反向转向（yRot 增大）");
        } else {
            // 若恰巧撞墙归零，验证从新空地倒车按 A 同样反向转向
            forklift.moveTo(startAbs.getX() + 0.5D, startAbs.getY(), startAbs.getZ() + 2.5D, 0.0F, 0.0F);
            forklift.setDrivingInput(-1.0F, 0.0F);
            for (int i = 0; i < 6; i++) {
                forklift.tick();
            }
            float y0 = forklift.getYRot();
            forklift.setDrivingInput(-1.0F, 1.0F);
            forklift.tick();
            helper.assertTrue(forklift.getYRot() > y0 + 1.0F,
                    "倒车按 A 应反向转向（yRot 增大），y0=" + y0 + " y1=" + forklift.getYRot()
                            + " speed=" + forklift.forwardSpeed() + " hColl=" + forklift.horizontalCollision);
        }

        // 下车应立刻清零速度，避免再次上车时携带残留惯性猛冲
        forklift.moveTo(startAbs.getX() + 0.5D, startAbs.getY(), startAbs.getZ() + 0.5D, 0.0F, 0.0F);
        forklift.setDrivingInput(1.0F, 0.0F);
        for (int i = 0; i < 8; i++) {
            forklift.tick();
        }
        helper.assertTrue(forklift.forwardSpeed() > 0.05D, "下车前应有正向速度");
        player.stopRiding();
        helper.assertTrue(Math.abs(forklift.forwardSpeed()) < 1e-6, "下车后前进速度应立刻归零");
        helper.assertTrue(Math.abs(forklift.getDeltaMovement().x) < 1e-6
                        && Math.abs(forklift.getDeltaMovement().z) < 1e-6,
                "下车后水平速度向量应立刻归零");
        forklift.discard();
        helper.succeed();
    }

    // ---------------- 10b. 真实物理：重力落地、墙体挡停、半砖爬升 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 160)
    public void forklift_physics_gravity_wall_collision_and_slab_step_up(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 0; x <= 5; x++) {
            for (int z = 0; z <= 5; z++) {
                helper.setBlock(new BlockPos(x, 1, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            }
        }
        ForkliftEntity forklift = spawnForklift(helper);
        // 1. 重力：无人状态下从 y=3.5 悬空下落到 y=2.0 石地上
        BlockPos dropAbs = helper.absolutePos(new BlockPos(2, 2, 2));
        forklift.moveTo(dropAbs.getX() + 0.5D, dropAbs.getY() + 1.5D, dropAbs.getZ() + 0.5D, 0.0F, 0.0F);
        double yBefore = forklift.getY();
        for (int i = 0; i < 20; i++) {
            forklift.tick();
        }
        helper.assertTrue(forklift.getY() < yBefore - 1.0D, "悬空叉车应在重力作用下下落");
        helper.assertTrue(Math.abs(forklift.getY() - dropAbs.getY()) < 0.05D, "叉车应稳稳落在地面上");

        // 驾驶测试需要乘客在座（无人状态自动归零油门）
        Player driver = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        helper.assertTrue(driver.startRiding(forklift, true), "测试驾驶员应上车");

        // 2. 墙体阻挡：前方 1 格实心墙应挡停不穿墙
        helper.setBlock(new BlockPos(2, 2, 4), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        forklift.setDrivingInput(1.0F, 0.0F);
        double wallZ = helper.absolutePos(new BlockPos(2, 2, 4)).getZ();
        for (int i = 0; i < 25; i++) {
            forklift.tick();
        }
        helper.assertTrue(forklift.getZ() > dropAbs.getZ() + 0.8D,
                "叉车应确实向前行驶并撞上墙体，z=" + forklift.getZ() + " start=" + dropAbs.getZ());
        helper.assertTrue(forklift.getZ() < wallZ, "叉车不应穿过前方实心墙");
        helper.assertTrue(Math.abs(forklift.forwardSpeed()) < 1e-6, "撞墙后速度应归零");

        // 3. 半砖爬升：在前方铺半砖（z=4..5），叉车应平滑爬上 +0.5 格
        helper.setBlock(new BlockPos(2, 2, 4), net.minecraft.world.level.block.Blocks.STONE_SLAB.defaultBlockState());
        helper.setBlock(new BlockPos(2, 2, 5), net.minecraft.world.level.block.Blocks.STONE_SLAB.defaultBlockState());
        forklift.moveTo(dropAbs.getX() + 0.5D, dropAbs.getY(), dropAbs.getZ() + 0.5D, 0.0F, 0.0F);
        forklift.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        forklift.setDrivingInput(1.0F, 0.0F);
        double maxY = forklift.getY();
        for (int i = 0; i < 30; i++) {
            forklift.tick();
            maxY = Math.max(maxY, forklift.getY());
        }
        helper.assertTrue(maxY > dropAbs.getY() + 0.4D,
                "叉车应能爬上 0.5 格半砖，maxY=" + maxY + " endY=" + forklift.getY()
                        + " endZ=" + forklift.getZ() + " hColl=" + forklift.horizontalCollision
                        + " onGround=" + forklift.onGround() + " vs ground=" + dropAbs.getY());
        driver.stopRiding();
        forklift.discard();
        helper.succeed();
    }

    // ---------------- 10c. 左键敲拆回收：骑乘防误拆、生存返物品+掉托守恒、创造仅掉托 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void forklift_hurt_recovers_item_and_preserves_cargo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PalletRegistry registry = PalletRegistry.get(level);

        // 1. 生存模式敲拆带货叉车
        ForkliftEntity survivalCar = spawnForklift(helper);
        UUID pid1 = registry.create(Items.IRON_INGOT, 128, null);
        helper.assertTrue(survivalCar.insert(PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid1), false).isEmpty(),
                "叉车应装载整托");
        Player survivalPlayer = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);

        // 骑乘自己时禁止误拆
        helper.assertTrue(survivalPlayer.startRiding(survivalCar, true), "玩家应上车");
        helper.assertFalse(survivalCar.hurt(level.damageSources().playerAttack(survivalPlayer), 1.0F),
                "骑乘时不应误拆自己脚下的叉车");
        helper.assertTrue(survivalCar.isAlive(), "防误拆后叉车应存活");
        survivalPlayer.stopRiding();

        AABB box = new AABB(helper.absolutePos(new BlockPos(2, 2, 2))).inflate(4.0D);
        level.getEntitiesOfClass(ItemEntity.class, box).forEach(net.minecraft.world.entity.Entity::discard);

        helper.assertTrue(survivalCar.hurt(level.damageSources().playerAttack(survivalPlayer), 1.0F),
                "生存玩家左键应能敲拆叉车");
        helper.assertTrue(survivalCar.isRemoved(), "敲拆后叉车应被移除");
        var drops1 = level.getEntitiesOfClass(ItemEntity.class, box);
        boolean gotForkliftItem = drops1.stream().anyMatch(e -> e.getItem().is(MiStorageBlocks.FORKLIFT_SPAWN_ITEM.get()));
        boolean gotPallet1 = drops1.stream().anyMatch(e -> pid1.equals(PalletItem.palletId(e.getItem())));
        helper.assertTrue(gotForkliftItem, "生存敲拆应掉落叉车生成物品");
        helper.assertTrue(gotPallet1, "生存敲拆应守恒掉落带原 pallet_id 的整托");
        drops1.forEach(net.minecraft.world.entity.Entity::discard);

        // 2. 创造模式敲拆：不掉生成物品，仍守恒掉出整托
        ForkliftEntity creativeCar = spawnForklift(helper);
        UUID pid2 = registry.create(Items.GOLD_INGOT, 64, null);
        helper.assertTrue(creativeCar.insert(PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid2), false).isEmpty(),
                "创造测试叉车应装载整托");
        Player creativePlayer = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        helper.assertTrue(creativeCar.hurt(level.damageSources().playerAttack(creativePlayer), 1.0F),
                "创造玩家左键应能敲拆叉车");
        var drops2 = level.getEntitiesOfClass(ItemEntity.class, box);
        boolean gotForkliftCreative = drops2.stream().anyMatch(e -> e.getItem().is(MiStorageBlocks.FORKLIFT_SPAWN_ITEM.get()));
        boolean gotPallet2 = drops2.stream().anyMatch(e -> pid2.equals(PalletItem.palletId(e.getItem())));
        helper.assertFalse(gotForkliftCreative, "创造敲拆不应额外掉落叉车生成物品");
        helper.assertTrue(gotPallet2, "创造敲拆仍应守恒掉落带原 pallet_id 的整托");
        drops2.forEach(net.minecraft.world.entity.Entity::discard);
        registry.remove(pid1);
        registry.remove(pid2);
        helper.succeed();
    }

    // ---------------- 10d. 骑乘态货叉操作（前方 1-2 格取放 + 门架高度切换与存读档） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void forklift_mounted_fork_action_and_mast_height(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 0; x <= 5; x++) {
            for (int z = 0; z <= 5; z++) {
                helper.setBlock(new BlockPos(x, 1, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            }
        }
        ForkliftEntity forklift = spawnForklift(helper);
        BlockPos startAbs = helper.absolutePos(new BlockPos(2, 2, 1));
        forklift.moveTo(startAbs.getX() + 0.5D, startAbs.getY(), startAbs.getZ() + 0.5D, 0.0F, 0.0F); // 朝南 +Z
        Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        helper.assertTrue(player.startRiding(forklift, true), "玩家应骑上叉车");

        // 在车头前方第 2 格放底层辊筒（带 1 托），在前方第 1 格 +1 层放高位辊筒
        RollerBlockEntity lowRoller = placeRoller(helper, new BlockPos(2, 2, 3));
        RollerBlockEntity highRoller = placeRoller(helper, new BlockPos(2, 3, 2));
        UUID pid = PalletRegistry.get(level).create(Items.COPPER_INGOT, 192, null);
        helper.assertTrue(lowRoller.insert(PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), pid), false).isEmpty(),
                "前方第 2 格辊筒应有 1 托");

        // 1. 门架高度循环 0 → 1 → 2 → 0 并验证存读档保留
        helper.assertValueEqual(0, forklift.mastLevel(), "初始门架高度 0");
        helper.assertTrue(forklift.cycleMastLevel(player), "切至 1");
        helper.assertValueEqual(1, forklift.mastLevel(), "门架高度应为 1");
        net.minecraft.nbt.CompoundTag mastTag = new net.minecraft.nbt.CompoundTag();
        forklift.save(mastTag);
        ForkliftEntity loaded = new ForkliftEntity(MiStorageEntities.FORKLIFT.get(), level);
        loaded.load(mastTag);
        helper.assertValueEqual(1, loaded.mastLevel(), "读档应保留门架高度 1");
        loaded.discard();
        helper.assertTrue(forklift.cycleMastLevel(player), "切至 2");
        helper.assertValueEqual(2, forklift.mastLevel(), "门架高度应为 2");
        helper.assertTrue(forklift.cycleMastLevel(player), "回绕至 0");
        helper.assertValueEqual(0, forklift.mastLevel(), "门架高度应回绕至 0");

        // 2. 骑乘态按 R 从前方第 2 格取托
        helper.assertTrue(forklift.performForkAction(level, player), "应能从前方第 2 格取到整托");
        helper.assertTrue(lowRoller.isEmpty(), "底层辊筒应已取空");
        helper.assertValueEqual(pid, PalletItem.palletId(forklift.unit()), "叉车应载着该整托");

        // 3. 切到门架 +1 格再按 R，应优先放进高位辊筒而非底层辊筒或地面
        forklift.cycleMastLevel(player);
        helper.assertValueEqual(1, forklift.mastLevel(), "门架高度应为 +1");
        helper.assertTrue(forklift.performForkAction(level, player), "抬升门架后应放进高位辊筒");
        helper.assertTrue(forklift.isEmpty(), "放下后叉车为空");
        helper.assertFalse(highRoller.isEmpty(), "高位 +1 格辊筒应收到整托");
        helper.assertTrue(lowRoller.isEmpty(), "底层辊筒仍应为空");

        highRoller.extract(s -> true, 1, false);
        PalletRegistry.get(level).remove(pid);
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
