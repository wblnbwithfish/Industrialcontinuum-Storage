package io.github.muxue1230.mi.storage.plc;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.inventory.Reservation;
import io.github.muxue1230.mi.api.plc.PlcCall;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.plc.PlcContext;
import io.github.muxue1230.mi.storage.MiStorageIds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Optional;

/**
 * 库位预留指令（mi_storage:loc_reserve）：在目标仓库按物品与数量建立预留。
 *
 * <p>参数：{@code ITEM}（物品 id）、{@code QTY}（数量）、可选 {@code TTL}（秒，默认 60）、
 * 目标（{@code X/Y/Z} 或 {@code LABEL}）。成功输出 {@code ok=1 / count / uuid}；
 * 库存不足输出 {@code ok=0}（不是错误）。</p>
 */
public final class LocReserveCommand implements PlcCommand {
    public static final ResourceLocation ID = MiStorageIds.id("loc_reserve");
    private static final double DEFAULT_TTL_SECONDS = 60.0;

    private static final PlcCall SCHEMA = PlcCall.of(8, PlcCall.Effect.TRANSACTION,
            Map.of("ITEM", PlcCall.Type.ITEM, "QTY", PlcCall.Type.NUMBER),
            Map.of("TTL", PlcCall.Type.NUMBER,
                    "X", PlcCall.Type.NUMBER, "Y", PlcCall.Type.NUMBER, "Z", PlcCall.Type.NUMBER,
                    "LABEL", PlcCall.Type.TEXT));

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
            BlockPos pos = LocSupport.target(ctx, in);
            Item item = LocSupport.item(in, "item");
            int qty = Math.max(1, LocSupport.integer(in, "qty", 1));
            double ttlSeconds = Math.max(0.0, LocSupport.number(in, "ttl", DEFAULT_TTL_SECONDS));
            int ttlTicks = Math.max(20, (int) Math.round(ttlSeconds * 20.0));
            if (!ctx.spend(1)) {
                return Status.PENDING;
            }
            Optional<Reservation> reservation = MiApi.inventory()
                    .reserve(level, pos, new ItemStack(item), qty, ttlTicks);
            if (reservation.isEmpty()) {
                result.putInt("ok", 0);
                result.putInt("count", 0);
                return Status.DONE;
            }
            result.putInt("ok", 1);
            result.putInt("count", reservation.get().count());
            result.putString("uuid", reservation.get().id().toString());
            return Status.DONE;
        } catch (RuntimeException e) {
            result.putString("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            return Status.FAILED;
        }
    }
}
