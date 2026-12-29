package io.github.muxue1230.mi.storage.neoforge.lanerack;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.logic.LaneRack;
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
 * 驶入式 / 重力货架控制器（S2a）：同一方块类，按类型固定 FIFO/LIFO。
 *
 * <ul>
 *   <li>{@code mi_storage:drive_in_rack} → {@link LaneRack.Mode#LIFO}（驶入式，后进先出）；</li>
 *   <li>{@code mi_storage:gravity_rack} → {@link LaneRack.Mode#FIFO}（重力式，先进先出）。</li>
 * </ul>
 *
 * <p>拆除时把各巷道内的托盘掉出。</p>
 */
public class LaneRackBlock extends BaseEntityBlock {
    public static final MapCodec<LaneRackBlock> CODEC = simpleCodec(properties -> new LaneRackBlock(LaneRack.Mode.LIFO, properties));

    private final LaneRack.Mode mode;

    public LaneRackBlock(LaneRack.Mode mode, Properties properties) {
        super(properties);
        this.mode = mode;
    }

    public LaneRack.Mode mode() {
        return mode;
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
        return new LaneRackBlockEntity(pos, state);
    }

    /** 人工取放：手持整托右键入库（按方块类型的 FIFO/LIFO 落巷道）；空手右键从巷道口取出一托。 */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return ManualIO.insertHeld(level, player, hand,
                level.getBlockEntity(pos) instanceof LaneRackBlockEntity rack ? rack : null);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        return ManualIO.extractToPlayer(level, player,
                level.getBlockEntity(pos) instanceof LaneRackBlockEntity rack ? rack : null, 1);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()
                && level.getBlockEntity(pos) instanceof LaneRackBlockEntity rack) {
            rack.markContentsDropped();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            if (level.getBlockEntity(pos) instanceof LaneRackBlockEntity rack) {
                rack.dropContents(level, pos);
            }
            if (level instanceof ServerLevel serverLevel) {
                io.github.muxue1230.mi.storage.data.WarehouseDirectory.get(serverLevel).unregister(pos);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
