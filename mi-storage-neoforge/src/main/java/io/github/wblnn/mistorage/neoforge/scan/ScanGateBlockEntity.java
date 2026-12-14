package io.github.wblnn.mistorage.neoforge.scan;

import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.wblnn.mistorage.data.PalletRecord;
import io.github.wblnn.mistorage.data.PalletRegistry;
import io.github.wblnn.mistorage.neoforge.MiStorageBlockEntities;
import io.github.wblnn.mistorage.neoforge.pallet.PalletItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * 扫描门方块实体（S1-3b）：单元可停留其上，读标签/物品出数据点，命中过滤发红石脉冲。
 *
 * <p>过滤规则与分拣器同格式：{@code label:<子串>} / {@code item:<namespace:id>} / 空 = 不过滤。</p>
 *
 * <p><b>红石脉冲是边沿触发的</b>：只有**新到达**的单元命中过滤时才拉高，持续
 * {@link #PULSE_TICKS} tick 后回落。这样单元停在门上不会一直亮（否则就不会是「脉冲」）。</p>
 *
 * <p>数据点：{@code label}（托盘标签）、{@code item}（物品 id 字符串）。空台都为空串。</p>
 */
public class ScanGateBlockEntity extends BlockEntity implements ItemEndpoint, DataPointProvider {
    public static final int PULSE_TICKS = 4;

    private static final String TAG_UNIT = "unit";
    private static final String TAG_FILTER = "filter";
    private static final String TAG_PULSE = "pulse";

    @Nullable
    private ItemStack unit;
    private String filter = "";
    private int pulseTicks;

    public ScanGateBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.SCAN_GATE.get(), pos, state);
    }

    @Nullable
    public ItemStack unit() {
        return unit == null ? null : unit.copy();
    }

    public boolean isEmpty() {
        return unit == null;
    }

    public String filter() {
        return filter;
    }

    /** 规则格式与分拣器一致；空串表示不过滤。 */
    public void setFilter(String value) {
        this.filter = value == null ? "" : value;
        setChanged();
    }

    // ---------------- 读数 ----------------

    @Nullable
    public PalletRecord record() {
        if (unit == null || !(getLevel() instanceof ServerLevel level)) {
            return null;
        }
        UUID id = PalletItem.palletId(unit);
        return id == null ? null : PalletRegistry.get(level).get(id);
    }

    /** 规则匹配（label 子串 / item id）。空规则视为不过滤 → 视为不命中（脉冲只在有规则时发）。 */
    public boolean matchesFilter(@Nullable PalletRecord record) {
        if (filter.isEmpty() || record == null) {
            return false;
        }
        if (filter.startsWith("label:")) {
            return record.label() != null && record.label().contains(filter.substring("label:".length()));
        }
        if (filter.startsWith("item:")) {
            return BuiltInRegistries.ITEM.getKey(record.item()).toString()
                    .equals(filter.substring("item:".length()));
        }
        return false;
    }

    /** 红石输出：脉冲期间 15，否则 0。 */
    public int redstoneStrength() {
        return pulseTicks > 0 ? 15 : 0;
    }

    public int pulseTicks() {
        return pulseTicks;
    }

    // ---------------- DataPointProvider ----------------

    @Override
    public void writeDataPoints(DataPointSink sink) {
        PalletRecord record = record();
        sink.put("label", record == null || record.label() == null ? "" : record.label());
        sink.put("item", record == null ? ""
                : BuiltInRegistries.ITEM.getKey(record.item()).toString());
    }

    // ---------------- ItemEndpoint ----------------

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
            // 边沿触发：新到达且命中才拉高脉冲
            if (matchesFilter(record())) {
                pulseTicks = PULSE_TICKS;
            }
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

    // ---------------- tick ----------------

    public void serverTick() {
        if (pulseTicks > 0) {
            pulseTicks--;
            setChanged();
        }
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (unit != null) {
            tag.put(TAG_UNIT, unit.save(registries));
        }
        tag.putString(TAG_FILTER, filter);
        tag.putInt(TAG_PULSE, pulseTicks);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        unit = tag.contains(TAG_UNIT) ? ItemStack.parseOptional(registries, tag.getCompound(TAG_UNIT)) : null;
        if (unit != null && unit.isEmpty()) {
            unit = null;
        }
        filter = tag.getString(TAG_FILTER);
        pulseTicks = tag.getInt(TAG_PULSE);
    }
}
