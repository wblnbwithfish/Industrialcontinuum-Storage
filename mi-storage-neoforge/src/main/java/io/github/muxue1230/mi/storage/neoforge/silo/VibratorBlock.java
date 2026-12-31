package io.github.muxue1230.mi.storage.neoforge.silo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * 料仓振动器（S1）：通电时疏通四周邻接的料仓（含大型筒仓）结拱。
 *
 * <p>事件驱动、不 tick：放置/红石信号变化（{@code neighborChanged}）时更新
 * {@link #POWERED}，并在通电时对六个邻格的 {@link SiloBlockEntity} /
 * {@link BulkSiloBlockEntity} 调用 {@code vibrate()}。料仓进料瞬间若邻接已有通电振动器也会自行疏通。</p>
 */
public class VibratorBlock extends Block {
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    public VibratorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(POWERED);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level.isClientSide) {
            return;
        }
        updatePowered(level, pos, state);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                   BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (level.isClientSide) {
            return;
        }
        updatePowered(level, pos, state);
    }

    private static void updatePowered(Level level, BlockPos pos, BlockState state) {
        boolean powered = level.hasNeighborSignal(pos);
        if (powered != state.getValue(POWERED)) {
            level.setBlock(pos, state.setValue(POWERED, powered), 3);
        }
        if (powered) {
            vibrateAround(level, pos);
        }
    }

    /** 疏通六个邻格里所有料仓 / 大型筒仓的结拱。 */
    public static void vibrateAround(Level level, BlockPos pos) {
        if (level.isClientSide) {
            return;
        }
        for (Direction dir : Direction.values()) {
            BlockPos neighborPos = pos.relative(dir);
            if (!level.isLoaded(neighborPos)) {
                continue;
            }
            if (level.getBlockEntity(neighborPos) instanceof SiloBlockEntity silo) {
                silo.vibrate();
            } else if (level.getBlockEntity(neighborPos) instanceof BulkSiloBlockEntity tower) {
                tower.vibrate();
            }
        }
    }
}
