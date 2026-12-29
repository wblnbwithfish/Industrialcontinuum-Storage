package io.github.muxue1230.mi.storage.neoforge.agv;

import net.minecraft.world.level.block.Block;

/**
 * AGV 地面导引标记（S3）：铺在地面，AGV 路线任务的目标格需有导引标记；
 * PLC 经 {@code mi_storage:agv_dispatch} 向最近 AGV 下达前往标记格的路线任务。
 */
public class GuideMarkerBlock extends Block {
    public GuideMarkerBlock(Properties properties) {
        super(properties);
    }
}
