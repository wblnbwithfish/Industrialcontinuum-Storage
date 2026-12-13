package io.github.wblnn.mistorage.neoforge.rack;

import io.github.muxue1230.mi.api.control.DataLabeled;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.wblnn.mistorage.data.PalletRecord;
import io.github.wblnn.mistorage.data.PalletRegistry;
import io.github.wblnn.mistorage.data.RackStorage;
import io.github.wblnn.mistorage.neoforge.MiStorageBlocks;
import io.github.wblnn.mistorage.neoforge.pallet.PalletItem;
import io.github.wblnn.mistorage.port.RackHost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * 货架控制器方块实体 —— <b>interim 宿主</b>。
 *
 * <p><b>interim：</b>容量写死 128 库位（16 段 × 8），与多方块成型无关。
 * 终态是 C1 的多方块薄替换：容量由结构段数决定，掉落改走 {@code DropSink.itemQueued}
 * 分 tick 生成。本轮的偏差都在下面单列，换 C1 时逐条消掉。</p>
 *
 * <p>它持有一个 {@link RackStorage}，是整库状态在 neoforge 侧的宿主；
 * 通过 {@link RackHost} 被 {@code StorageInventoryProvider} 识别，
 * 通过 {@link DataPointProvider} 把库存暴露到 Core 的数据网络。</p>
 */
public class RackControllerBlockEntity extends BlockEntity
        implements DataLabeled, DataPointProvider, RackHost {

    /** interim 段数（pending-C1：改由结构 segmentCount 决定）。 */
    public static final int INTERIM_SEGMENTS = 16;
    /** 每段库位数，与 {@code pallet_rack.json} 的 slots_per_segment 一致。 */
    public static final int INTERIM_SLOTS_PER_SEGMENT = 8;
    /** interim 容量 128（pending-C1）。 */
    public static final int INTERIM_SLOTS = INTERIM_SEGMENTS * INTERIM_SLOTS_PER_SEGMENT;

    private static final String TAG_RACK = "Rack";
    private static final String TAG_LABEL = "Label";

    private RackStorage storage;
    /** load 可能发生在挂上 level 之前，先存着等首次访问再解析登记簿。 */
    private CompoundTag pendingRack;
    private String label = "";
    /** 内容是否已掉落，避免 playerWillDestroy 与 onRemove 双掉。 */
    private boolean contentsDropped;

    public RackControllerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public RackStorage storage() {
        if (storage == null) {
            RackStorage.PalletStore store = getLevel() instanceof ServerLevel serverLevel
                    ? PalletRegistry.get(serverLevel)
                    : null;
            if (store == null) {
                throw new IllegalStateException(
                        "货架控制器尚未挂到服务端世界，取不到托盘登记簿: " + worldPosition);
            }
            int slots = pendingRack != null && pendingRack.contains("size")
                    ? pendingRack.getInt("size")
                    : INTERIM_SLOTS;
            storage = new RackStorage(Math.max(1, slots), store);
            if (pendingRack != null) {
                storage.load(pendingRack);
                pendingRack = null;
            }
        }
        return storage;
    }

    /**
     * 按存档 tag 重建库位状态，不碰世界。
     *
     * <p>给「新实例还原」验收用：宿主被拆掉/换 loader 之后，
     * 只凭 {@code Rack} 子 tag + 登记簿就能把三表恢复出来。</p>
     */
    public static RackStorage storageFromTag(CompoundTag rackTag, RackStorage.PalletStore store) {
        if (rackTag == null) {
            throw new IllegalArgumentException("rackTag 不能为 null");
        }
        int slots = rackTag.contains("size") ? rackTag.getInt("size") : INTERIM_SLOTS;
        RackStorage restored = new RackStorage(Math.max(1, slots), store);
        restored.load(rackTag);
        return restored;
    }

    // ---------------- 掉落（沿用 crate 模式） ----------------

    /**
     * 掉落全部托盘并打标记；返回是否真的掉过东西。
     *
     * <p><b>interim 偏差：</b>这里直接 {@link Block#popResource}，没有走
     * {@code DropSink.itemQueued} 的分 tick 排队 —— 128 托是 interim 上限，
     * 一次性喷出仍在可接受范围。C1 接上真实多方块拆除后换成排队掉落。</p>
     */
    public boolean dropContents(Level level, BlockPos pos) {
        if (contentsDropped) {
            return false;
        }
        contentsDropped = true;
        List<PalletRecord> records = storage().drain();
        boolean any = false;
        for (PalletRecord record : records) {
            ItemStack stack = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), record.id());
            Block.popResource(level, pos, stack);
            any = true;
        }
        setChanged();
        return any;
    }

    // ---------------- DataLabeled ----------------

    @Override
    public String label() {
        return label;
    }

    @Override
    public void setLabel(String value) {
        this.label = value == null ? "" : value;
        setChanged();
    }

    // ---------------- DataPointProvider ----------------

    @Override
    public void writeDataPoints(DataPointSink sink) {
        RackStorage rack = storage();
        sink.put("occupied", (long) rack.index().occupied());
        sink.put("free", (long) rack.index().free());
        sink.put("slots", (long) rack.slots());
        sink.put("total", rack.totalCount());
        sink.put("kinds", (long) rack.summary().itemKinds());
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (storage != null) {
            tag.put(TAG_RACK, storage.save());
        } else if (pendingRack != null) {
            tag.put(TAG_RACK, pendingRack.copy());
        }
        tag.putString(TAG_LABEL, label);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        label = tag.getString(TAG_LABEL);
        if (tag.contains(TAG_RACK)) {
            pendingRack = tag.getCompound(TAG_RACK).copy();
            storage = null;
        }
    }
}
