package io.github.muxue1230.mi.storage.gametest;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.room.Room;
import io.github.muxue1230.mi.api.room.RoomApi;
import io.github.muxue1230.mi.storage.logic.MiStorageRooms;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.zone.HazardStoreBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * S3：冷库 / 危险品库（围护封闭空间洪水填充 ≤16384 格）验收。
 *
 * <p>覆盖：5×5×5 围护（内部 3×3×3 = 27 格）成型；拆一块围护即失效、补回恢复；
 * 冷库温度每 tick 变化并在 ≤4°C 时腐烂延缓 0.25 倍；危险品库分类标记；
 * ControlPoint 读数与存读档（读档后按现成围护重算成型）。</p>
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class ZoneRoomGameTests {
    private static final String TEMPLATE = "empty";

    public ZoneRoomGameTests() {}

    private static void buildBox(GameTestHelper helper, BlockPos centerRel, Block shell) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    boolean boundary = Math.abs(dx) == 2 || Math.abs(dy) == 2 || Math.abs(dz) == 2;
                    if (boundary) {
                        helper.setBlock(centerRel.offset(dx, dy, dz), shell);
                    }
                }
            }
        }
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public void cold_room_forms_cools_and_persists(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centerRel = new BlockPos(3, 3, 3);
        helper.setBlock(centerRel, MiStorageBlocks.COLD_ROOM.get());
        BlockPos abs = helper.absolutePos(centerRel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof ColdRoomBlockEntity, "冷库控制器方块实体应存在");
        ColdRoomBlockEntity be = (ColdRoomBlockEntity) level.getBlockEntity(abs);
        helper.assertFalse(be.room().formed(), "未围护时不成型");
        helper.assertTrue(Math.abs(be.readControl("CURRENT_C") - 20.0) < 1e-9, "初始 20°C");
        helper.assertTrue(Math.abs(be.readControl("SPOIL_FACTOR") - 1.0) < 1e-9, "未成型腐烂系数 1.0");

        buildBox(helper, centerRel, MiStorageBlocks.COLD_PANEL.get());
        helper.assertTrue(be.room().formed(), "围护封闭后应成型");
        helper.assertTrue(Math.abs(be.readControl("FORMED") - 1.0) < 1e-9, "FORMED=1");
        helper.assertTrue(Math.abs(be.readControl("CELLS") - 27.0) < 1e-9, "内部 27 格");
        helper.assertTrue(Math.abs(be.readControl("VOLUME") - 27.0) < 1e-9, "体积 27 m³");
        helper.assertTrue(Math.abs(be.readControl("TARGET_C") - (-5.0)) < 1e-9, "默认目标 -5°C");
        helper.assertTrue(MiApi.rooms().type(MiStorageRooms.COLD_ROOM).isPresent(), "冷库房间类型已登记");
        Room published = MiApi.rooms().room(level, abs).orElse(null);
        helper.assertTrue(published != null && MiStorageRooms.COLD_ROOM.equals(published.type().id()),
                "成型后冷库房间已发布到 RoomApi");
        BlockPos insideAbs = helper.absolutePos(centerRel.offset(1, 0, 0));
        helper.assertTrue(MiApi.rooms().roomsAt(level, insideAbs).stream()
                        .anyMatch(r -> MiStorageRooms.COLD_ROOM.equals(r.type().id())),
                "库内坐标经 roomsAt 可查到冷库房间");
        helper.assertTrue(Math.abs(MiApi.rooms().property(level, insideAbs, RoomApi.TEMPERATURE)
                - (be.room().currentCelsius() + 273.15)) < 1e-9, "RoomApi 温度（K）换算一致");

        helper.runAfterDelay(30, () -> {
            double tempAfter30 = be.room().currentCelsius();
            helper.assertTrue(tempAfter30 < 20.0, "30 tick 后开始降温，当前=" + tempAfter30);
            helper.assertTrue(tempAfter30 >= 16.9 && tempAfter30 <= 17.1, "30 tick 降 3°C → 17°C，实际=" + tempAfter30);
            helper.runAfterDelay(200, () -> {
                double tempAfter230 = be.room().currentCelsius();
                helper.assertTrue(tempAfter230 <= 4.0, "约 230 tick 后应 ≤4°C，实际=" + tempAfter230);
                helper.assertTrue(Math.abs(be.readControl("SPOIL_FACTOR") - 0.25) < 1e-9, "腐烂延缓 0.25 倍");

                // 拆一块围护 → 失效；补回 → 恢复成型且温度状态保留
                BlockPos wallRel = centerRel.offset(2, 0, 0);
                helper.setBlock(wallRel, Blocks.AIR.defaultBlockState());
                helper.assertFalse(be.room().formed(), "缺一块围护即失效");
                helper.assertTrue(Math.abs(be.readControl("FORMED")) < 1e-9, "FORMED=0");
                helper.assertTrue(Math.abs(be.readControl("CELLS")) < 1e-9, "CELLS=0");
                helper.assertTrue(MiApi.rooms().room(level, abs).isEmpty(), "失效后房间应从 RoomApi 撤回");
                helper.setBlock(wallRel, MiStorageBlocks.COLD_PANEL.get());
                helper.assertTrue(be.room().formed(), "补回围护后恢复成型");
                helper.assertTrue(Math.abs(be.readControl("CELLS") - 27.0) < 1e-9, "恢复 27 格");
                helper.assertTrue(MiApi.rooms().room(level, abs).isPresent(), "补回后重新发布到 RoomApi");

                // 存读档：设置目标温度与标签，读档后按现成围护重算成型
                be.room().setTargetCelsius(-18.0);
                be.setLabel("cold-a");
                CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
                ColdRoomBlockEntity copy = new ColdRoomBlockEntity(abs,
                        MiStorageBlocks.COLD_ROOM.get().defaultBlockState());
                copy.loadWithComponents(saved, level.registryAccess());
                copy.setLevel(level);
                helper.assertValueEqual("cold-a", copy.label(), "读档保留标签");
                helper.assertTrue(copy.room().formed(), "读档后重新识别围护成型");
                helper.assertTrue(Math.abs(copy.readControl("CELLS") - 27.0) < 1e-9, "读档内部 27 格");
                helper.assertTrue(Math.abs(copy.readControl("TARGET_C") - (-18.0)) < 1e-9, "读档保留目标温度 -18°C");
                helper.assertTrue(Math.abs(copy.readControl("CURRENT_C") - be.room().currentCelsius()) < 1e-6,
                        "读档保留当前温度");
                helper.succeed();
            });
        });
    }

    /** RoomApi 发布的房间 contains 必须按真实内部格判定：包围盒内的内部隔墙不算房间内部。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void cold_room_room_view_contains_only_interior_cells(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centerRel = new BlockPos(3, 3, 3);
        helper.setBlock(centerRel, MiStorageBlocks.COLD_ROOM.get());
        buildBox(helper, centerRel, MiStorageBlocks.COLD_PANEL.get());
        BlockPos pillarRel = centerRel.offset(1, 0, 0);
        helper.setBlock(pillarRel, MiStorageBlocks.COLD_PANEL.get());
        BlockPos abs = helper.absolutePos(centerRel);
        ColdRoomBlockEntity be = level.getBlockEntity(abs) instanceof ColdRoomBlockEntity c ? c : null;
        helper.assertTrue(be != null && be.room().formed(), "带内部隔墙的围护仍应成型");
        helper.assertTrue(Math.abs(be.readControl("CELLS") - 26.0) < 1e-9, "内部 27 - 1 = 26 格");

        Room room = MiApi.rooms().room(level, abs).orElse(null);
        helper.assertTrue(room != null && MiStorageRooms.COLD_ROOM.equals(room.type().id()), "冷库房间已发布");
        helper.assertTrue(room.contains(abs), "控制器所在内部格命中");
        BlockPos pillarAbs = helper.absolutePos(pillarRel);
        helper.assertFalse(room.contains(pillarAbs), "包围盒内的围护隔墙不算内部");
        helper.assertFalse(room.contains(helper.absolutePos(centerRel.offset(2, 0, 0))), "围护墙不算内部");
        helper.assertTrue(MiApi.rooms().roomsAt(level, pillarAbs).stream()
                        .noneMatch(r -> MiStorageRooms.COLD_ROOM.equals(r.type().id())),
                "隔墙坐标经 roomsAt 不应查到冷库");
        helper.assertTrue(MiApi.rooms().roomsAt(level, abs).stream()
                        .anyMatch(r -> MiStorageRooms.COLD_ROOM.equals(r.type().id())),
                "内部坐标经 roomsAt 可查到冷库");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void cold_room_write_control_sets_target(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centerRel = new BlockPos(3, 3, 3);
        helper.setBlock(centerRel, MiStorageBlocks.COLD_ROOM.get());
        BlockPos abs = helper.absolutePos(centerRel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof ColdRoomBlockEntity, "冷库控制器方块实体应存在");
        ColdRoomBlockEntity be = (ColdRoomBlockEntity) level.getBlockEntity(abs);

        helper.assertTrue(be.writeControl("target_c", -18.0), "TARGET_C 写入应被接受（键名大小写不敏感）");
        helper.assertTrue(Math.abs(be.readControl("TARGET_C") - (-18.0)) < 1e-9, "目标温度应更新为 -18°C");
        helper.assertFalse(be.writeControl("TARGET_C", -30.1), "低于下限 -30°C 应拒绝");
        helper.assertFalse(be.writeControl("TARGET_C", 10.1), "高于上限 10°C 应拒绝");
        helper.assertFalse(be.writeControl("TARGET_C", Double.NaN), "NaN 应拒绝");
        helper.assertFalse(be.writeControl("TARGET_C", Double.POSITIVE_INFINITY), "无穷大应拒绝");
        helper.assertTrue(Math.abs(be.readControl("TARGET_C") - (-18.0)) < 1e-9, "被拒后目标温度保持不变");
        helper.assertFalse(be.writeControl("UNKNOWN", 1.0), "未知控制键应拒绝");
        helper.assertTrue(be.writeControl("TARGET_C", 10.0), "上限 10°C 应接受");
        helper.assertTrue(Math.abs(be.readControl("TARGET_C") - 10.0) < 1e-9, "目标温度 10°C");
        helper.assertTrue(be.writeControl("TARGET_C", -30.0), "下限 -30°C 应接受");
        helper.assertTrue(Math.abs(be.readControl("TARGET_C") - (-30.0)) < 1e-9, "目标温度 -30°C");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void cold_room_target_handler_and_sync(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centerRel = new BlockPos(3, 3, 3);
        helper.setBlock(centerRel, MiStorageBlocks.COLD_ROOM.get());
        BlockPos abs = helper.absolutePos(centerRel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof ColdRoomBlockEntity, "冷库控制器方块实体应存在");
        ColdRoomBlockEntity be = (ColdRoomBlockEntity) level.getBlockEntity(abs);

        helper.assertTrue(io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomTargetHandler
                .apply(level, abs, -18.0), "合法目标温度应被接受");
        helper.assertTrue(Math.abs(be.readControl("TARGET_C") - (-18.0)) < 1e-9, "目标温度应更新为 -18°C");
        helper.assertFalse(io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomTargetHandler
                .apply(level, abs, -30.1), "越界目标应被拒");
        helper.assertFalse(io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomTargetHandler
                .apply(level, abs, Double.NaN), "NaN 应被拒");
        helper.assertTrue(Math.abs(be.readControl("TARGET_C") - (-18.0)) < 1e-9, "被拒后目标温度保持不变");

        // 客户端同步包：目标温度随 getUpdateTag 下发，GUI 初始显示不为空
        CompoundTag syncTag = be.getUpdateTag(level.registryAccess());
        ColdRoomBlockEntity clientCopy = new ColdRoomBlockEntity(be.getBlockPos(), be.getBlockState());
        clientCopy.loadWithComponents(syncTag, level.registryAccess());
        helper.assertTrue(Math.abs(clientCopy.readControl("TARGET_C") - (-18.0)) < 1e-9,
                "更新包应携带目标温度");
        helper.assertTrue(be.getUpdatePacket() != null, "应能构造客户端更新包");

        // 非冷库方块：拒绝
        BlockPos otherRel = new BlockPos(2, 2, 2);
        helper.setBlock(otherRel, Blocks.STONE.defaultBlockState());
        helper.assertFalse(io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomTargetHandler
                .apply(level, helper.absolutePos(otherRel), -5.0), "目标不是冷库控制器应拒绝");

        // payload 编解码往返
        io.github.muxue1230.mi.storage.neoforge.net.SetColdRoomTargetPayload original =
                new io.github.muxue1230.mi.storage.neoforge.net.SetColdRoomTargetPayload(abs, -18.5);
        net.minecraft.network.RegistryFriendlyByteBuf buf = new net.minecraft.network.RegistryFriendlyByteBuf(
                io.netty.buffer.Unpooled.buffer(), level.registryAccess(),
                net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE);
        io.github.muxue1230.mi.storage.neoforge.net.SetColdRoomTargetPayload.STREAM_CODEC.encode(buf, original);
        io.github.muxue1230.mi.storage.neoforge.net.SetColdRoomTargetPayload decoded =
                io.github.muxue1230.mi.storage.neoforge.net.SetColdRoomTargetPayload.STREAM_CODEC.decode(buf);
        helper.assertTrue(original.equals(decoded), "payload 应往返一致");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void hazard_store_class_handler_and_sync(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centerRel = new BlockPos(3, 3, 3);
        helper.setBlock(centerRel, MiStorageBlocks.HAZARD_STORE.get());
        BlockPos abs = helper.absolutePos(centerRel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof HazardStoreBlockEntity, "危险品库控制器方块实体应存在");
        HazardStoreBlockEntity be = (HazardStoreBlockEntity) level.getBlockEntity(abs);
        helper.assertValueEqual("general", be.room().hazardClass(), "默认分类 general");

        helper.assertTrue(io.github.muxue1230.mi.storage.neoforge.zone.HazardClassHandler
                .apply(level, abs, "  flammable  "), "合法分类应被接受（自动去空白）");
        helper.assertValueEqual("flammable", be.room().hazardClass(), "分类应写入 flammable");
        String tooLong = "X".repeat(io.github.muxue1230.mi.storage.logic.HazardRoom.MAX_CLASS_LENGTH + 1);
        helper.assertFalse(io.github.muxue1230.mi.storage.neoforge.zone.HazardClassHandler
                .apply(level, abs, tooLong), "超长分类应被拒");
        helper.assertValueEqual("flammable", be.room().hazardClass(), "被拒后旧分类必须保留");
        helper.assertTrue(io.github.muxue1230.mi.storage.neoforge.zone.HazardClassHandler
                .apply(level, abs, "   "), "空白串应按默认分类回落");
        helper.assertValueEqual("general", be.room().hazardClass(), "空白串回落到 general");

        // 客户端同步包：分类随 getUpdateTag 下发，GUI 初始显示不为空
        io.github.muxue1230.mi.storage.neoforge.zone.HazardClassHandler.apply(level, abs, "oxidizer");
        CompoundTag syncTag = be.getUpdateTag(level.registryAccess());
        HazardStoreBlockEntity clientCopy = new HazardStoreBlockEntity(be.getBlockPos(), be.getBlockState());
        clientCopy.loadWithComponents(syncTag, level.registryAccess());
        helper.assertValueEqual("oxidizer", clientCopy.room().hazardClass(), "更新包应携带危险品分类");
        helper.assertTrue(be.getUpdatePacket() != null, "应能构造客户端更新包");

        // 非危险品库方块：拒绝
        BlockPos otherRel = new BlockPos(2, 2, 2);
        helper.setBlock(otherRel, Blocks.STONE.defaultBlockState());
        helper.assertFalse(io.github.muxue1230.mi.storage.neoforge.zone.HazardClassHandler
                .apply(level, helper.absolutePos(otherRel), "flammable"), "目标不是危险品库应拒绝");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public void hazard_store_forms_with_containment_walls(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centerRel = new BlockPos(3, 3, 3);
        helper.setBlock(centerRel, MiStorageBlocks.HAZARD_STORE.get());
        BlockPos abs = helper.absolutePos(centerRel);
        helper.assertTrue(level.getBlockEntity(abs) instanceof HazardStoreBlockEntity, "危险品库控制器方块实体应存在");
        HazardStoreBlockEntity be = (HazardStoreBlockEntity) level.getBlockEntity(abs);
        helper.assertFalse(be.room().formed(), "未围护时不成型");

        buildBox(helper, centerRel, MiStorageBlocks.HAZ_WALL.get());
        helper.assertTrue(be.room().formed(), "围护封闭后应成型");
        helper.assertTrue(Math.abs(be.readControl("FORMED") - 1.0) < 1e-9, "FORMED=1");
        helper.assertTrue(Math.abs(be.readControl("CELLS") - 27.0) < 1e-9, "内部 27 格");
        helper.assertTrue(Math.abs(be.readControl("VOLUME") - 27.0) < 1e-9, "体积 27 m³");
        be.room().setHazardClass("flammable");
        helper.assertValueEqual("flammable", be.room().hazardClass(), "危险品分类 flammable");
        helper.assertTrue(MiApi.rooms().type(MiStorageRooms.HAZARD_STORE).isPresent(), "危险品库房间类型已登记");
        helper.assertTrue(MiApi.rooms().room(level, abs)
                .map(r -> MiStorageRooms.HAZARD_STORE.equals(r.type().id())).orElse(false),
                "成型后危险品库房间已发布到 RoomApi");

        BlockPos wallRel = centerRel.offset(0, 2, 0);
        helper.setBlock(wallRel, Blocks.AIR.defaultBlockState());
        helper.assertFalse(be.room().formed(), "缺一块围护墙即失效");
        helper.assertTrue(Math.abs(be.readControl("CELLS")) < 1e-9, "失效后 CELLS=0");
        helper.assertTrue(MiApi.rooms().room(level, abs).isEmpty(), "失效后危险品库房间应从 RoomApi 撤回");
        helper.setBlock(wallRel, MiStorageBlocks.HAZ_WALL.get());
        helper.assertTrue(be.room().formed(), "补回围护墙后恢复成型");
        helper.assertTrue(MiApi.rooms().room(level, abs).isPresent(), "补回后危险品库房间重新发布");

        be.setLabel("haz-a");
        CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
        HazardStoreBlockEntity copy = new HazardStoreBlockEntity(abs,
                MiStorageBlocks.HAZARD_STORE.get().defaultBlockState());
        copy.loadWithComponents(saved, level.registryAccess());
        copy.setLevel(level);
        helper.assertValueEqual("haz-a", copy.label(), "读档保留标签");
        helper.assertValueEqual("flammable", copy.room().hazardClass(), "读档保留危险品分类");
        helper.assertTrue(copy.room().formed(), "读档后重新识别围护成型");
        helper.assertTrue(Math.abs(copy.readControl("CELLS") - 27.0) < 1e-9, "读档内部 27 格");
        helper.succeed();
    }
}
