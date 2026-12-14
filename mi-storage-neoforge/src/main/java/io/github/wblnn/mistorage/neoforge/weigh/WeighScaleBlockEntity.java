package io.github.wblnn.mistorage.neoforge.weigh;

import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.wblnn.mistorage.data.PalletRecord;
import io.github.wblnn.mistorage.data.PalletRegistry;
import io.github.wblnn.mistorage.neoforge.MiStorageBlockEntities;
import io.github.wblnn.mistorage.neoforge.pallet.PalletItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * 称重台方块实体（S1-3）：单元可停留其上，读它的填充度。
 *
 * <p><b>红石模拟输出</b> = 整托填充比例映射到 0–15：
 * {@code max(1, round(15 * count / 1024))}，空台为 0（与比较器「有货至少 1」一致）。</p>
 *
 * <p><b>数据点</b>（{@link DataPointProvider}，供 S2b 的 PLC 读）：
 * {@code count} = 托盘内物品个数；{@code weight} = 质量代理，目前取 count。
 * 空台两个点都是 0。</p>
 */
public class WeighScaleBlockEntity extends BlockEntity implements ItemEndpoint, DataPointProvider {
    /** 一托的容量（16 堆 × 64）。 */
    public static final int PALLET_CAPACITY = 16 * 64;

    private static final String TAG_UNIT = "unit";

    @Nullable
    private ItemStack unit;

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
        int scaled = (int) Math.round(15.0D * count / PALLET_CAPACITY);
        return Math.max(1, Math.min(15, scaled));
    }

    // ---------------- DataPointProvider ----------------

    @Override
    public void writeDataPoints(DataPointSink sink) {
        int count = loadCount();
        sink.put("count", (long) count);
        sink.put("weight", (long) count);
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

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (unit != null) {
            tag.put(TAG_UNIT, unit.save(registries));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        unit = tag.contains(TAG_UNIT) ? ItemStack.parseOptional(registries, tag.getCompound(TAG_UNIT)) : null;
        if (unit != null && unit.isEmpty()) {
            unit = null;
        }
    }
}
