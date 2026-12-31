package io.github.muxue1230.mi.storage.neoforge.tank;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.multiblock.DropSink;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;

/**
 * 储罐拆除掉落接收器（mi-api 0.9.0 {@link DropSink}）。
 *
 * <p>液体储罐拆除时在周围可替换已加载位置放置最多 {@link #MAX_SPILL_BLOCKS} 格流体源方块
 * （不足 1000 mB 的余量损失）；气柜拆除时气体直接放散，不在世界放液体方块。</p>
 */
public final class TankDropSink implements DropSink {
    public static final int MAX_SPILL_BLOCKS = 8;
    private static final long MB_PER_SPILL_BLOCK = Units.BUCKET_MB;
    private static final TankDropSink GAS_VENTING = new TankDropSink(null, null, false);

    @Nullable
    private final Level level;
    @Nullable
    private final BlockPos origin;
    private final boolean placeFluidBlocks;

    private TankDropSink(@Nullable Level level, @Nullable BlockPos origin, boolean placeFluidBlocks) {
        this.level = level;
        this.origin = origin;
        this.placeFluidBlocks = placeFluidBlocks;
    }

    /** 液体储罐拆除：在周边放置最多 8 格流体源方块。 */
    public static TankDropSink liquid(Level level, BlockPos origin) {
        return new TankDropSink(level, origin, true);
    }

    /** 气柜拆除：气体直接放散，不向世界放置流体方块。 */
    public static TankDropSink gasVenting() {
        return GAS_VENTING;
    }

    @Override
    public void item(ItemStack stack) {
        if (level != null && origin != null && stack != null && !stack.isEmpty()) {
            QueuedDrops.drop(level, origin, stack);
        }
    }

    @Override
    public void itemQueued(ItemStack stack) {
        item(stack);
    }

    @Override
    public void fluid(Fluid fluid, long amount, int temperature) {
        if (fluid != null && fluid != Fluids.EMPTY && amount > 0) {
            fluid(new TemperedFluid(fluid, amount, temperature));
        }
    }

    @Override
    public void fluid(TemperedFluid portion) {
        if (!placeFluidBlocks || portion == null || portion.isEmpty() || portion.amount() < MB_PER_SPILL_BLOCK) {
            return;
        }
        if (!(level instanceof ServerLevel serverLevel) || origin == null) {
            return;
        }
        FluidState fluidState = portion.fluid().defaultFluidState();
        if (fluidState.isEmpty() || fluidState.createLegacyBlock().isAir()) {
            return;
        }
        int budget = (int) Math.min(MAX_SPILL_BLOCKS, portion.amount() / MB_PER_SPILL_BLOCK);
        int placed = 0;
        for (int dy = 0; dy <= 1 && placed < budget; dy++) {
            for (int dx = -1; dx <= 1 && placed < budget; dx++) {
                for (int dz = -1; dz <= 1 && placed < budget; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockPos spillPos = origin.offset(dx, dy, dz);
                    if (!serverLevel.isInWorldBounds(spillPos) || !serverLevel.isLoaded(spillPos)) {
                        continue;
                    }
                    if (serverLevel.getBlockState(spillPos).canBeReplaced()) {
                        serverLevel.setBlockAndUpdate(spillPos, fluidState.createLegacyBlock());
                        placed++;
                    }
                }
            }
        }
    }
}
