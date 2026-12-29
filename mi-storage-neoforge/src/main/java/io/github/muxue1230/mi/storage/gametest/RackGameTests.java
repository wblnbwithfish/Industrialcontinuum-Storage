package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.inventory.CommitResult;
import io.github.muxue1230.mi.api.inventory.InventoryApi;
import io.github.muxue1230.mi.api.inventory.Reservation;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity;
import io.github.muxue1230.mi.storage.port.RackInventoryHandle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.UUID;

/**
 * C3 货架层验收：整库预留/提交竞争，以及「宿主 + 登记簿」的存读档还原。
 *
 * <p>宿主是 interim 版本（容量写死 128 库位），所以这两条用例断言的是
 * 库位状态机与三表一致性，不涉及多方块成型。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class RackGameTests {

    private static final String TEMPLATE = "empty";

    private static ItemStack iron(int count) {
        return new ItemStack(Items.IRON_INGOT, count);
    }

    /** 摆一个 interim 货架控制器并取回它的方块实体。 */
    private static RackControllerBlockEntity placeHost(GameTestHelper helper) {
        helper.setBlock(BlockPos.ZERO, MiStorageBlocks.RACK_CONTROLLER.get());
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
        if (helper.getLevel().getBlockEntity(pos) instanceof RackControllerBlockEntity host) {
            return host;
        }
        helper.fail("货架控制器方块实体未创建");
        return null;
    }

    // ---------------- 1. rack_commit_contention ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void rack_commit_contention(GameTestHelper helper) {
        InventoryApi inv = MiApi.inventory();
        helper.assertTrue(inv != null, "Core 未安装，MiApi.inventory() 为 null");

        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
        RackControllerBlockEntity host = placeHost(helper);

        PalletRegistry registry = PalletRegistry.get(level);
        RackStorage storage = host.storage();
        // 入两托铁：64 + 32 = 96
        storage.insertPallet(registry.get(registry.create(Items.IRON_INGOT, 64, null)));
        storage.insertPallet(registry.get(registry.create(Items.IRON_INGOT, 32, null)));
        helper.assertValueEqual(96L, storage.totalCount(), "两托铁合计应为 96");
        helper.assertValueEqual(96L, inv.available(level, pos, iron(1)), "整库可用量应为 96");

        // reserveA(60) 成立；96-60=36 ≥ 30，reserveB(30) 也应成立
        Optional<Reservation> ra = inv.reserve(level, pos, iron(1), 60, 200);
        Optional<Reservation> rb = inv.reserve(level, pos, iron(1), 30, 200);
        helper.assertTrue(ra.isPresent(), "reserveA(60) 应成立");
        helper.assertTrue(rb.isPresent(), "reserveB(30) 应成立（96-60=36 ≥ 30）");

        // commitA：全有或全无地取 60
        CommitResult committed = inv.commit(level, ra.get().id(), Direction.UP);
        helper.assertValueEqual(CommitResult.Status.COMMITTED, committed.status(), "提交 A 应为 COMMITTED");
        helper.assertValueEqual(60L, committed.total(), "提交 A 应取回 60 个");
        helper.assertValueEqual(36L, storage.totalCount(), "提交 A 后库存应为 36");

        // 外部经 handle 抢走 20（绕过预留，模拟别的端口取货）
        RackInventoryHandle handle = new RackInventoryHandle(storage);
        ItemStack stolen = handle.extract(stack -> stack.is(Items.IRON_INGOT), 20, false);
        helper.assertValueEqual(20, stolen.getCount(), "外部 handle 应取走 20");
        helper.assertValueEqual(16L, storage.totalCount(), "外部取走后库存应为 16");

        // commitB：16 < 30，必须 SHORTAGE 且零取出
        CommitResult shortage = inv.commit(level, rb.get().id(), Direction.UP);
        helper.assertValueEqual(CommitResult.Status.SHORTAGE, shortage.status(),
                "库存 16 < 30，提交 B 应为 SHORTAGE");
        helper.assertValueEqual(16L, storage.totalCount(), "SHORTAGE 必须零取出");

        boolean stillListed = inv.reservations(level, pos).stream()
                .anyMatch(r -> r.id().equals(rb.get().id()));
        helper.assertTrue(stillListed, "SHORTAGE 后预留 B 应仍留在预留表里");
        helper.assertTrue(inv.release(level, rb.get().id()), "release(B) 应成功");

        helper.assertValueEqual(16L, inv.available(level, pos, iron(1)),
                "释放 B 后可用量应回到 16");
        helper.assertValueEqual(96, 60 + 20 + (int) storage.totalCount(),
                "守恒：96 = 60（提交A）+ 20（外部取走）+ 16（余库）");
        helper.succeed();
    }

    // ---------------- 2. rack_registry_persistence ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void rack_registry_persistence(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RackControllerBlockEntity host = placeHost(helper);
        PalletRegistry registry = PalletRegistry.get(level);
        RackStorage storage = host.storage();

        storage.insert(new ItemStack(Items.IRON_INGOT, 500), false);
        storage.insert(new ItemStack(Items.COPPER_INGOT, 72), false);

        int occupied = storage.index().occupied();
        long total = storage.totalCount();
        int kinds = storage.summary().itemKinds();
        helper.assertTrue(occupied > 0, "应至少占用一个库位");
        helper.assertValueEqual(572L, total, "500 + 72 = 572");

        // 登记簿是 per-level SavedData，自己独立存档；BE 只存自己的 Rack 子 tag
        CompoundTag registryTag = registry.save(new CompoundTag(), level.registryAccess());
        helper.assertTrue(registryTag.contains("pallets", Tag.TAG_LIST), "登记簿应写出 pallets 列表");
        CompoundTag beTag = host.saveWithFullMetadata(level.registryAccess());
        helper.assertTrue(beTag.contains("Rack", Tag.TAG_COMPOUND), "宿主应写出 Rack 子 tag");

        // 新实例还原：只凭 BE 的 Rack 子 tag + 登记簿，不碰世界
        RackStorage restored = RackControllerBlockEntity.storageFromTag(
                beTag.getCompound("Rack"), registry);

        helper.assertValueEqual(occupied, restored.index().occupied(), "库位占用数应一致");
        helper.assertValueEqual(total, restored.totalCount(), "总量应相等");
        helper.assertValueEqual(kinds, restored.summary().itemKinds(), "汇总表物品种类应一致");
        helper.assertValueEqual(500L, restored.summary().count(Items.IRON_INGOT), "铁锭汇总应一致");
        helper.assertValueEqual(72L, restored.summary().count(Items.COPPER_INGOT), "铜锭汇总应一致");

        // 三表自洽：每个占用库位都能在登记簿里查到记录
        for (int loc = 0; loc < restored.slots(); loc++) {
            UUID id = restored.index().get(loc);
            if (id != null) {
                helper.assertTrue(restored.store().get(id) != null,
                        "库位 " + loc + " 的托盘 " + id + " 应能在登记簿里查到");
            }
        }
        helper.succeed();
    }
}
