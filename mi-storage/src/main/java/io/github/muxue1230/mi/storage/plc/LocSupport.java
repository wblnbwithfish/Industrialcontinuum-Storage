package io.github.muxue1230.mi.storage.plc;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.control.DataLabeled;
import io.github.muxue1230.mi.api.inventory.InventoryApi;
import io.github.muxue1230.mi.api.inventory.InventoryView;
import io.github.muxue1230.mi.api.plc.PlcContext;
import io.github.muxue1230.mi.storage.data.WarehouseDirectory;
import io.github.muxue1230.mi.storage.port.RackHost;
import io.github.muxue1230.mi.storage.port.StorageHost;
import io.github.muxue1230.mi.storage.port.StorageInventoryProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

/**
 * {@code mi_storage:loc_*} 指令族的公共解析逻辑：
 * 参数读取（大小写不敏感）、目标仓库解析（坐标 / 标签 / PLC 自身坐标）、
 * 真实宿主查找与通用库存视图兜底。
 */
final class LocSupport {
    private LocSupport() {}

    // ---------------- 参数（大小写不敏感） ----------------

    private static Tag find(CompoundTag args, String key) {
        if (args == null || key == null) {
            return null;
        }
        if (args.contains(key)) {
            return args.get(key);
        }
        for (String candidate : args.getAllKeys()) {
            if (candidate.equalsIgnoreCase(key)) {
                return args.get(candidate);
            }
        }
        return null;
    }

    static boolean has(CompoundTag args, String key) {
        return find(args, key) != null;
    }

    static String string(CompoundTag args, String key) {
        Tag tag = find(args, key);
        if (tag instanceof StringTag text) {
            return text.getAsString();
        }
        if (tag instanceof NumericTag number) {
            return String.valueOf(number.getAsInt());
        }
        return "";
    }

    static int integer(CompoundTag args, String key, int fallback) {
        Tag tag = find(args, key);
        return tag instanceof NumericTag number ? number.getAsInt() : fallback;
    }

    static double number(CompoundTag args, String key, double fallback) {
        Tag tag = find(args, key);
        return tag instanceof NumericTag number ? number.getAsDouble() : fallback;
    }

    // ---------------- 目标仓库 ----------------

    /**
     * 解析目标坐标：
     * <ul>
     *   <li>给出 {@code x/y/z} 或打包坐标 {@code pos} → 直接用该坐标；</li>
     *   <li>给出 {@code label} → 在 {@link WarehouseDirectory} 里按标签找已加载的仓库宿主或容器（如工业箱）；</li>
     *   <li>都没有 → 用 PLC 自身坐标（{@code ctx.plcPos()}）。</li>
     * </ul>
     *
     * @throws IllegalArgumentException 标签找不到已加载的仓库宿主，或坐标缺失
     */
    static BlockPos target(PlcContext ctx, CompoundTag args) {
        if (has(args, "x") && has(args, "y") && has(args, "z")) {
            return new BlockPos(integer(args, "x", 0), integer(args, "y", 0), integer(args, "z", 0));
        }
        if (has(args, "pos")) {
            return BlockPos.of((long) number(args, "pos", 0));
        }
        String label = string(args, "label");
        if (!label.isEmpty()) {
            ServerLevel level = ctx.level();
            if (level == null) {
                throw new IllegalArgumentException("按标签解析目标需要服务端世界");
            }
            WarehouseDirectory directory = WarehouseDirectory.get(level);
            List<WarehouseDirectory.Entry> matches = directory.findAllByLabel(label);
            for (WarehouseDirectory.Entry entry : matches) {
                if (isStorageAt(level, entry.pos())) {
                    return entry.pos();
                }
            }
            throw new IllegalArgumentException("找不到标签对应的仓库: " + label);
        }
        BlockPos pos = ctx.plcPos();
        if (pos == null) {
            throw new IllegalArgumentException("缺少目标坐标");
        }
        return pos;
    }

    /** 坐标处的仓储宿主；支持直接 {@link RackHost} 与 Core 多方块货架成员/控制器查询。 */
    static RackHost hostAt(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof RackHost host) {
            return host;
        }
        return io.github.muxue1230.mi.storage.port.MultiblockRackLookup.hostAt(level, pos);
    }

    /** 坐标处的统一整库宿主；支持直接 {@link StorageHost} 与 Core 多方块货架成员/控制器查询。 */
    static StorageHost storageHostAt(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof StorageHost host) {
            return host;
        }
        return io.github.muxue1230.mi.storage.port.MultiblockRackLookup.hostAt(level, pos);
    }

    /** 坐标处是否是可被 LOC_* 访问的存储：整库宿主（含货架）/ 原版容器（如工业箱）。 */
    private static boolean isStorageAt(ServerLevel level, BlockPos pos) {
        if (storageHostAt(level, pos) != null) {
            return true;
        }
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return false;
        }
        return level.getBlockEntity(pos) instanceof net.minecraft.world.Container;
    }

    /** 坐标处方块实体的标签（实现 {@link DataLabeled} 才有）。 */
    static String labelAt(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return "";
        }
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof DataLabeled labeled && labeled.label() != null ? labeled.label() : "";
    }

    /**
     * 写侧句柄：整库宿主（{@link StorageHost}，含继承它的 {@link RackHost}）走
     * {@link StorageInventoryProvider}（整库读写，事件由宿主自身推送），
     * 其余方块实体若实现原版 {@link net.minecraft.world.Container} 则用容器适配并包一层
     * {@code EventFiringHandle}；找不到可写目标返回 null。
     */
    static io.github.muxue1230.mi.api.inventory.InventoryHandle handleAt(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        if (storageHostAt(level, pos) != null) {
            return StorageInventoryProvider.INSTANCE.handle(level, pos, null);
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof net.minecraft.world.Container container) {
            return new io.github.muxue1230.mi.storage.port.EventFiringHandle(
                    level, pos, new io.github.muxue1230.mi.storage.port.ContainerInventoryHandle(container));
        }
        return null;
    }

    /** 通用库存视图：整库宿主优先走整库快照，其余交给 Core 的 {@code InventoryApi}。 */
    static InventoryView viewAt(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) {
            return null;
        }
        if (storageHostAt(level, pos) != null) {
            return StorageInventoryProvider.INSTANCE.view(level, pos, null);
        }
        try {
            InventoryApi api = MiApi.inventory();
            return api == null ? null : api.view(level, pos, null);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** 扣掉预留后的可用量；Core 不可用或调用失败时退回给定值。 */
    static long available(ServerLevel level, BlockPos pos, Item item, long fallback) {
        try {
            InventoryApi api = MiApi.inventory();
            if (api == null || level == null || pos == null) {
                return fallback;
            }
            return api.available(level, pos, new ItemStack(item));
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    // ---------------- 物品 ----------------

    /** 解析物品 id（如 {@code minecraft:iron_ingot}）；缺失或未知抛 {@link IllegalArgumentException}。 */
    static Item item(CompoundTag args, String key) {
        String id = string(args, key);
        if (id.isEmpty()) {
            throw new IllegalArgumentException("缺少参数 " + key.toUpperCase());
        }
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) {
            throw new IllegalArgumentException("未知物品: " + id);
        }
        return BuiltInRegistries.ITEM.get(rl);
    }
}
