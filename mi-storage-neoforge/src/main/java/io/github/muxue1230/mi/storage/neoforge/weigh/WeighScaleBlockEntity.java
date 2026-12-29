package io.github.muxue1230.mi.storage.neoforge.weigh;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.logic.PalletPacking;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * 称重台方块实体（S1-3）：单元可停留其上，读它的填充度。
 *
 * <p><b>红石模拟输出</b> = 整托填充比例映射到 0–15：
 * {@code max(1, round(15 * count / 该托物品满载容量))}，满载容量按托盘 16 堆 / 物料笼 27 堆 ×
 * 物品单堆上限换算（托盘普通物品 1024、末影珍珠 256；物料笼普通物品 1728），
 * 空台为 0（与比较器「有货至少 1」一致）。</p>
 *
 * <p><b>数据点</b>（{@link DataPointProvider}，供 S2b 的 PLC 读）：
 * {@code count} = 托盘内物品个数；{@code weight} = 质量代理，目前取 count。
 * 空台两个点都是 0。</p>
 */
public class WeighScaleBlockEntity extends BlockEntity implements ItemEndpoint, DataPointProvider, ControlPoint {
    /** 一托的容量（16 堆 × 64）。 */
    public static final int PALLET_CAPACITY = 16 * 64;

    private static final String TAG_UNIT = "unit";
    private static final String TAG_LABEL = "label";

    @Nullable
    private ItemStack unit;
    private String label = "";
    /** 内容是否已处理，避免 playerWillDestroy 与 onRemove 双掉（或创造模式误掉）。 */
    private boolean contentsDropped;

    public WeighScaleBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.WEIGH_SCALE.get(), pos, state);
    }

    @Nullable
    public ItemStack unit() {
        return unit == null ? null : unit.copy();
    }

    public boolean isEmpty() {
        return unit == null;
    }

    /** 台上整托的物品个数；空台或登记簿缺失为 0。 */
    public int loadCount() {
        if (unit == null) {
            return 0;
        }
        if (!(getLevel() instanceof ServerLevel level)) {
            return 0;
        }
        UUID id = PalletItem.palletId(unit);
        if (id == null) {
            return 0;
        }
        PalletRecord record = PalletRegistry.get(level).get(id);
        return record == null ? 0 : record.count();
    }

    /** 红石模拟输出 0–15。 */
    public int redstoneStrength() {
        int count = loadCount();
        if (count <= 0) {
            return 0;
        }
        int scaled = (int) Math.round(15.0D * count / palletCapacity());
        return Math.max(1, Math.min(15, scaled));
    }

    /** 当前台面整托的满载件数：托盘 16 堆 / 物料笼 27 堆 × 物品单堆上限。 */
    private int palletCapacity() {
        if (unit != null && getLevel() instanceof ServerLevel level) {
            UUID id = PalletItem.palletId(unit);
            PalletRecord record = id == null ? null : PalletRegistry.get(level).get(id);
            if (record != null) {
                int stacks = unit.getItem() instanceof PalletItem palletItem
                        ? palletItem.capacityStacks()
                        : PalletPacking.PALLET_STACKS;
                return stacks * Math.max(1, new ItemStack(record.item()).getMaxStackSize());
            }
        }
        return PALLET_CAPACITY;
    }

    // ---------------- DataPointProvider ----------------

    /** PLC/基础控制器读键：COUNT / WEIGHT（托盘件数）、REDSTONE（0–15）、LOADED / OCCUPIED（0/1）。 */
    @Override
    public double readControl(String key) {
        String name = key == null ? "" : key.toUpperCase(java.util.Locale.ROOT);
        return switch (name) {
            case "COUNT", "WEIGHT" -> loadCount();
            case "REDSTONE" -> redstoneStrength();
            case "LOADED", "OCCUPIED" -> isEmpty() ? 0.0 : 1.0;
            default -> 0.0;
        };
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        int count = loadCount();
        sink.put("count", (long) count);
        sink.put("weight", (long) count);
        sink.put("redstone", redstoneStrength());
        sink.put("loaded", !isEmpty());
    }

    // ---------------- ItemEndpoint ----------------

    /** 只收整单元。 */
    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || PalletItem.palletId(stack) == null) {
            return stack;
        }
        if (unit != null) {
            return stack;
        }
        if (!simulate) {
            unit = stack.copyWithCount(1);
            setChanged();
        }
        ItemStack leftover = stack.copy();
        leftover.shrink(1);
        return leftover;
    }

    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        if (unit == null || maxCount <= 0 || !filter.test(unit)) {
            return ItemStack.EMPTY;
        }
        ItemStack out = unit.copy();
        if (!simulate) {
            unit = null;
            setChanged();
        }
        return out;
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        return unit != null && filter.test(unit) ? 1 : 0;
    }

    // ---------------- 拆除掉落 ----------------

    /** 标记内容已处理（创造模式破坏不掉内容时调用，避免 onRemove 兜底再掉）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    /** 拆除时把台上的整托掉落（分 tick 队列），保证单元守恒。 */
    public void dropContents(Level level, BlockPos pos) {
        if (contentsDropped) {
            return;
        }
        contentsDropped = true;
        if (unit == null) {
            return;
        }
        QueuedDrops.drop(level, pos, unit);
        unit = null;
        setChanged();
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

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (unit != null) {
            tag.put(TAG_UNIT, unit.save(registries));
        }
        tag.putString(TAG_LABEL, label);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        unit = tag.contains(TAG_UNIT) ? ItemStack.parseOptional(registries, tag.getCompound(TAG_UNIT)) : null;
        if (unit != null && unit.isEmpty()) {
            unit = null;
        }
        label = tag.getString(TAG_LABEL);
    }
}
