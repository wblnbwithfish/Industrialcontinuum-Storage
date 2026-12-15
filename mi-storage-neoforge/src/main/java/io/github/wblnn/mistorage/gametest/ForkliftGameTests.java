package io.github.wblnn.mistorage.gametest;

import io.github.wblnn.mistorage.data.PalletRecord;
import io.github.wblnn.mistorage.data.PalletRegistry;
import io.github.wblnn.mistorage.data.RackStorage;
import io.github.wblnn.mistorage.neoforge.MiStorageBlocks;
import io.github.wblnn.mistorage.neoforge.MiStorageEntities;
import io.github.wblnn.mistorage.neoforge.forklift.ForkliftEntity;
import io.github.wblnn.mistorage.neoforge.pallet.PalletItem;
import io.github.wblnn.mistorage.neoforge.rack.RackControllerBlockEntity;
import io.github.wblnn.mistorage.neoforge.roller.RollerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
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

        // 架 → 车
        helper.assertTrue(forklift.pickFrom(level, hostAbs), "应从货架取到整托");
        helper.assertValueEqual(0, storage.index().occupied(), "取走后库位应释放");
        helper.assertValueEqual(0L, storage.summary().count(Items.IRON_INGOT), "汇总表应清零");
        helper.assertValueEqual(id, PalletItem.palletId(forklift.unit()),
                "叉车上的托盘 UUID 应与原托一致");
        helper.assertTrue(registry.get(id) != null, "登记簿记录应保留");

        // 车 → 架
        helper.assertTrue(forklift.placeInto(level, hostAbs), "应能放回货架");
        helper.assertValueEqual(1, storage.index().occupied(), "放回后占用 1 库位");
        helper.assertValueEqual(96L, storage.summary().count(Items.IRON_INGOT), "summary 应恢复 96");
        helper.assertValueEqual(96L, storage.totalCount(), "总量应恢复 96");
        helper.assertTrue(forklift.isEmpty(), "放回后叉车应为空");
        PalletRecord back = registry.get(id);
        helper.assertTrue(back != null, "登记簿记录应仍在");
        helper.assertValueEqual(96, back.count(), "登记簿数量应仍为 96");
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
            }
        }
        helper.assertTrue(found, "掉出的物品应是带原 pallet_id 的那个整托");
        helper.assertTrue(registry.get(pid) != null, "登记簿记录应保留（内容靠 UUID 回查）");
        helper.succeed();
    }

    // ---------------- 5. 骑乘诊断（不阻塞：只打印前置条件） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void forklift_ride_diag(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ForkliftEntity forklift = spawnForklift(helper);
        Player player = FakePlayerFactory.getMinecraft(level);

        System.out.println("[RIDE-DIAG] forklift.isRemoved=" + forklift.isRemoved()
                + " player.isRemoved=" + player.isRemoved()
                + " forklift.passengers=" + forklift.getPassengers().size()
                + " player.isPassenger=" + player.isPassenger()
                + " player.vehicle=" + player.getVehicle()
                + " player.isSpectator=" + player.isSpectator()
                + " canAddPassenger=" + forklift.debugCanAddPassenger(player));
        boolean ok = player.startRiding(forklift, true);
        System.out.println("[RIDE-DIAG] startRiding(force=true)=" + ok
                + " vehicleNow=" + player.getVehicle()
                + " passengersNow=" + forklift.getPassengers().size());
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
}
