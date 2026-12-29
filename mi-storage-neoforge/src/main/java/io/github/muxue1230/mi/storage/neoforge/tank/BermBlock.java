package io.github.muxue1230.mi.storage.neoforge.tank;

import io.github.muxue1230.mi.storage.logic.BermCheck;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 防火堤方块（S2a）：围住常压储罐的矩形堤环。
 *
 * <p>堤方块放置/移除时通知附近（{@link BermCheck#MAX_RADIUS} + 1 格内）的储罐重新校验围护；
 * 平时不 tick。</p>
 */
public class BermBlock extends Block {
    public BermBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        notifyNearbyTanks(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            notifyNearbyTanks(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    private static void notifyNearbyTanks(Level level, BlockPos pos) {
        if (level.isClientSide) {
            return;
        }
        int radius = BermCheck.MAX_RADIUS + 1;
        for (BlockPos candidate : BlockPos.betweenClosed(
                pos.offset(-radius, -1, -radius), pos.offset(radius, 1, radius))) {
            if (level.getBlockEntity(candidate) instanceof AtmTankBlockEntity tank) {
                tank.revalidateBerm();
            }
        }
    }
}
