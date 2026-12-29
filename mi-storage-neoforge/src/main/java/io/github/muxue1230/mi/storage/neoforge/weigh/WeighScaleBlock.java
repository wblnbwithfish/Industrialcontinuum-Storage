package io.github.muxue1230.mi.storage.neoforge.weigh;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.neoforge.ManualIO;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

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

    /** 人工取放：手持整托（带 pallet_id）右键放上称重台；空手右键取回。 */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return ManualIO.insertHeld(level, player, hand,
                level.getBlockEntity(pos) instanceof WeighScaleBlockEntity scale ? scale : null);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        return ManualIO.extractToPlayer(level, player,
                level.getBlockEntity(pos) instanceof WeighScaleBlockEntity scale ? scale : null, 1);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()
                && level.getBlockEntity(pos) instanceof WeighScaleBlockEntity scale) {
            scale.markContentsDropped();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof WeighScaleBlockEntity scale) {
            scale.dropContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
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
