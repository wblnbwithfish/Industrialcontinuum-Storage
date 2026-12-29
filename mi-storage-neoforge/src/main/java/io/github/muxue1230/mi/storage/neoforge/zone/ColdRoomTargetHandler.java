package io.github.muxue1230.mi.storage.neoforge.zone;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * 冷库目标温度的**服务端**应用逻辑（不含界面，可被 gametest 直接调）。
 *
 * <p>校验与写入复用 {@link ColdRoomBlockEntity#writeControl}（-30..10°C、拒绝非有限值/越界，
 * 被拒时旧目标保持不变）；成功后由方块实体负责同步客户端。</p>
 */
public final class ColdRoomTargetHandler {
    private ColdRoomTargetHandler() {}

    /** @return true 表示已应用；false 表示目标非法 / 方块不是冷库控制器 */
    public static boolean apply(ServerLevel level, BlockPos pos, double targetC) {
        if (level == null || pos == null) {
            return false;
        }
        if (!(level.getBlockEntity(pos) instanceof ColdRoomBlockEntity room)) {
            return false;
        }
        return room.setTargetCelsius(targetC);
    }
}
