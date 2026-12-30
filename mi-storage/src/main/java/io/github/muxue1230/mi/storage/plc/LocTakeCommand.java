package io.github.muxue1230.mi.storage.plc;

import io.github.muxue1230.mi.api.inventory.InventoryHandle;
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

/**
 * 写指令 · 出库（mi_storage:loc_take）：从目标仓库/容器取出物品（S2b）。
 *
 * <p>参数：{@code ITEM}（物品 id）、{@code QTY}（数量，默认 1）、可选 {@code SIMULATE}（非 0 只试算）、
 * 目标（{@code X/Y/Z}、{@code POS}、{@code LABEL} 或缺省 {@code plcPos()}）。
 * 输出 {@code ok / taken / leftover}；{@code ok=1} 表示取满 QTY。</p>
 *
 * <p>真实取出成功会经写侧句柄推送 {@code RETRIEVE} 存储事件（供 PLC / 监听方响应）。</p>
 */
public final class LocTakeCommand implements PlcCommand {
    public static final ResourceLocation ID = MiStorageIds.id("loc_take");

    private static final PlcCall SCHEMA = PlcCall.of(8, PlcCall.Effect.TRANSACTION,
            Map.of("ITEM", PlcCall.Type.ITEM, "QTY", PlcCall.Type.NUMBER),
            Map.of("SIMULATE", PlcCall.Type.NUMBER,
                    "X", PlcCall.Type.NUMBER, "Y", PlcCall.Type.NUMBER, "Z", PlcCall.Type.NUMBER,
                    "POS", PlcCall.Type.NUMBER, "LABEL", PlcCall.Type.TEXT));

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
            boolean simulate = LocSupport.number(in, "simulate", 0.0) != 0.0;
            InventoryHandle handle = LocSupport.handleAt(level, pos);
            if (handle == null) {
                throw new IllegalArgumentException("目标不可读取（不是仓库宿主或容器）: " + pos);
            }
            if (!ctx.spend(1)) {
                return Status.PENDING;
            }
            if (simulate) {
                // 模拟不能循环重放同一份库存（会把同一批货重复计入），按整库/容器一次试算
                long available;
                io.github.muxue1230.mi.storage.port.StorageHost host = LocSupport.storageHostAt(level, pos);
                if (host != null) {
                    available = host.extractableCount(item);
                } else {
                    ItemStack got = handle.extract(s -> s.is(item), qty, true);
                    available = got == null ? 0L : got.getCount();
                }
                int taken = (int) Math.min(qty, Math.max(0L, available));
                result.putInt("ok", taken == qty ? 1 : 0);
                result.putInt("taken", taken);
                result.putInt("leftover", qty - taken);
                return Status.DONE;
            }
            int remaining = qty;
            int taken = 0;
            while (remaining > 0) {
                ItemStack got = handle.extract(s -> s.is(item), remaining, false);
                int count = got == null ? 0 : got.getCount();
                if (count <= 0) {
                    break;
                }
                taken += count;
                remaining -= count;
            }
            result.putInt("ok", remaining == 0 ? 1 : 0);
            result.putInt("taken", taken);
            result.putInt("leftover", remaining);
            return Status.DONE;
        } catch (RuntimeException e) {
            result.putString("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            return Status.FAILED;
        }
    }
}
