package io.github.muxue1230.mi.storage.plc;

import io.github.muxue1230.mi.api.plc.PlcApi;
import io.github.muxue1230.mi.api.plc.PlcCall;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.plc.PlcContext;
import io.github.muxue1230.mi.api.inventory.InventoryView;
import io.github.muxue1230.mi.storage.MiStorageIds;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.port.RackHost;
import io.github.muxue1230.mi.storage.port.StorageHost;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 库位汇总查询（mi_storage:loc_summary）。
 *
 * <p>读取目标仓库的汇总表口径：库位占用/空闲、物品总量与种类数。
 * 货架宿主直接读 {@link RackStorage}（汇总表 O(1)）；统一整库宿主（{@link StorageHost}）
 * 读自身查询接口；其他库存退回通用视图逐槽统计。
 * 输出键：{@code found / slots / occupied / free / total / kinds / label}。</p>
 */
public final class LocSummaryCommand implements PlcCommand {
    public static final ResourceLocation ID = MiStorageIds.id("loc_summary");

    private static final PlcCall SCHEMA = PlcCall.of(8, PlcCall.Effect.READ,
            Map.of(),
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
            RackHost host = LocSupport.hostAt(level, pos);

            if (host != null) {
                if (!ctx.spend(1)) {
                    return Status.PENDING;
                }
                RackStorage rack = host.storage();
                result.putInt("found", 1);
                result.putInt("slots", rack.slots());
                result.putInt("occupied", rack.index().occupied());
                result.putInt("free", rack.index().free());
                result.putLong("total", rack.totalCount());
                result.putInt("kinds", rack.summary().itemKinds());
                result.putString("label", LocSupport.labelAt(level, pos));
                return Status.DONE;
            }

            StorageHost storage = LocSupport.storageHostAt(level, pos);
            if (storage != null) {
                if (!ctx.spend(1)) {
                    return Status.PENDING;
                }
                result.putInt("found", 1);
                result.putInt("slots", storage.slots());
                result.putInt("occupied", storage.occupied());
                result.putInt("free", storage.free());
                result.putLong("total", storage.totalCount());
                result.putInt("kinds", storage.kinds());
                result.putString("label", LocSupport.labelAt(level, pos));
                return Status.DONE;
            }

            InventoryView view = LocSupport.viewAt(level, pos);
            int slots = view == null ? 0 : view.slots();
            // 原版容器（工业箱等）可拿到真实容量，用于正确给出 slots / free
            BlockEntity be = level != null && level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
            int capacity = be instanceof Container container ? Math.max(slots, container.getContainerSize()) : slots;
            if (!ctx.spend(PlcApi.inventoryCost(capacity))) {
                return Status.PENDING;
            }
            long total = 0L;
            int occupied = 0;
            Set<Item> kinds = new HashSet<>();
            for (int i = 0; i < slots; i++) {
                ItemStack stack = view.get(i);
                if (stack.isEmpty()) {
                    continue;
                }
                occupied++;
                total += stack.getCount();
                kinds.add(stack.getItem());
            }
            result.putInt("found", view == null ? 0 : 1);
            result.putInt("slots", capacity);
            result.putInt("occupied", occupied);
            result.putInt("free", Math.max(0, capacity - occupied));
            result.putLong("total", total);
            result.putInt("kinds", kinds.size());
            result.putString("label", LocSupport.labelAt(level, pos));
            return Status.DONE;
        } catch (RuntimeException e) {
            result.putString("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            return Status.FAILED;
        }
    }
}
