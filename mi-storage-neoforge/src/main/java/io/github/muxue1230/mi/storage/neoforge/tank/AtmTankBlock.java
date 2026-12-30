package io.github.muxue1230.mi.storage.neoforge.tank;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 常压立式储罐（S2a）：单方块占位设施，容量/额定压力走配置。
 *
 * <p>放置或邻居变化时触发一次防火堤校验（不每 tick 扫描）；堤方块本身增删也会
 * 通知附近储罐重新校验。流体经 {@code Capabilities.FluidHandler.BLOCK} 进出。</p>
 */
public class AtmTankBlock extends BaseEntityBlock {
    public static final MapCodec<AtmTankBlock> CODEC = simpleCodec(AtmTankBlock::new);

    public AtmTankBlock(Properties properties) {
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
        return new AtmTankBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, MiStorageBlockEntities.ATM_TANK.get(),
                        AtmTankBlockEntity::serverTick);
    }

    /** 桶交互：空桶装罐内流体 / 流体桶倒入罐内（经 FluidHandler 能力）。 */
    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack,
                                                                  BlockState state, Level level, BlockPos pos,
                                                                  net.minecraft.world.entity.player.Player player,
                                                                  net.minecraft.world.InteractionHand hand,
                                                                  net.minecraft.world.phys.BlockHitResult hit) {
        return TankBucketInteraction.use(state, level, pos, player, hand, hit);
    }

    /** 空手右键在 action bar 显示储罐状态（流体、存量、容量、液位、温度、压力）。 */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        return TankStatusHelper.useWithoutItem(level, pos, player);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof AtmTankBlockEntity tank) {
            tank.revalidateBerm();
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                   BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof AtmTankBlockEntity tank) {
            tank.revalidateBerm();
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player != null && player.isCreative()
                && level.getBlockEntity(pos) instanceof AtmTankBlockEntity tank) {
            tank.markContentsDropped();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof AtmTankBlockEntity tank) {
            tank.dropContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
