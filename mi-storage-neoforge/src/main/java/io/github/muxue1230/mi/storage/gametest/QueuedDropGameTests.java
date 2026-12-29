package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.MiStorageConfig;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** G1 拆除掉落风暴：货架控制器拆除时 128 托级掉落进队列，按 drops.stacksPerTick 分 tick 生成。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class QueuedDropGameTests {

    private static final String TEMPLATE = "empty";

    public QueuedDropGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void rack_dismantle_drops_are_queued_per_tick(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        QueuedDrops drops = QueuedDrops.get(level);
        // 清掉同维度其它用例可能残留的队列，保证本用例断言确定
        int guard = 0;
        while (drops.pending() > 0 && guard++ < 1000) {
            drops.flush(level);
        }

        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof RackControllerBlockEntity,
                "货架控制器方块实体应存在");
        RackControllerBlockEntity rack = (RackControllerBlockEntity) level.getBlockEntity(abs);
        RackStorage storage = rack.storage();
        PalletRegistry registry = PalletRegistry.get(level);

        Set<UUID> ids = new HashSet<>();
        for (int i = 0; i < 20; i++) {
            UUID id = registry.create(Items.IRON_INGOT, 1024, null);
            ids.add(id);
            PalletRecord record = registry.get(id);
            helper.assertTrue(storage.insertPallet(record) >= 0, "应能上架第 " + i + " 托");
        }
        helper.assertValueEqual(20, storage.index().occupied(), "预置 20 托");

        helper.assertTrue(level.destroyBlock(abs, false), "破坏货架控制器应成功");
        helper.assertValueEqual(20, drops.pending(), "20 托应全部进入分 tick 掉落队列");

        AABB area = new AABB(abs).inflate(4.0);
        helper.assertValueEqual(0, level.getEntitiesOfClass(ItemEntity.class, area).size(),
                "破坏瞬间不应喷出任何掉落物");

        int perTick = Math.max(1, MiStorageConfig.dropsStacksPerTick());
        helper.assertTrue(perTick < 20, "默认 8/tick 应小于 20，能观察到分批");
        int first = drops.flush(level);
        helper.assertValueEqual(perTick, first, "第一 tick 生成 stacksPerTick 堆");
        helper.assertValueEqual(20 - perTick, drops.pending(), "队列余量相应减少");

        int total = first;
        while (drops.pending() > 0) {
            int n = drops.flush(level);
            helper.assertTrue(n > 0 && n <= perTick, "每次 flush 应在 1..stacksPerTick 之间");
            total += n;
        }
        helper.assertValueEqual(20, total, "全部 20 托最终生成");

        int droppedPallets = 0;
        Set<UUID> droppedIds = new HashSet<>();
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, area)) {
            if (entity.getItem().is(MiStorageBlocks.PALLET_ITEM.get())) {
                droppedPallets++;
                UUID id = PalletItem.palletId(entity.getItem());
                if (id != null) {
                    droppedIds.add(id);
                }
            }
        }
        helper.assertValueEqual(20, droppedPallets, "应生成 20 个整托掉落物");
        helper.assertValueEqual(ids, droppedIds, "掉落托盘 UUID 应与原库存一致");
        for (UUID id : ids) {
            PalletRecord record = registry.get(id);
            helper.assertTrue(record != null && record.count() == 1024,
                    "登记簿记录必须保留，托盘掉落物靠 UUID 回查内容（守恒）");
        }
        helper.assertValueEqual(0L, storage.totalCount(), "控制器内库位应已清空");
        helper.succeed();
    }
}
