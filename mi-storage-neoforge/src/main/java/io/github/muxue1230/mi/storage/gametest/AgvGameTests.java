package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.agv.AgvEntity;
import io.github.muxue1230.mi.storage.plc.AgvTasks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * S3：AGV（实体 + 地面导引标记 + PLC 路线任务桥）验收。
 *
 * <p>覆盖：实体生成与停稳装货；经 {@link AgvTasks}（PLC {@code mi_storage:agv_dispatch} 的派发桥）
 * 向最近 AGV 下达前往导引标记格的路线；行驶中拒装卸；每 tick 走 1 格，走完回到 IDLE 且载货保留；
 * 目标格无导引标记时派发失败。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class AgvGameTests {
    private static final String TEMPLATE = "empty";

    public AgvGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 40)
    public void entity_placeholder_textures_present(GameTestHelper helper) {
        ClassLoader loader = AgvGameTests.class.getClassLoader();
        helper.assertTrue(loader.getResource("assets/mi_storage/textures/entity/forklift.png") != null,
                "叉车实体占位贴图应存在");
        helper.assertTrue(loader.getResource("assets/mi_storage/textures/entity/agv.png") != null,
                "AGV 实体占位贴图应存在");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void agv_spawn_item_and_creative_tab(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var tab = net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB
                .get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mi_storage", "storage"));
        helper.assertTrue(tab != null, "应登记 mi_storage:storage 创造页签");
        helper.assertTrue(MiStorageBlocks.AGV_SPAWN_ITEM.get() != null, "AGV 生成物品应已注册");
        helper.assertTrue(MiStorageBlocks.FORKLIFT_SPAWN_ITEM.get() != null, "叉车生成物品应已注册");

        // 用生成物品右键地面生成 AGV，逻辑坐标立刻落在落点格
        BlockPos clickRel = new BlockPos(2, 2, 2);
        helper.setBlock(new BlockPos(2, 1, 2), MiStorageBlocks.GUIDE_MARKER.get());
        BlockPos clickAbs = helper.absolutePos(clickRel);
        net.minecraft.world.entity.player.Player player =
                net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
            sp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        }
        ItemStack stack = new ItemStack(MiStorageBlocks.AGV_SPAWN_ITEM.get());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
                net.minecraft.world.phys.Vec3.atCenterOf(clickAbs),
                net.minecraft.core.Direction.DOWN, clickAbs, false);
        net.minecraft.world.item.context.UseOnContext ctx = new net.minecraft.world.item.context.UseOnContext(
                level, player, net.minecraft.world.InteractionHand.MAIN_HAND, stack, hit);
        var result = stack.getItem().useOn(ctx);
        helper.assertTrue(result.consumesAction(), "右键应生成 AGV");
        var spawned = level.getEntitiesOfClass(AgvEntity.class,
                new net.minecraft.world.phys.AABB(clickAbs).inflate(2.0), net.minecraft.world.entity.Entity::isAlive);
        helper.assertValueEqual(1, spawned.size(), "应生成 1 台 AGV");
        AgvEntity agv = spawned.get(0);
        BlockPos landAbs = clickAbs.below();
        helper.assertValueEqual(landAbs.getX(), agv.agv().x(), "AGV 逻辑 X = 落点格 X");
        helper.assertValueEqual(landAbs.getZ(), agv.agv().z(), "AGV 逻辑 Z = 落点格 Z");
        helper.assertValueEqual(0, player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND).getCount(),
                "生存模式应消耗 1 个生成物品");
        agv.discard();
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void agv_follows_guide_marker_route_and_carries_cargo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos startRel = new BlockPos(2, 1, 2);
        BlockPos targetRel = new BlockPos(5, 1, 2);
        BlockPos noMarkerRel = new BlockPos(3, 1, 4);
        helper.setBlock(startRel, MiStorageBlocks.GUIDE_MARKER.get());
        helper.setBlock(targetRel, MiStorageBlocks.GUIDE_MARKER.get());
        BlockPos startAbs = helper.absolutePos(startRel);
        BlockPos targetAbs = helper.absolutePos(targetRel);

        AgvEntity agv = new AgvEntity(level, startAbs.getX() + 0.5D, startAbs.getY() + 1.0D, startAbs.getZ() + 0.5D);
        helper.assertTrue(level.addFreshEntity(agv), "AGV 实体应生成成功");
        helper.assertTrue(agv.isAlive(), "AGV 存活");

        // 停稳装货 10 沙
        helper.assertTrue(agv.insert(new ItemStack(Items.SAND, 10), false).isEmpty(), "停稳可装货 10");
        helper.assertValueEqual(10, agv.count(s -> s.is(Items.SAND)), "载货 10 沙");
        helper.assertFalse(agv.agv().moving(), "初始 IDLE");

        // PLC 派发桥：向最近 AGV 下达前往目标导引标记格的路线
        int dispatched = AgvTasks.dispatch(level, startAbs, targetAbs.getX(), targetAbs.getZ());
        helper.assertTrue(dispatched > 0, "派发成功应返回 AGV 实体 id");
        helper.assertValueEqual(agv.getId(), dispatched, "派发到最近的这台 AGV");
        helper.assertTrue(agv.agv().moving(), "下达路线后进入 MOVING");
        helper.assertValueEqual(3, agv.agv().stepsRemaining(), "从 x=2 到 x=5 共 3 步");

        // 行驶中拒装卸
        ItemStack rejected = agv.insert(new ItemStack(Items.GRAVEL, 5), false);
        helper.assertValueEqual(5, rejected.getCount(), "行驶中拒装");
        helper.assertTrue(agv.extract(s -> true, 5, false).isEmpty(), "行驶中拒卸");
        helper.assertValueEqual(10, agv.count(s -> true), "载货保持 10");

        // 目标格无导引标记 → 派发失败（不影响当前行驶）
        helper.assertValueEqual(0, AgvTasks.dispatch(level, startAbs, helper.absolutePos(noMarkerRel).getX(),
                helper.absolutePos(noMarkerRel).getZ()), "目标格无导引标记时派发失败");

        // 3 步路线按逻辑每 tick 一步；GameTest 网格远端区块偶发不在实体 tick 范围（自然 tick 不动），
        // 轮询时显式调 AgvEntity.tick() 推进，保证测试确定性（仍走实体 tick → syncPosition 真实路径）
        GametestWait.waitUntil(helper, () -> {
            if (agv.isAlive() && agv.agv().moving()) {
                agv.tick();
            }
            return !agv.agv().moving();
        }, 100, () -> {
            helper.assertFalse(agv.agv().moving(), "走完路线回到 IDLE");
            helper.assertValueEqual(targetAbs.getX(), agv.agv().x(), "到达目标格 X");
            helper.assertValueEqual(targetAbs.getZ(), agv.agv().z(), "到达目标格 Z");
            helper.assertTrue(Math.abs(agv.getX() - (targetAbs.getX() + 0.5D)) < 1e-6, "实体位置同步 X");
            helper.assertTrue(Math.abs(agv.getZ() - (targetAbs.getZ() + 0.5D)) < 1e-6, "实体位置同步 Z");
            helper.assertValueEqual(10, agv.count(s -> s.is(Items.SAND)), "到达后载货保留 10");

            // 停稳后可卸货
            ItemStack unloaded = agv.extract(s -> s.is(Items.SAND), 4, false);
            helper.assertValueEqual(4, unloaded.getCount(), "停稳后卸货 4");
            helper.assertValueEqual(6, agv.count(s -> s.is(Items.SAND)), "剩 6 沙");

            // 再派发到无标记格仍失败，且 AGV 保持停稳
            helper.assertValueEqual(0, AgvTasks.dispatch(level, targetAbs, helper.absolutePos(noMarkerRel).getX(),
                    helper.absolutePos(noMarkerRel).getZ()), "无标记目标派发失败");
            helper.assertFalse(agv.agv().moving(), "派发失败不移动");

            // 非 64 堆叠物品：载货与卸货均受物品单堆上限约束
            helper.assertValueEqual(6, agv.extract(s -> s.is(Items.SAND), 6, false).getCount(), "卸完剩余 6 沙");
            ItemStack pearlLeft = agv.insert(new ItemStack(Items.ENDER_PEARL, 64), false);
            helper.assertValueEqual(48, pearlLeft.getCount(), "末影珍珠单堆 16：64 只收 16 剩 48");
            helper.assertValueEqual(16, agv.count(s -> s.is(Items.ENDER_PEARL)), "载货 16 末影珍珠");
            helper.assertValueEqual(16, agv.extract(s -> s.is(Items.ENDER_PEARL), 64, false).getCount(),
                    "单次卸货不超过物品堆叠上限");
            agv.discard();
            helper.succeed();
        });
    }

    // ---------------- 3. 玩家右键 AGV 人工装卸 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void agv_player_interact_loads_and_unloads_cargo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos startRel = new BlockPos(2, 1, 2);
        BlockPos startAbs = helper.absolutePos(startRel);
        AgvEntity agv = new AgvEntity(level, startAbs.getX() + 0.5D, startAbs.getY() + 1.0D, startAbs.getZ() + 0.5D);
        helper.assertTrue(level.addFreshEntity(agv), "AGV 实体应生成成功");
        helper.assertTrue(agv.isPickable(), "AGV 应可被右键射线选中");

        Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        // 手持 32 铁锭右键：装货
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 32));
        helper.assertTrue(player.interactOn(agv, InteractionHand.MAIN_HAND).consumesAction(), "手持物品右键应装货");
        helper.assertValueEqual(32, agv.count(s -> s.is(Items.IRON_INGOT)), "AGV 应载 32 铁锭");
        helper.assertTrue(player.getItemInHand(InteractionHand.MAIN_HAND).isEmpty(), "装货后手持清空");

        // 再持 64：单堆容量 64 → 只收 32，手持剩 32
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 64));
        helper.assertTrue(player.interactOn(agv, InteractionHand.MAIN_HAND).consumesAction(), "再装货应部分接收");
        helper.assertValueEqual(64, agv.count(s -> s.is(Items.IRON_INGOT)), "载货封顶 64");
        helper.assertValueEqual(32, player.getItemInHand(InteractionHand.MAIN_HAND).getCount(), "手持剩 32");

        // 异种物品：拒收（PASS，不改手持/载货）
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_INGOT, 8));
        helper.assertFalse(player.interactOn(agv, InteractionHand.MAIN_HAND).consumesAction(), "异种物品应拒收");
        helper.assertValueEqual(8, player.getItemInHand(InteractionHand.MAIN_HAND).getCount(), "拒收后手持不变");
        helper.assertValueEqual(64, agv.count(s -> s.is(Items.IRON_INGOT)), "载货不变");

        // 空手右键：卸货进背包
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertTrue(player.interactOn(agv, InteractionHand.MAIN_HAND).consumesAction(), "空手右键应卸货");
        helper.assertTrue(agv.agv().cargoEmpty(), "AGV 卸空");
        int inInventory = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.is(Items.IRON_INGOT)) {
                inInventory += s.getCount();
            }
        }
        helper.assertValueEqual(64, inInventory, "背包收到 64 铁锭");

        // 行驶中：手持物品右键不装货（PASS）
        agv.assignRoute(java.util.List.of(new int[]{agv.agv().x() + 3, agv.agv().z()}));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SAND, 10));
        helper.assertFalse(player.interactOn(agv, InteractionHand.MAIN_HAND).consumesAction(), "行驶中不应装货");
        helper.assertValueEqual(10, player.getItemInHand(InteractionHand.MAIN_HAND).getCount(), "行驶中手持不变");
        helper.assertTrue(agv.agv().cargoEmpty(), "行驶中载货不变");
        agv.discard();
        helper.succeed();
    }

    // ---------------- 4. 存读档保留载货与逻辑坐标 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void agv_save_load_keeps_cargo_and_position(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos startRel = new BlockPos(2, 1, 2);
        BlockPos startAbs = helper.absolutePos(startRel);
        AgvEntity agv = new AgvEntity(level, startAbs.getX() + 0.5D, startAbs.getY() + 1.0D, startAbs.getZ() + 0.5D);
        helper.assertTrue(level.addFreshEntity(agv), "AGV 实体应生成成功");
        helper.assertTrue(agv.insert(new ItemStack(Items.SAND, 10), false).isEmpty(), "停稳可装货 10");
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        agv.save(tag);
        AgvEntity loaded = new AgvEntity(level, 0.5D, 0.0D, 0.5D);
        loaded.load(tag);
        helper.assertValueEqual(10, loaded.count(s -> s.is(Items.SAND)), "读档保留载货 10 沙");
        helper.assertValueEqual(agv.agv().x(), loaded.agv().x(), "读档保留逻辑 X");
        helper.assertValueEqual(agv.agv().z(), loaded.agv().z(), "读档保留逻辑 Z");
        agv.discard();
        loaded.discard();
        helper.succeed();
    }

    // ---------------- 5. 左键敲拆回收 + 行驶中拆除载货守恒 + 中键取物 ----------------

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public void agv_hurt_recovers_item_and_preserves_cargo_even_while_moving(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos startAbs = helper.absolutePos(new BlockPos(2, 1, 2));

        // 1. 生存玩家左键敲拆正在行驶中的载货 AGV → 返还生成物品 + 全部 20 铁锭守恒掉落
        AgvEntity movingAgv = new AgvEntity(level, startAbs.getX() + 0.5D, startAbs.getY() + 1.0D, startAbs.getZ() + 0.5D);
        helper.assertTrue(level.addFreshEntity(movingAgv), "AGV 应生成");
        helper.assertTrue(movingAgv.getPickResult().is(MiStorageBlocks.AGV_SPAWN_ITEM.get()),
                "中键取物应返回 AGV 生成物品");
        helper.assertTrue(movingAgv.insert(new ItemStack(Items.IRON_INGOT, 20), false).isEmpty(), "停稳装 20 铁");
        movingAgv.assignRoute(java.util.List.of(new int[]{movingAgv.agv().x() + 4, movingAgv.agv().z()}));
        movingAgv.tick();
        helper.assertTrue(movingAgv.agv().moving(), "AGV 应处于行驶中");

        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(startAbs).inflate(6.0D);
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box)
                .forEach(net.minecraft.world.entity.Entity::discard);

        Player survival = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        helper.assertTrue(movingAgv.hurt(level.damageSources().playerAttack(survival), 1.0F),
                "生存玩家左键应能敲拆回收 AGV");
        helper.assertTrue(movingAgv.isRemoved(), "敲拆后 AGV 应被移除");
        var drops1 = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box);
        boolean gotAgvItem = drops1.stream().anyMatch(e -> e.getItem().is(MiStorageBlocks.AGV_SPAWN_ITEM.get()));
        int droppedIron = drops1.stream().filter(e -> e.getItem().is(Items.IRON_INGOT))
                .mapToInt(e -> e.getItem().getCount()).sum();
        helper.assertTrue(gotAgvItem, "生存敲拆应掉落 AGV 生成物品");
        helper.assertValueEqual(20, droppedIron, "行驶中敲拆 AGV 仍应守恒掉出全部 20 铁锭");
        drops1.forEach(net.minecraft.world.entity.Entity::discard);

        // 2. 创造玩家左键敲拆：不掉生成物品，仍守恒掉出载货
        AgvEntity creativeAgv = new AgvEntity(level, startAbs.getX() + 0.5D, startAbs.getY() + 1.0D, startAbs.getZ() + 0.5D);
        helper.assertTrue(level.addFreshEntity(creativeAgv), "第二台 AGV 应生成");
        helper.assertTrue(creativeAgv.insert(new ItemStack(Items.GOLD_INGOT, 12), false).isEmpty(), "装 12 金锭");
        Player creative = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        helper.assertTrue(creativeAgv.hurt(level.damageSources().playerAttack(creative), 1.0F),
                "创造玩家左键应能敲拆 AGV");
        var drops2 = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box);
        boolean gotAgvCreative = drops2.stream().anyMatch(e -> e.getItem().is(MiStorageBlocks.AGV_SPAWN_ITEM.get()));
        int droppedGold = drops2.stream().filter(e -> e.getItem().is(Items.GOLD_INGOT))
                .mapToInt(e -> e.getItem().getCount()).sum();
        helper.assertFalse(gotAgvCreative, "创造敲拆不应掉落 AGV 生成物品");
        helper.assertValueEqual(12, droppedGold, "创造敲拆仍应守恒掉出 12 金锭");
        drops2.forEach(net.minecraft.world.entity.Entity::discard);

        // 3. UNLOADED_TO_CHUNK 卸载路径不掉货（防复制）
        AgvEntity unloadAgv = new AgvEntity(level, startAbs.getX() + 0.5D, startAbs.getY() + 1.0D, startAbs.getZ() + 0.5D);
        helper.assertTrue(level.addFreshEntity(unloadAgv), "第三台 AGV 应生成");
        helper.assertTrue(unloadAgv.insert(new ItemStack(Items.DIAMOND, 4), false).isEmpty(), "装 4 钻石");
        // 4. PLC 派发到远端未加载坐标应安全返回 0 且不得强制加载区块
        BlockPos farUnloaded = new BlockPos(300_000, startAbs.getY(), 300_000);
        helper.assertFalse(level.isLoaded(farUnloaded), "远端目标初始未加载");
        helper.assertValueEqual(0, AgvEntity.dispatchNearest(level, startAbs, farUnloaded.getX(), farUnloaded.getZ()),
                "向未加载远端派发应返回 0");
        helper.assertFalse(level.isLoaded(farUnloaded), "dispatchNearest 不得加载未加载区块");

        unloadAgv.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
        helper.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).isEmpty(),
                "UNLOADED_TO_CHUNK 不应掉落任何载货");
        helper.succeed();
    }
}
