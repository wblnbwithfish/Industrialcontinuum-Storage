package io.github.muxue1230.mi.storage.neoforge.yard;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.data.WarehouseDirectory;
import io.github.muxue1230.mi.storage.neoforge.ManualIO;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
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
 * 散料堆场标桩（S1 散料）：两根同高标桩（对角）圈出一块水平矩形堆场。
 *
 * <p>每格 1 m³ = 4 堆；未配对的单桩按 1×1 格计。放置时自动就近配对；
 * 破坏任一根标桩时堆场内散料全部掉落、另一根解除配对。</p>
 */
public class YardStakeBlock extends BaseEntityBlock {
    public static final MapCodec<YardStakeBlock> CODEC = simpleCodec(YardStakeBlock::new);

    public YardStakeBlock(Properties properties) {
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
        return new YardStakeBlockEntity(pos, state);
    }

    /** 人工取放：手持散料右键往堆场倒料；空手右键铲出一组（受潮结块时铲不出）。 */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return ManualIO.insertHeld(level, player, hand,
                level.getBlockEntity(pos) instanceof YardStakeBlockEntity stake ? stake : null);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        return ManualIO.extractToPlayer(level, player,
                level.getBlockEntity(pos) instanceof YardStakeBlockEntity stake ? stake : null, 64);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide && !state.is(oldState.getBlock())
                && level.getBlockEntity(pos) instanceof YardStakeBlockEntity stake) {
            stake.tryPair(level, pos);
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()
                && level.getBlockEntity(pos) instanceof YardStakeBlockEntity stake) {
            stake.markContentsDropped();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof YardStakeBlockEntity stake) {
                stake.onBroken(level, pos);
            }
            if (level instanceof ServerLevel serverLevel) {
                WarehouseDirectory.get(serverLevel).unregister(pos);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
