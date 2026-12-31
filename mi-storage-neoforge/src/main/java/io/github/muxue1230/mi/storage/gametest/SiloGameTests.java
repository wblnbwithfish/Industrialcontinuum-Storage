package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.bulk.ArchState;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.silo.SiloBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.silo.SiloItemHandler;
import io.github.muxue1230.mi.storage.neoforge.silo.VibratorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** S1 散料：料仓（顶进底出/守恒/一仓一料/结拱/存读档）+ 振动器疏通。 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class SiloGameTests {

    private static final String TEMPLATE = "empty";

    public SiloGameTests() {}

    private static SiloBlockEntity placeSilo(GameTestHelper helper, BlockPos rel) {
        helper.setBlock(rel, MiStorageBlocks.SILO.get().defaultBlockState());
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(rel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof SiloBlockEntity, "料仓方块实体应存在");
        return (SiloBlockEntity) level.getBlockEntity(abs);
    }

    // ---------------- 1. 顶进底出 + 守恒 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void silo_top_in_bottom_out_conservation(GameTestHelper helper) {
        SiloBlockEntity silo = placeSilo(helper, new BlockPos(2, 1, 2));
        SiloItemHandler top = new SiloItemHandler(silo, Direction.UP);
        SiloItemHandler side = new SiloItemHandler(silo, Direction.NORTH);
        SiloItemHandler bottom = new SiloItemHandler(silo, Direction.DOWN);

        // 默认 200 m³ × 4 堆/m³ = 800 堆 = 51200 个
        helper.assertValueEqual(200L * 4L * 64L, silo.capacityItems(), "默认容量应为 200 m³ × 4 堆/m³");

        // 顶面进一整堆沙
        helper.assertTrue(top.insertItem(0, new ItemStack(Items.SAND, 64), false).isEmpty(), "顶面应能进料");
        helper.assertValueEqual(64L, silo.items(), "应存入 64 个沙");
        helper.assertValueEqual(1L, silo.stacks(), "64 个 = 1 堆");

        // 侧面/底面不能进
        helper.assertValueEqual(64, side.insertItem(0, new ItemStack(Items.SAND, 64), false).getCount(),
                "侧面不应允许进料");
        helper.assertValueEqual(64, bottom.insertItem(0, new ItemStack(Items.SAND, 64), false).getCount(),
                "底面不应允许进料");

        // 只有底面能出；顶面/侧面不能出
        helper.assertTrue(top.extractItem(0, 10, false).isEmpty(), "顶面不应允许出料");
        helper.assertTrue(side.extractItem(0, 10, false).isEmpty(), "侧面不应允许出料");

        // 模拟取出不改存量
        helper.assertValueEqual(64, bottom.extractItem(0, 64, true).getCount(), "模拟取出应返回全部 64 个");
        helper.assertValueEqual(64L, silo.items(), "模拟取出不得改存量");

        ItemStack out = bottom.extractItem(0, 10, false);
        helper.assertValueEqual(10, out.getCount(), "底面应能出 10 个");
        helper.assertTrue(out.is(Items.SAND), "出料应是沙");
        helper.assertValueEqual(54L, silo.items(), "64 - 10 = 54");

        // 守恒：已出 + 剩余 == 原入库
        helper.assertValueEqual(64L, silo.items() + out.getCount(), "守恒不变量");
        // 清空料仓：避免用例清理区域拆除料仓时把存量灌入全局掉落队列影响并发用例
        while (!silo.extract(s -> true, 64, false).isEmpty()) {}
        helper.succeed();
    }

    // ---------------- 2. 非散料 / 混装拒绝 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void silo_rejects_non_bulk_and_mixed(GameTestHelper helper) {
        SiloBlockEntity silo = placeSilo(helper, new BlockPos(2, 1, 2));
        SiloItemHandler top = new SiloItemHandler(silo, Direction.UP);

        helper.assertFalse(top.isItemValid(0, new ItemStack(Items.IRON_INGOT)), "铁锭不是散料");
        helper.assertTrue(top.isItemValid(0, new ItemStack(Items.SAND)), "沙是散料");

        // 非散料拒收
        helper.assertValueEqual(64, top.insertItem(0, new ItemStack(Items.IRON_INGOT, 64), false).getCount(),
                "非散料应整份退回");
        // 带自定义组件的散料拒收（防止静默剥离重命名/NBT）
        ItemStack namedSand = new ItemStack(Items.SAND, 16);
        namedSand.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                net.minecraft.network.chat.Component.literal("Special Sand"));
        helper.assertValueEqual(16, silo.insert(namedSand, false).getCount(),
                "带自定义组件的散料应整份退回，不得剥离组件");
        helper.assertValueEqual(0L, silo.items(), "拒收后应为空仓");

        // 先装沙
        helper.assertTrue(top.insertItem(0, new ItemStack(Items.SAND, 64), false).isEmpty(), "沙应能入库");
        // 再装砾石 → 一仓一料，整份退回
        helper.assertValueEqual(64, top.insertItem(0, new ItemStack(Items.GRAVEL, 64), false).getCount(),
                "异种散料应整份退回");
        helper.assertTrue(silo.storedItem() == Items.SAND, "仓内仍应是沙");
        helper.assertValueEqual(64L, silo.items(), "异种退回后存量不变");
        // 清空料仓后应允许换装另一种散料（一仓一料，换料需先清空）
        while (!silo.extract(s -> true, 64, false).isEmpty()) {}
        helper.assertTrue(silo.storedItem() == null, "清空后 storedItem 应归 null");
        helper.assertTrue(top.insertItem(0, new ItemStack(Items.GRAVEL, 32), false).isEmpty(),
                "清空后应可换装砾石");
        helper.assertTrue(silo.storedItem() == Items.GRAVEL, "换料后应记录砾石");
        helper.assertValueEqual(32L, silo.items(), "换料后存量 32");
        while (!silo.extract(s -> true, 64, false).isEmpty()) {}
        helper.succeed();
    }

    // ---------------- 3. 结拱挡住出料 + 振动器疏通 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void silo_jam_blocks_output_and_vibrator_clears(GameTestHelper helper) {
        SiloBlockEntity silo = placeSilo(helper, new BlockPos(2, 1, 2));
        SiloItemHandler top = new SiloItemHandler(silo, Direction.UP);
        SiloItemHandler bottom = new SiloItemHandler(silo, Direction.DOWN);

        // 火药粒度 85 ≥ 阈值 70 → 一装就结拱
        helper.assertTrue(top.insertItem(0, new ItemStack(Items.GUNPOWDER, 64), false).isEmpty(), "火药应能入库");
        helper.assertTrue(silo.jammed(), "细粉应结拱");
        helper.assertTrue(silo.archCause() == ArchState.Cause.GRANULARITY, "结拱原因应为粒度");

        // 堵塞期间不出料，存量不变（守恒）；模拟路径也必须一致（不能假装能出料）
        helper.assertTrue(bottom.extractItem(0, 64, true).isEmpty(), "堵塞期间模拟也不应出料");
        helper.assertTrue(silo.extract(s -> true, 64, true).isEmpty(), "宿主模拟出料同样受堵塞");
        helper.assertTrue(bottom.extractItem(0, 64, false).isEmpty(), "堵塞期间不应出料");
        helper.assertValueEqual(64L, silo.items(), "堵塞期间存量不变");

        // 旁边放振动器，再在振动器旁放红石块通电 → 疏通
        BlockPos vibratorRel = new BlockPos(3, 1, 2);
        helper.setBlock(vibratorRel, MiStorageBlocks.VIBRATOR.get().defaultBlockState());
        BlockPos vibratorAbs = helper.absolutePos(vibratorRel);
        helper.assertFalse(helper.getLevel().getBlockState(vibratorAbs).getValue(VibratorBlock.POWERED),
                "未通电时振动器不应处于 powered");

        BlockPos powerRel = new BlockPos(3, 2, 2);
        helper.setBlock(powerRel, net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState());
        helper.assertTrue(helper.getLevel().getBlockState(vibratorAbs).getValue(VibratorBlock.POWERED),
                "红石块供电后振动器应 powered");
        helper.assertFalse(silo.jammed(), "通电振动器应清除结拱");

        ItemStack out = bottom.extractItem(0, 64, false);
        helper.assertValueEqual(64, out.getCount(), "疏通后应能出完 64 个");
        helper.assertValueEqual(0L, silo.items(), "出空");
        helper.succeed();
    }

    // ---------------- 4. 存读档一致 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void silo_save_load_keeps_items_and_jam(GameTestHelper helper) {
        SiloBlockEntity silo = placeSilo(helper, new BlockPos(2, 1, 2));
        helper.assertTrue(silo.insert(new ItemStack(Items.GUNPOWDER, 100), false).isEmpty(), "入库 100 个火药");
        helper.assertTrue(silo.jammed(), "火药结拱");

        CompoundTag tag = silo.saveWithFullMetadata(helper.getLevel().registryAccess());
        BlockPos abs = helper.absolutePos(new BlockPos(2, 1, 2));
        SiloBlockEntity copy = new SiloBlockEntity(abs, helper.getLevel().getBlockState(abs));
        copy.loadWithComponents(tag, helper.getLevel().registryAccess());

        helper.assertValueEqual(100L, copy.items(), "读档后存量一致");
        helper.assertTrue(copy.storedItem() == Items.GUNPOWDER, "读档后物料一致");
        helper.assertTrue(copy.jammed(), "读档后堵塞态一致");
        helper.assertTrue(copy.extract(s -> true, 10, false).isEmpty(), "读档后仍堵着不出料");

        // 存档存量超过当前容量（如配置调小）读档：保留全部存量、只出不进，不得吞货
        long over = copy.capacityItems() + 1000L;
        CompoundTag overTag = new CompoundTag();
        overTag.putString("item", "minecraft:sand");
        overTag.putLong("items", over);
        overTag.putString("arch", "NONE");
        SiloBlockEntity overSilo = new SiloBlockEntity(abs, helper.getLevel().getBlockState(abs));
        overSilo.loadWithComponents(overTag, helper.getLevel().registryAccess());
        helper.assertValueEqual(over, overSilo.items(), "超容量存档读档保留全部存量");
        helper.assertValueEqual(64, overSilo.insert(new ItemStack(Items.SAND, 64), false).getCount(),
                "超容量期间拒收新料");
        helper.assertValueEqual(over, overSilo.items(), "拒收后存量不变");
        long drained = 0L;
        while (overSilo.items() > 0L) {
            drained += overSilo.extract(s -> true, 64, false).getCount();
        }
        helper.assertValueEqual(over, drained, "超容量存量可全部出料（守恒）");

        // 清空料仓：避免用例清理区域拆除料仓时把存量灌入全局掉落队列影响并发用例
        silo.vibrate();
        while (!silo.extract(s -> true, 64, false).isEmpty()) {}
        helper.succeed();
    }

    // ---------------- 5. 拆除掉落守恒（分 tick 队列） ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void silo_break_drops_stored_bulk_conserved(GameTestHelper helper) {
        SiloBlockEntity silo = placeSilo(helper, new BlockPos(2, 1, 2));
        helper.assertTrue(silo.insert(new ItemStack(Items.SAND, 100), false).isEmpty(), "入库 100 沙");
        BlockPos abs = helper.absolutePos(new BlockPos(2, 1, 2));

        helper.assertTrue(helper.getLevel().destroyBlock(abs, false), "拆除料仓应成功");
        GametestWait.waitUntil(helper,
                () -> DropProbe.count(helper.getLevel(), abs, Items.SAND) >= 100L, 100, () -> {
            long dropped = DropProbe.count(helper.getLevel(), abs, Items.SAND);
            helper.assertValueEqual(100L, dropped, "拆除料仓应掉落全部 100 个沙（守恒）");
            helper.succeed();
        });
    }

    // ---------------- 6. 能力路径单次出料不超过槽位上限 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void silo_item_handler_extract_caps_to_slot_limit(GameTestHelper helper) {
        SiloBlockEntity silo = placeSilo(helper, new BlockPos(2, 1, 2));
        SiloItemHandler top = new SiloItemHandler(silo, Direction.UP);
        SiloItemHandler bottom = new SiloItemHandler(silo, Direction.DOWN);
        helper.assertTrue(top.insertItem(0, new ItemStack(Items.SAND, 64), false).isEmpty(), "第一批 64 沙入库");
        helper.assertTrue(top.insertItem(0, new ItemStack(Items.SAND, 64), false).isEmpty(), "第二批 64 沙入库");
        helper.assertValueEqual(128L, silo.items(), "仓内应有 128 沙");

        ItemStack out = bottom.extractItem(0, 1000, false);
        helper.assertValueEqual(64, out.getCount(), "能力单次取出不应超过槽位上限 64");
        helper.assertValueEqual(64L, silo.items(), "剩余 64 沙守恒");
        helper.assertValueEqual(64, bottom.extractItem(0, 1000, true).getCount(), "模拟取同样截断为 64");

        while (!silo.extract(s -> true, 64, false).isEmpty()) {}
        helper.succeed();
    }
}
