package io.github.muxue1230.mi.storage.neoforge.silo;

import io.github.muxue1230.mi.storage.bulk.SiloGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 大型筒仓外壳方块（S2a）：围成外径 5–9、高 8–24 的圆柱壳。
 *
 * <p>放置/移除时通知可能以它为外壳的控制器（水平偏移 ±{@code MAX_DIAMETER/2}、
 * 下方 {@code MAX_HEIGHT} 层内）重新校验几何；平时不 tick。</p>
 */
public class SiloShellBlock extends Block {
    public SiloShellBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        notifyControllers(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            notifyControllers(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    private static void notifyControllers(Level level, BlockPos pos) {
        if (level.isClientSide) {
            return;
        }
        int min = SiloGeometry.minOffset(SiloGeometry.MAX_DIAMETER);
        int max = SiloGeometry.maxOffset(SiloGeometry.MAX_DIAMETER);
        for (int dy = 0; dy < SiloGeometry.MAX_HEIGHT; dy++) {
            for (int dx = min; dx <= max; dx++) {
                for (int dz = min; dz <= max; dz++) {
                    BlockPos controllerPos = pos.offset(-dx, -dy, -dz);
                    if (level.isLoaded(controllerPos)
                            && level.getBlockEntity(controllerPos) instanceof BulkSiloBlockEntity silo) {
                        silo.revalidateShape();
                    }
                }
            }
        }
    }
}
