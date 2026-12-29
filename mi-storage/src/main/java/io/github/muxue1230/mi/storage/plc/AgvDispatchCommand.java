package io.github.muxue1230.mi.storage.plc;

import io.github.muxue1230.mi.api.plc.PlcCall;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.plc.PlcContext;
import io.github.muxue1230.mi.storage.MiStorageIds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;

/**
 * AGV 路线任务指令（mi_storage:agv_dispatch，S3）：由 PLC 向最近 AGV 下达前往目标格的路线任务。
 *
 * <p>参数：{@code X}、{@code Z}（目标格，必填）。输出：{@code ok / agv}（派发成功 ok=1；
 * 找不到可用 AGV 则 ok=0）。</p>
 *
 * <p>派发细节（最近 AGV、地面导引标记校验、L 形轴向路线）由加载器侧经 {@link AgvTasks} 注入实现。</p>
 */
public final class AgvDispatchCommand implements PlcCommand {
    public static final ResourceLocation ID = MiStorageIds.id("agv_dispatch");

    private static final PlcCall SCHEMA = PlcCall.of(8, PlcCall.Effect.TRANSACTION,
            Map.of("X", PlcCall.Type.NUMBER, "Z", PlcCall.Type.NUMBER),
            Map.of());

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public PlcCall schema() {
        return SCHEMA;
    }

    @Override
    public Status execute(PlcContext ctx, CompoundTag args, CompoundTag out) {
        CompoundTag result = out == null ? new CompoundTag() : out;
        try {
            CompoundTag in = args == null ? new CompoundTag() : args;
            ServerLevel level = ctx.level();
            if (level == null) {
                throw new IllegalArgumentException("需要服务端世界");
            }
            int targetX = (int) Math.round(LocSupport.number(in, "x", 0.0));
            int targetZ = (int) Math.round(LocSupport.number(in, "z", 0.0));
            if (!ctx.spend(1)) {
                return Status.PENDING;
            }
            BlockPos from = ctx.plcPos();
            int ok = AgvTasks.dispatch(level, from, targetX, targetZ);
            result.putInt("ok", ok > 0 ? 1 : 0);
            result.putInt("agv", ok);
            result.putInt("target_x", targetX);
            result.putInt("target_z", targetZ);
            return Status.DONE;
        } catch (RuntimeException e) {
            result.putString("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            return Status.FAILED;
        }
    }
}
