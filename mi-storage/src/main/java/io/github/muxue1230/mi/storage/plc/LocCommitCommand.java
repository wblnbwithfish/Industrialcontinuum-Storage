package io.github.muxue1230.mi.storage.plc;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.inventory.CommitResult;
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
 * 预留提交指令（mi_storage:loc_commit）：按预留 UUID 提交扣减。
 *
 * <p>参数：{@code UUID}（{@link #ID} 预留返回的 uuid 文本）。
 * 输出 {@code ok / total / status}；{@code ok=1} 表示已提交。</p>
 */
public final class LocCommitCommand implements PlcCommand {
    public static final ResourceLocation ID = MiStorageIds.id("loc_commit");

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
            UUID uuid = parseUuid(in);
            ServerLevel level = ctx.level();
            if (level == null) {
                throw new IllegalArgumentException("需要服务端世界");
            }
            if (!ctx.spend(1)) {
                return Status.PENDING;
            }
            CommitResult committed = MiApi.inventory().commit(level, uuid, null);
            result.putInt("ok", committed.committed() ? 1 : 0);
            result.putLong("total", committed.total());
            result.putString("status", committed.status().name());
            return Status.DONE;
        } catch (RuntimeException e) {
            result.putString("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            return Status.FAILED;
        }
    }

    static UUID parseUuid(CompoundTag args) {
        String raw = LocSupport.string(args, "uuid");
        if (raw.isEmpty()) {
            throw new IllegalArgumentException("缺少参数 UUID");
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("非法 UUID: " + raw);
        }
    }
}
