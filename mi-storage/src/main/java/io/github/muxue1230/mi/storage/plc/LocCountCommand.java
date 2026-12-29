package io.github.muxue1230.mi.storage.plc;

import io.github.muxue1230.mi.api.inventory.InventoryView;
import io.github.muxue1230.mi.api.plc.PlcApi;
import io.github.muxue1230.mi.api.plc.PlcCall;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.plc.PlcContext;
import io.github.muxue1230.mi.storage.MiStorageIds;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.port.RackHost;
import io.github.muxue1230.mi.storage.port.StorageHost;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/**
 * 库存计数指令（mi_storage:loc_count）。
 *
 * <p>读取目标仓库里指定物品的总量与可用量（扣除预留）。
 * 货架宿主直接查汇总表（O(1)）；统一整库宿主（{@link StorageHost}）读自身查询接口；
 * 其他库存退回通用视图逐槽统计。
 * 计费与 Core 的 {@code mi:inventory_count} 同口径：按占用/视图库位数走
 * {@link PlcApi#inventoryCost(long)}，预算不足返回 PENDING。</p>
 *
 * <p>输出键：{@code found / count / available / slots}（宿主另含 {@code total / kinds}）。</p>
 */
public final class LocCountCommand implements PlcCommand {
    public static final ResourceLocation ID = MiStorageIds.id("loc_count");

    private static final PlcCall SCHEMA = PlcCall.of(8, PlcCall.Effect.READ,
            Map.of("ITEM", PlcCall.Type.ITEM),
            Map.of("X", PlcCall.Type.NUMBER, "Y", PlcCall.Type.NUMBER, "Z", PlcCall.Type.NUMBER,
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
            RackHost host = LocSupport.hostAt(level, pos);

            if (host != null) {
                RackStorage rack = host.storage();
                int occupied = rack.index().occupied();
                if (!ctx.spend(PlcApi.inventoryCost(occupied))) {
                    return Status.PENDING;
                }
                long count = rack.summary().count(item);
                result.putInt("found", 1);
                result.putLong("count", count);
                result.putLong("available", LocSupport.available(level, pos, item, count));
                result.putInt("slots", occupied);
                result.putLong("total", rack.totalCount());
                result.putInt("kinds", rack.summary().itemKinds());
                return Status.DONE;
            }

            StorageHost storage = LocSupport.storageHostAt(level, pos);
            if (storage != null) {
                int occupied = storage.occupied();
                if (!ctx.spend(PlcApi.inventoryCost(occupied))) {
                    return Status.PENDING;
                }
                long count = storage.countItem(item);
                result.putInt("found", 1);
                result.putLong("count", count);
                result.putLong("available", LocSupport.available(level, pos, item, count));
                result.putInt("slots", occupied);
                result.putLong("total", storage.totalCount());
                result.putInt("kinds", storage.kinds());
                return Status.DONE;
            }

            InventoryView view = LocSupport.viewAt(level, pos);
            int slots = view == null ? 0 : view.slots();
            if (!ctx.spend(PlcApi.inventoryCost(slots))) {
                return Status.PENDING;
            }
            long count = 0L;
            int occupied = 0;
            for (int i = 0; i < slots; i++) {
                ItemStack stack = view.get(i);
                if (stack.isEmpty()) {
                    continue;
                }
                occupied++;
                if (stack.is(item)) {
                    count += stack.getCount();
                }
            }
            result.putInt("found", view == null ? 0 : 1);
            result.putLong("count", count);
            result.putLong("available", LocSupport.available(level, pos, item, count));
            result.putInt("slots", occupied);
            return Status.DONE;
        } catch (RuntimeException e) {
            result.putString("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            return Status.FAILED;
        }
    }
}
