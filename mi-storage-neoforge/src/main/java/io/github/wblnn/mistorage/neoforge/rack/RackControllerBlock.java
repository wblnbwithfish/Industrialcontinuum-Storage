package io.github.wblnn.mistorage.neoforge.rack;

import com.mojang.serialization.MapCodec;
import io.github.wblnn.mistorage.neoforge.MiStorageBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 托盘货架控制器：多方块的主方块，结构 JSON 指向本方块。 */
public class RackControllerBlock extends BaseEntityBlock {
    public static final MapCodec<RackControllerBlock> CODEC = simpleCodec(RackControllerBlock::new);

    public RackControllerBlock(Properties properties) {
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
        return new RackControllerBlockEntity(MiStorageBlockEntities.RACK_CONTROLLER.get(), pos, state);
    }

    /**
     * 右键控制器打开货架 GUI。
     *
     * <p>用 {@code openMenu(provider, bufWriter)} 把控制器坐标写进附加数据 ——
     * 菜单类型是 {@code IMenuTypeExtension} 造的，客户端构造函数要从 buf 里读坐标。</p>
     */
    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                                 Player player,
                                                                 net.minecraft.world.phys.BlockHitResult hit) {
        if (level.isClientSide) {
            return net.minecraft.world.InteractionResult.SUCCESS;
        }
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof RackControllerBlockEntity host) {
            serverPlayer.openMenu(
                    new net.minecraft.world.SimpleMenuProvider(
                            (id, inv, p) -> new io.github.wblnn.mistorage.neoforge.menu.RackMenu(id, inv, host),
                            net.minecraft.network.chat.Component.translatable(
                                    "block.mi_storage.rack_controller")),
                    buf -> buf.writeBlockPos(pos));
        }
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    /**
     * 玩家破坏：**创造模式不掉内容**，生存模式在这里掉。
     * {@code dropContents} 会打标记，后面的 {@code onRemove} 就不会重复掉。
     */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && !player.isCreative()
                && level.getBlockEntity(pos) instanceof RackControllerBlockEntity rack) {
            rack.dropContents(level, pos);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** 非玩家路径（爆炸 / {@code /setblock} / 活塞）：onRemove 兜底，标记保证只掉一次。 */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof RackControllerBlockEntity rack) {
            rack.dropContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
