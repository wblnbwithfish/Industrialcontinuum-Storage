package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.multiblock.DropSink;
import io.github.muxue1230.mi.api.multiblock.StructureContext;
import io.github.muxue1230.mi.api.multiblock.StructureLogic;
import io.github.muxue1230.mi.storage.MiStorage;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.data.RackStorage;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 托盘货架逻辑（{@code mi_storage:rack}）。
 *
 * <p>本类是**纯委托层**：库位索引、汇总表、托盘登记簿三者的一致性全部由
 * {@link RackStorage} 负责，这里不再自己持 {@code List<ItemStack>}。
 * 库位索引挂在控制器上，不为每库位建方块实体。</p>
 *
 * <p>一托一物、托容量 16 堆（{@code 16 * 64 = 1024} 个），因此「一个库位 = 一托」
 * 而不是「一个库位 = 一堆」。</p>
 */
public final class RackLogic implements StructureLogic {
    public static final int DEFAULT_SLOTS_PER_SEGMENT = 8;

    private static final String TAG_RACK = "Rack";
    private static final String TAG_SLOTS_PER_SEGMENT = "SlotsPerSegment";

    private final int slotsPerSegment;
    private final PalletMaterializer materializer;
    /** 单测注入用；线上为 null，成型时从维度登记簿取 {@link PalletRegistry}。 */
    private final RackStorage.PalletStore injectedStore;

    private RackStorage storage;
    /** load() 可能早于 onFormed()，此时还没有世界拿登记簿，先存着。 */
    private CompoundTag pendingRack;

    /** 线上路径：登记簿随成型时的世界解析。 */
    public RackLogic(CompoundTag parameters) {
        this(parameters, MiStorage.palletMaterializer(), null);
    }

    /**
     * @param materializer  托盘物化器；null 表示退化成普通物品堆（仅单测）
     * @param injectedStore 内存版登记簿；null 表示用世界的 {@link PalletRegistry}
     */
    public RackLogic(CompoundTag parameters, PalletMaterializer materializer, RackStorage.PalletStore injectedStore) {
        this.slotsPerSegment = parameters != null && parameters.contains("slots_per_segment")
                ? Math.max(1, parameters.getInt("slots_per_segment"))
                : DEFAULT_SLOTS_PER_SEGMENT;
        this.materializer = materializer;
        this.injectedStore = injectedStore;
    }

    public int capacity(int segments) {
        return Math.max(0, segments) * slotsPerSegment;
    }

    /** 已建立的库位状态；未成型时为 null。 */
    public RackStorage storage() {
        return storage;
    }

    private RackStorage storageOrCreate(StructureContext ctx) {
        if (storage != null) {
            return storage;
        }
        RackStorage.PalletStore store = injectedStore;
        if (store == null && ctx != null && ctx.level() != null) {
            store = PalletRegistry.get(ctx.level());
        }
        if (store == null) {
            throw new IllegalStateException(
                    "RackLogic 拿不到托盘登记簿：既没有注入的 store，上下文里也没有服务端世界");
        }
        int slots;
        if (pendingRack != null && pendingRack.contains("size")) {
            // 存档里的库位数是权威的：结构段数变了也不能丢库位内容
            slots = pendingRack.getInt("size");
        } else {
            slots = capacity(ctx == null ? 0 : ctx.segmentCount());
        }
        storage = new RackStorage(Math.max(1, slots), store);
        if (pendingRack != null) {
            storage.load(pendingRack);
            pendingRack = null;
        }
        return storage;
    }

    // ---------------- StructureLogic ----------------

    @Override
    public void onFormed(StructureContext ctx) {
        storageOrCreate(ctx);
        ctx.setActive(true);
        ctx.idle();
        ctx.markDirty();
    }

    @Override
    public void onResumed(StructureContext ctx) {
        storageOrCreate(ctx);
        ctx.idle();
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        if (sink == null) {
            return;
        }
        if (storage == null) {
            sink.put("occupied", 0L);
            sink.put("free", 0L);
            sink.put("slots", 0L);
            sink.put("total", 0L);
            sink.put("kinds", 0L);
            return;
        }
        sink.put("occupied", (long) storage.index().occupied());
        sink.put("free", (long) storage.index().free());
        sink.put("slots", (long) storage.slots());
        sink.put("total", storage.totalCount());
        sink.put("kinds", (long) storage.summary().itemKinds());
    }

    @Override
    public void tick(StructureContext ctx, int dt) {
        // 未接 PLC 且无任务：不调度、不做全扫描。
        // 空闲休眠（不 tick）挂在 C1，本轮只保证状态机是 idle。
        ctx.idle();
    }

    @Override
    public void onDismantled(StructureContext ctx, DropSink sink) {
        // 注意：只清库位索引与汇总表，**保留登记簿记录**。
        // 掉下去的托盘物品靠 UUID 组件回登记簿查内容，记录删了内容就丢了。
        if (storage != null) {
            List<PalletRecord> records = storage.drain();
            for (PalletRecord record : records) {
                ItemStack stack = materialize(record);
                if (!stack.isEmpty()) {
                    sink.itemQueued(stack);
                }
            }
        }
        ctx.setActive(false);
    }

    private ItemStack materialize(PalletRecord record) {
        if (materializer != null) {
            ItemStack stack = materializer.filled(record);
            if (stack != null && !stack.isEmpty()) {
                return stack;
            }
        }
        // 逻辑模块没有注入物化器（纯单测）：退回普通物品堆，托盘身份丢失。
        return new ItemStack(record.item(), record.count());
    }

    // ---------------- 存档 ----------------

    @Override
    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt(TAG_SLOTS_PER_SEGMENT, slotsPerSegment);
        if (storage != null) {
            tag.put(TAG_RACK, storage.save());
        } else if (pendingRack != null) {
            tag.put(TAG_RACK, pendingRack.copy());
        }
    }

    @Override
    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag.contains(TAG_RACK)) {
            pendingRack = tag.getCompound(TAG_RACK).copy();
            // 库位数以存档为准，等首次需要时再建
            storage = null;
        }
    }
}
