package io.github.muxue1230.mi.storage.neoforge.zone;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 危险品库控制器（S3）：放在围护空间内部；由 {@code mi_storage:haz_wall} 围成封闭空间后成型。
 *
 * <p>成型校验只在放置/邻居变化/围护方块增删时进行。</p>
 */
public class HazardStoreBlock extends BaseEntityBlock {
    public static final MapCodec<HazardStoreBlock> CODEC = simpleCodec(HazardStoreBlock::new);

    public HazardStoreBlock(Properties properties) {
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
        return new HazardStoreBlockEntity(pos, state);
    }

    /** 右键危险品库控制器打开分类界面（坐标经附加数据传给客户端菜单）。 */
    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                                 Player player,
                                                                 net.minecraft.world.phys.BlockHitResult hit) {
        if (level.isClientSide) {
            return net.minecraft.world.InteractionResult.SUCCESS;
        }
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof HazardStoreBlockEntity) {
            serverPlayer.openMenu(
                    new net.minecraft.world.SimpleMenuProvider(
                            (id, inv, p) -> new io.github.muxue1230.mi.storage.neoforge.menu.HazardStoreMenu(id, inv, pos),
                            net.minecraft.network.chat.Component.translatable("block.mi_storage.hazard_store")),
                    buf -> buf.writeBlockPos(pos));
        }
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return level.isClientSide
                ? null
                : createTickerHelper(type, MiStorageBlockEntities.HAZARD_STORE.get(),
                        HazardStoreBlockEntity::serverTick);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level.getBlockEntity(pos) instanceof HazardStoreBlockEntity room) {
            room.revalidate();
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                   BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbor, neighborPos, movedByPiston);
        if (level.getBlockEntity(pos) instanceof HazardStoreBlockEntity room) {
            room.revalidate();
        }
    }
}
