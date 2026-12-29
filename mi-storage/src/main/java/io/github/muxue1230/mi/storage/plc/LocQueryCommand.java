package io.github.muxue1230.mi.storage.plc;

import io.github.muxue1230.mi.api.plc.PlcApi;
import io.github.muxue1230.mi.api.plc.PlcCall;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.plc.PlcContext;
import io.github.muxue1230.mi.storage.MiStorageIds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * 库位查询指令（mi_storage:loc_query）。
 * 预算按 MiApi.plc().budgetPerScan() 逐格消耗，耗尽时返回 PENDING 并在 state 里保留进度。
 */
public final class LocQueryCommand implements PlcCommand {
    public static final ResourceLocation ID = MiStorageIds.id("loc_query");
    private static final String KEY_SCANNED = "scanned";

    private static final PlcCall SCHEMA = PlcCall.of(8, PlcCall.Effect.READ,
            Map.of("SLOTS", PlcCall.Type.NUMBER), Map.of());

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
        int slots = Math.max(0, LocSupport.integer(args, "slots", 0));
        int scanned = Math.max(0, ctx.state().getInt(KEY_SCANNED));
        if (scanned > slots) {
            scanned = 0;
        }

        final int perSlot = PlcApi.inventoryCost(1);
        while (scanned < slots) {
            if (!ctx.spend(perSlot)) {
                ctx.state().putInt(KEY_SCANNED, scanned);
                if (out != null) {
                    out.putInt("scanned", scanned);
                }
                return Status.PENDING;
            }
            scanned++;
        }

        ctx.state().putInt(KEY_SCANNED, scanned);
        if (out != null) {
            out.putInt("scanned", scanned);
            out.putInt("slots", slots);
            out.putInt("cost", PlcApi.inventoryCost(slots));
        }
        return Status.DONE;
    }
}
