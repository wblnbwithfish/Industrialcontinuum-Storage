package io.github.muxue1230.mi.storage.neoforge.zone;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 冷库控制器（S3）：放在围护空间内部；由 {@code mi_storage:cold_panel} 围成封闭空间后成型。
 *
 * <p>每 tick 推进库温 0.1°C 向目标温度靠拢；成型校验只在放置/邻居变化/围护方块增删时进行。</p>
 */
public class ColdRoomBlock extends BaseEntityBlock {
    public static final MapCodec<ColdRoomBlock> CODEC = simpleCodec(ColdRoomBlock::new);

    public ColdRoomBlock(Properties properties) {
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
        return new ColdRoomBlockEntity(pos, state);
    }

    /** 右键冷库控制器打开目标温度界面（坐标经附加数据传给客户端菜单）。 */
    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                                 net.minecraft.world.entity.player.Player player,
                                                                 net.minecraft.world.phys.BlockHitResult hit) {
        if (level.isClientSide) {
            return net.minecraft.world.InteractionResult.SUCCESS;
        }
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof ColdRoomBlockEntity) {
            serverPlayer.openMenu(
                    new net.minecraft.world.SimpleMenuProvider(
                            (id, inv, p) -> new io.github.muxue1230.mi.storage.neoforge.menu.ColdRoomMenu(id, inv, pos),
                            net.minecraft.network.chat.Component.translatable("block.mi_storage.cold_room")),
                    buf -> buf.writeBlockPos(pos));
        }
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return level.isClientSide
                ? null
                : createTickerHelper(type, MiStorageBlockEntities.COLD_ROOM.get(), ColdRoomBlockEntity::serverTick);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level.getBlockEntity(pos) instanceof ColdRoomBlockEntity room) {
            room.revalidate();
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                   BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbor, neighborPos, movedByPiston);
        if (level.getBlockEntity(pos) instanceof ColdRoomBlockEntity room) {
            room.revalidate();
        }
    }
}
