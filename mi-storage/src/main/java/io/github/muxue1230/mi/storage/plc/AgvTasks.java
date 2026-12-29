package io.github.muxue1230.mi.storage.plc;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * AGV 路线任务桥（S3）：mi-storage 逻辑模块不依赖实体类，由加载器侧注册派发器实现。
 *
 * <p>PLC 指令 {@code mi_storage:agv_dispatch} 调用 {@link #dispatch}，
 * 加载器实现负责找到最近 AGV 实体并按地面导引标记/网格生成轴向路线后下达。</p>
 */
public final class AgvTasks {
    /** 派发器：在世界中为 (targetX,targetZ) 派一台 AGV；成功返回 1，找不到/不可达返回 0。 */
    @FunctionalInterface
    public interface Dispatcher {
        int dispatch(ServerLevel level, BlockPos from, int targetX, int targetZ);
    }

    private static volatile Dispatcher dispatcher;

    private AgvTasks() {}

    public static void setDispatcher(Dispatcher value) {
        dispatcher = value;
    }

    public static int dispatch(ServerLevel level, BlockPos from, int targetX, int targetZ) {
        Dispatcher current = dispatcher;
        if (current == null) {
            return 0;
        }
        return current.dispatch(level, from, targetX, targetZ);
    }
}
