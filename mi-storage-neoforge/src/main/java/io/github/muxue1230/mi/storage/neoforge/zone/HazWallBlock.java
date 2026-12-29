package io.github.muxue1230.mi.storage.neoforge.zone;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 危险品库围护墙（S3）：围成危险品库封闭空间；增删时通知危险品库控制器重算封闭空间。
 */
public class HazWallBlock extends Block {
    public HazWallBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        HazardStoreBlockEntity.notifyShellChanged(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            HazardStoreBlockEntity.notifyShellChanged(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
