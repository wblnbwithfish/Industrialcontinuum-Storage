package io.github.muxue1230.mi.storage.neoforge.rack;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.UUID;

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

    /** 人工取放：手持整托（带 pallet_id）右键控制器直接整托上架（与界面左侧插入槽同一路径）；其余物品交回默认交互（标签/打开界面）。 */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isSecondaryUseActive() || stack.isEmpty() || !(stack.getItem() instanceof PalletItem palletItem)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        UUID palletId = PalletItem.palletId(stack);
        if (palletId == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel)
                || !(level.getBlockEntity(pos) instanceof RackControllerBlockEntity host)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        PalletRecord record = PalletRegistry.get(serverLevel).get(palletId);
        if (record == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (record.container() == null) {
            record = new PalletRecord(record.id(), record.item(), record.count(),
                    record.label(), record.batch(), palletItem, palletItem.capacityStacks());
        }
        if (host.insertPallet(record) < 0) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        stack.shrink(1);
        player.setItemInHand(hand, stack.isEmpty() ? ItemStack.EMPTY : stack);
        return ItemInteractionResult.CONSUME;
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
                            (id, inv, p) -> new io.github.muxue1230.mi.storage.neoforge.menu.RackMenu(id, inv, host),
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
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof RackControllerBlockEntity rack) {
            if (player.isCreative()) {
                rack.markContentsDropped();
            } else {
                rack.dropContents(level, pos);
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** 非玩家路径（爆炸 / {@code /setblock} / 活塞）：onRemove 兜底，标记保证只掉一次。 */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            if (level.getBlockEntity(pos) instanceof RackControllerBlockEntity rack) {
                rack.dropContents(level, pos);
            }
            if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                io.github.muxue1230.mi.storage.data.WarehouseDirectory.get(serverLevel).unregister(pos);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
