package io.github.muxue1230.mi.storage.plc;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.plc.PlcCall;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.plc.PlcContext;
import io.github.muxue1230.mi.storage.MiStorageIds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;
import java.util.UUID;

/**
 * 预留释放指令（mi_storage:loc_release）：按预留 UUID 释放预留。
 * 参数 {@code UUID}；输出 {@code ok=1} 表示释放成功。
 */
public final class LocReleaseCommand implements PlcCommand {
    public static final ResourceLocation ID = MiStorageIds.id("loc_release");

    private static final PlcCall SCHEMA = PlcCall.of(8, PlcCall.Effect.TRANSACTION,
            Map.of("UUID", PlcCall.Type.TEXT), Map.of());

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
            UUID uuid = LocCommitCommand.parseUuid(in);
            ServerLevel level = ctx.level();
            if (level == null) {
                throw new IllegalArgumentException("需要服务端世界");
            }
            if (!ctx.spend(1)) {
                return Status.PENDING;
            }
            boolean released = MiApi.inventory().release(level, uuid);
            result.putInt("ok", released ? 1 : 0);
            return Status.DONE;
        } catch (RuntimeException e) {
            result.putString("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            return Status.FAILED;
        }
    }
}
