package io.github.wblnn.mistorage.neoforge.roller;

import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.wblnn.mistorage.neoforge.MiStorageBlockEntities;
import io.github.wblnn.mistorage.neoforge.MiStorageConfig;
import io.github.wblnn.mistorage.neoforge.pallet.PalletItem;
import io.github.wblnn.mistorage.neoforge.port.AccessPortBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * 辊筒方块实体：持 1 个单元槽 + {@code progress}。
 *
 * <p>无缓冲、不拆堆：槽里永远是**一个**带 {@code pallet_id} 的物品。
 * 每 tick {@code progress += roller.blocksPerTick}；到 1 时把单元交给 facing 下一格
 * （空辊筒，或我方存取口）。下一格满就 **hold** —— progress 封顶在 1.0，不丢单元。</p>
 *
 * <p>空槽时会尝试从**后方邻接**（facing 反向）的辊筒/存取口取一个单元。</p>
 *
 * <p>可删除解耦：本设施只依赖 {@link ItemStack} 与两个接口，
 * 其他 S1 设施不引用它，删掉 roller 包 + 2 处注册即可干净移除。</p>
 */
public class RollerBlockEntity extends BlockEntity implements ItemEndpoint {
    private static final String TAG_UNIT = "unit";
    private static final String TAG_PROGRESS = "progress";

    @Nullable
    private ItemStack unit;
    private double progress;

    public RollerBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.ROLLER.get(), pos, state);
    }

    // ---------------- 状态 ----------------

    @Nullable
    public ItemStack unit() {
        return unit == null ? null : unit.copy();
    }

    public boolean isEmpty() {
        return unit == null;
    }

    public double progress() {
        return progress;
    }

    public Direction facing() {
        return getBlockState().getValue(HorizontalDirectionalBlock.FACING);
    }

    // ---------------- ItemEndpoint ----------------

    /** 只收整单元：必须带 pallet_id；槽已满则整份退回。 */
    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || PalletItem.palletId(stack) == null) {
            return stack; // 散件：整份拒绝，留原处
        }
        if (unit != null) {
            return stack; // 槽已占
        }
        if (!simulate) {
            unit = stack.copyWithCount(1);
            progress = 0;
            setChanged();
        }
        ItemStack leftover = stack.copy();
        leftover.shrink(1);
        return leftover;
    }

    /** 只出整单元。 */
    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        if (unit == null || maxCount <= 0 || !filter.test(unit)) {
            return ItemStack.EMPTY;
        }
        ItemStack out = unit.copy();
        if (!simulate) {
            unit = null;
            progress = 0;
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
        if (!(getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (unit == null) {
            tryPullFromBehind(level);
            return;
        }

        double speed = MiStorageConfig.rollerBlocksPerTick();
        progress = Math.min(1.0D, progress + speed);
        if (progress < 1.0D) {
            return;
        }
        if (tryPushForward(level)) {
            unit = null;
            progress = 0.0D;
            setChanged();
        }
        // 推不动就 hold：progress 封顶 1.0，单元留在槽里，不丢
    }

    private boolean tryPushForward(ServerLevel level) {
        BlockPos target = worldPosition.relative(facing());
        BlockEntity be = level.getBlockEntity(target);
        if (be instanceof RollerBlockEntity next) {
            return next.insert(unit.copy(), false).isEmpty();
        }
        if (be instanceof AccessPortBlockEntity port) {
            return port.insert(unit.copy(), false).isEmpty();
        }
        if (be instanceof io.github.wblnn.mistorage.neoforge.sorter.SorterBlockEntity nextSorter) {
            return nextSorter.insert(unit.copy(), false).isEmpty();
        }
        return false;
    }

    private void tryPullFromBehind(ServerLevel level) {
        BlockPos behind = worldPosition.relative(facing().getOpposite());
        BlockEntity be = level.getBlockEntity(behind);
        ItemStack pulled = ItemStack.EMPTY;
        if (be instanceof RollerBlockEntity prev) {
            pulled = prev.extract(stack -> true, 1, false);
        } else if (be instanceof AccessPortBlockEntity port) {
            pulled = port.extract(stack -> PalletItem.palletId(stack) != null, 1, false);
        }
        if (!pulled.isEmpty()) {
            unit = pulled.copyWithCount(1);
            progress = 0.0D;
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
        tag.putDouble(TAG_PROGRESS, progress);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        unit = tag.contains(TAG_UNIT) ? ItemStack.parseOptional(registries, tag.getCompound(TAG_UNIT)) : null;
        if (unit != null && unit.isEmpty()) {
            unit = null;
        }
        progress = tag.getDouble(TAG_PROGRESS);
    }
}
