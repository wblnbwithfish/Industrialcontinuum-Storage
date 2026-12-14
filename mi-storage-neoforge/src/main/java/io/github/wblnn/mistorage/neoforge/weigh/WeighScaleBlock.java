package io.github.wblnn.mistorage.neoforge.weigh;

import com.mojang.serialization.MapCodec;
import io.github.wblnn.mistorage.neoforge.MiStorageBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 称重台（S1-3）：单方块，单元可停留其上；红石输出 = 填充比例映射 0–15。
 */
public class WeighScaleBlock extends BaseEntityBlock {
    public static final MapCodec<WeighScaleBlock> CODEC = simpleCodec(WeighScaleBlock::new);

    public WeighScaleBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WeighScaleBlockEntity(pos, state);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof WeighScaleBlockEntity scale) {
            return scale.redstoneStrength();
        }
        return 0;
    }
}
