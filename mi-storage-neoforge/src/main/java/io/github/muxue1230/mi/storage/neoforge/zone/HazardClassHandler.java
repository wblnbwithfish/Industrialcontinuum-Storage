package io.github.muxue1230.mi.storage.neoforge.zone;

import io.github.muxue1230.mi.storage.logic.HazardRoom;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * 危险品库分类标记的**服务端**应用逻辑（不含界面，可被 gametest 直接调）。
 *
 * <p>规则：去空白后长度 ≤ {@link HazardRoom#MAX_CLASS_LENGTH}；空串按逻辑层回落到默认
 * {@code general}；超长直接拒绝并保留旧分类。</p>
 */
public final class HazardClassHandler {
    private HazardClassHandler() {}

    public static boolean valid(String value) {
        if (value == null) {
            return false;
        }
        return value.trim().length() <= HazardRoom.MAX_CLASS_LENGTH;
    }

    /** @return true 表示已应用；false 表示超长 / 目标方块不是危险品库（旧分类保持不变） */
    public static boolean apply(ServerLevel level, BlockPos pos, String value) {
        if (level == null || pos == null || !valid(value)) {
            return false;
        }
        if (!(level.getBlockEntity(pos) instanceof HazardStoreBlockEntity store)) {
            return false;
        }
        store.setHazardClass(value);
        return true;
    }
}
