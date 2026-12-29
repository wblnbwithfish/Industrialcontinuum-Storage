package io.github.muxue1230.mi.storage.plc;

import io.github.muxue1230.mi.api.inventory.InventoryView;
import io.github.muxue1230.mi.api.plc.PlcApi;
import io.github.muxue1230.mi.api.plc.PlcCall;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.plc.PlcContext;
import io.github.muxue1230.mi.storage.MiStorageIds;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.port.RackHost;
import io.github.muxue1230.mi.storage.port.StorageHost;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 库位定位指令（mi_storage:loc_find）：从 {@code FROM} 起顺序扫描库位，
 * 找到第一个装有指定物品的库位。
 *
 * <p>逐库位扣 {@link PlcApi#inventoryCost(long)} 预算；预算耗尽返回 PENDING，
 * 进度（游标与起始位）记在 {@code ctx.state()}，下次扫描从断点继续。</p>
 *
 * <p>输出键：{@code found / slot / count / scanned}；未找到时 {@code slot = -1}。</p>
 */
public final class LocFindCommand implements PlcCommand {
    public static final ResourceLocation ID = MiStorageIds.id("loc_find");
    private static final String KEY_CURSOR = "cursor";
    private static final String KEY_FROM = "from";

    private static final PlcCall SCHEMA = PlcCall.of(8, PlcCall.Effect.READ,
            Map.of("ITEM", PlcCall.Type.ITEM),
            Map.of("FROM", PlcCall.Type.NUMBER,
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
            BlockPos pos = LocSupport.target(ctx, in);
            Item item = LocSupport.item(in, "item");
            int from = Math.max(0, LocSupport.integer(in, "from", 0));
            RackHost host = LocSupport.hostAt(level, pos);

            if (host != null) {
                RackStorage rack = host.storage();
                return findInRack(ctx, rack, item, from, result);
            }
            StorageHost storage = LocSupport.storageHostAt(level, pos);
            if (storage != null) {
                return findInHost(ctx, storage, item, from, result);
            }
            InventoryView view = LocSupport.viewAt(level, pos);
            return findInView(ctx, view, item, from, result);
        } catch (RuntimeException e) {
            result.putString("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            return Status.FAILED;
        }
    }

    private static Status findInRack(PlcContext ctx, RackStorage rack, Item item, int from, CompoundTag out) {
        int total = rack.slots();
        int cursor = resumeCursor(ctx, from, total);
        if (from >= total) {
            clearProgress(ctx);
            writeNotFound(out, 0);
            return Status.DONE;
        }
        final int perSlot = PlcApi.inventoryCost(1);
        for (int loc = cursor; loc < total; loc++) {
            if (!ctx.spend(perSlot)) {
                saveProgress(ctx, from, loc);
                out.putInt("scanned", loc - from);
                return Status.PENDING;
            }
            UUID id = rack.index().get(loc);
            if (id == null) {
                continue;
            }
            PalletRecord record = rack.store().get(id);
            if (record == null || record.item() != item) {
                continue;
            }
            clearProgress(ctx);
            out.putInt("found", 1);
            out.putInt("slot", loc);
            out.putInt("count", record.count());
            out.putInt("scanned", loc - from + 1);
            return Status.DONE;
        }
        clearProgress(ctx);
        writeNotFound(out, total - from);
        return Status.DONE;
    }

    /** 统一整库宿主：按库位索引扫描其快照（空位为 EMPTY，长度与 {@code slots()} 对齐）。 */
    private static Status findInHost(PlcContext ctx, StorageHost host, Item item, int from, CompoundTag out) {
        int total = host.slots();
        int cursor = resumeCursor(ctx, from, total);
        if (from >= total) {
            clearProgress(ctx);
            writeNotFound(out, 0);
            return Status.DONE;
        }
        final int perSlot = PlcApi.inventoryCost(1);
        List<ItemStack> stacks = null; // 首次真正扫到库位时才取快照，预算立即耗尽时不拷贝整库
        for (int loc = cursor; loc < total; loc++) {
            if (!ctx.spend(perSlot)) {
                saveProgress(ctx, from, loc);
                out.putInt("scanned", loc - from);
                return Status.PENDING;
            }
            if (stacks == null) {
                stacks = host.snapshot();
            }
            ItemStack stack = loc < stacks.size() ? stacks.get(loc) : ItemStack.EMPTY;
            if (stack.isEmpty() || !stack.is(item)) {
                continue;
            }
            clearProgress(ctx);
            out.putInt("found", 1);
            out.putInt("slot", loc);
            out.putInt("count", stack.getCount());
            out.putInt("scanned", loc - from + 1);
            return Status.DONE;
        }
        clearProgress(ctx);
        writeNotFound(out, total - from);
        return Status.DONE;
    }

    private static Status findInView(PlcContext ctx, InventoryView view, Item item, int from, CompoundTag out) {
        int total = view == null ? 0 : view.slots();
        int cursor = resumeCursor(ctx, from, total);
        if (from >= total) {
            clearProgress(ctx);
            writeNotFound(out, 0);
            return Status.DONE;
        }
        final int perSlot = PlcApi.inventoryCost(1);
        for (int loc = cursor; loc < total; loc++) {
            if (!ctx.spend(perSlot)) {
                saveProgress(ctx, from, loc);
                out.putInt("scanned", loc - from);
                return Status.PENDING;
            }
            ItemStack stack = view.get(loc);
            if (stack.isEmpty() || !stack.is(item)) {
                continue;
            }
            clearProgress(ctx);
            out.putInt("found", 1);
            out.putInt("slot", loc);
            out.putInt("count", stack.getCount());
            out.putInt("scanned", loc - from + 1);
            return Status.DONE;
        }
        clearProgress(ctx);
        writeNotFound(out, total - from);
        return Status.DONE;
    }

    private static int resumeCursor(PlcContext ctx, int from, int total) {
        CompoundTag state = ctx.state();
        int cursor = state.contains(KEY_CURSOR) && state.getInt(KEY_FROM) == from ? state.getInt(KEY_CURSOR) : from;
        if (cursor < from || cursor >= total) {
            cursor = from;
        }
        return cursor;
    }

    private static void saveProgress(PlcContext ctx, int from, int cursor) {
        CompoundTag state = ctx.state();
        state.putInt(KEY_FROM, from);
        state.putInt(KEY_CURSOR, cursor);
    }

    private static void clearProgress(PlcContext ctx) {
        CompoundTag state = ctx.state();
        state.remove(KEY_FROM);
        state.remove(KEY_CURSOR);
    }

    private static void writeNotFound(CompoundTag out, int scanned) {
        out.putInt("found", 0);
        out.putInt("slot", -1);
        out.putInt("count", 0);
        out.putInt("scanned", scanned);
    }
}
