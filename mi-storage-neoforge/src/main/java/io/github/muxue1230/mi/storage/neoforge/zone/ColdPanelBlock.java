package io.github.muxue1230.mi.storage.neoforge.zone;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 冷库围护板（S3）：围成冷库封闭空间；增删时通知冷库控制器重算封闭空间（不逐 tick 扫描）。
 */
public class ColdPanelBlock extends Block {
    public ColdPanelBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        ColdRoomBlockEntity.notifyShellChanged(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            ColdRoomBlockEntity.notifyShellChanged(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
