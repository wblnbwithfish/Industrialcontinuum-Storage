package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.room.RoomApi;
import io.github.muxue1230.mi.api.room.RoomType;
import io.github.muxue1230.mi.storage.MiStorageIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 冷库 / 危险品库的房间类型登记与属性键（接入 Core {@link RoomApi}）。
 *
 * <p>逻辑模块只通过方块注册名判断围护，不引用加载器侧方块类。</p>
 */
public final class MiStorageRooms {
    public static final ResourceLocation COLD_ROOM = MiStorageIds.id("cold_room");
    public static final ResourceLocation HAZARD_STORE = MiStorageIds.id("hazard_store");

    private static boolean registered;

    private MiStorageRooms() {}

    /** 幂等登记房间类型；由 {@code MiStorage.init()} 调用。 */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        RoomApi rooms = MiApi.rooms();
        rooms.registerType(RoomType.of(COLD_ROOM, state -> isBlock(state, "cold_panel")));
        rooms.registerType(RoomType.of(HAZARD_STORE, state -> isBlock(state, "haz_wall")));
        registered = true;
    }

    private static boolean isBlock(BlockState state, String path) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(MiStorageIds.id(path));
    }
}
