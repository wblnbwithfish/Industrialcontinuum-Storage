package io.github.muxue1230.mi.storage.neoforge.roller;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.neoforge.ManualIO;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * 辊筒输送线（S1-1）：单方块、水平朝向。
 *
 * <p>契约：**只搬运整单元**（带 {@code pallet_id} 的满托/料笼），
 * 拒散件、不拆堆、不做物品实体抛掷。</p>
 */
public class RollerBlock extends BaseEntityBlock {
    public static final MapCodec<RollerBlock> CODEC = simpleCodec(RollerBlock::new);

    public RollerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HorizontalDirectionalBlock.FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,
                context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RollerBlockEntity(pos, state);
    }

    /** 人工取放：手持整托（带 pallet_id）右键放上辊筒；空手右键把辊筒上的整托取回。 */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return ManualIO.insertHeld(level, player, hand,
                level.getBlockEntity(pos) instanceof RollerBlockEntity roller ? roller : null);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        return ManualIO.extractToPlayer(level, player,
                level.getBlockEntity(pos) instanceof RollerBlockEntity roller ? roller : null, 1);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()
                && level.getBlockEntity(pos) instanceof RollerBlockEntity roller) {
            roller.markContentsDropped();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof RollerBlockEntity roller) {
            roller.dropContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return createTickerHelper(type, MiStorageBlockEntities.ROLLER.get(),
                    (lvl, pos, st, roller) -> roller.clientTick());
        }
        return createTickerHelper(type, MiStorageBlockEntities.ROLLER.get(),
                (lvl, pos, st, roller) -> roller.serverTick());
    }
}
