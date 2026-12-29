package io.github.muxue1230.mi.storage.neoforge.silo;

import com.mojang.serialization.MapCodec;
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
 * 料仓（S1 散料）：单方块占位实现，容量/湿度走 {@code mi_storage-server.toml}。
 *
 * <p>顶面进料、底面出料；结拱时不出料，靠邻接的振动器（通电）疏通。</p>
 */
public class SiloBlock extends BaseEntityBlock {
    public static final MapCodec<SiloBlock> CODEC = simpleCodec(SiloBlock::new);

    public SiloBlock(Properties properties) {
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
        return new SiloBlockEntity(pos, state);
    }

    /** 人工取放：手持散料（沙/砾/土/黏土/小麦/糖/火药）右键倒入；空手右键铲出一组（结拱时铲不出，需振动器）。 */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return ManualIO.insertHeld(level, player, hand,
                level.getBlockEntity(pos) instanceof SiloBlockEntity silo ? silo : null);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        return ManualIO.extractToPlayer(level, player,
                level.getBlockEntity(pos) instanceof SiloBlockEntity silo ? silo : null, 64);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()
                && level.getBlockEntity(pos) instanceof SiloBlockEntity silo) {
            silo.markContentsDropped();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            if (level.getBlockEntity(pos) instanceof SiloBlockEntity silo) {
                silo.dropContents(level, pos);
            }
            if (level instanceof ServerLevel serverLevel) {
                io.github.muxue1230.mi.storage.data.WarehouseDirectory.get(serverLevel).unregister(pos);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
