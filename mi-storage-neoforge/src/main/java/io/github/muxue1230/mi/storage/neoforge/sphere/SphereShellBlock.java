package io.github.muxue1230.mi.storage.neoforge.sphere;

import io.github.muxue1230.mi.storage.logic.SphereGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 球罐外壳方块（S3）：放置/移除时通知附近可能以该格为外壳的球罐控制器重校验几何。
 *
 * <p>扫描范围：以本格为中心、半径 {@code (MAX_DIAMETER-1)/2} 的立方体（覆盖所有可能球心）。</p>
 */
public class SphereShellBlock extends Block {
    private static final int MAX_RADIUS = (SphereGeometry.MAX_DIAMETER - 1) / 2;

    public SphereShellBlock(Properties properties) {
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
        for (int dx = -MAX_RADIUS; dx <= MAX_RADIUS; dx++) {
            for (int dy = -MAX_RADIUS; dy <= MAX_RADIUS; dy++) {
                for (int dz = -MAX_RADIUS; dz <= MAX_RADIUS; dz++) {
                    BlockPos controllerPos = pos.offset(-dx, -dy, -dz);
                    if (level.isLoaded(controllerPos)
                            && level.getBlockEntity(controllerPos) instanceof SphereTankBlockEntity tank) {
                        tank.revalidateShape();
                    }
                }
            }
        }
    }
}
