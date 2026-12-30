package io.github.muxue1230.mi.storage.neoforge.cryo;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.tank.TankStatusHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 低温储罐（S3）：单方块占位设施，容积/蒸发率走配置；每 tick 驱动蒸发损耗。
 *
 * <p>低温流体经 {@code Capabilities.FluidHandler.BLOCK} 进出；持续蒸发需再液化或保冷抵消。</p>
 */
public class CryoTankBlock extends BaseEntityBlock {
    public static final MapCodec<CryoTankBlock> CODEC = simpleCodec(CryoTankBlock::new);

    public CryoTankBlock(Properties properties) {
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
        return new CryoTankBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return level.isClientSide
                ? null
                : createTickerHelper(type, MiStorageBlockEntities.CRYO_TANK.get(), CryoTankBlockEntity::serverTick);
    }

    /** 桶交互：空桶装罐内流体 / 流体桶倒入罐内（经 FluidHandler 能力）。 */
    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack,
                                                                  BlockState state, Level level, BlockPos pos,
                                                                  net.minecraft.world.entity.player.Player player,
                                                                  net.minecraft.world.InteractionHand hand,
                                                                  net.minecraft.world.phys.BlockHitResult hit) {
        return io.github.muxue1230.mi.storage.neoforge.tank.TankBucketInteraction
                .use(state, level, pos, player, hand, hit);
    }

    /** 空手右键在 action bar 显示低温储罐状态（流体、存量、容量、液位、温度、压力）。 */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        return TankStatusHelper.useWithoutItem(level, pos, player);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player != null && player.isCreative()
                && level.getBlockEntity(pos) instanceof CryoTankBlockEntity tank) {
            tank.markContentsDropped();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof CryoTankBlockEntity tank) {
            tank.dropContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
