package io.github.muxue1230.mi.storage.neoforge.scan;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.neoforge.ManualIO;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * 扫描门（S1-3b）：单方块，单元可停留其上；读标签/物品出数据点，命中过滤发红石脉冲。
 */
public class ScanGateBlock extends BaseEntityBlock {
    public static final MapCodec<ScanGateBlock> CODEC = simpleCodec(ScanGateBlock::new);

    public ScanGateBlock(Properties properties) {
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
        return new ScanGateBlockEntity(pos, state);
    }

    /** 人工取放：手持整托（带 pallet_id）右键放上扫描门。 */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return ManualIO.insertHeld(level, player, hand,
                level.getBlockEntity(pos) instanceof ScanGateBlockEntity gate ? gate : null);
    }

    /** 右键扫描门打开过滤规则界面（坐标经附加数据传给客户端菜单）；潜行 + 空手右键取回扫描门上的整托。 */
    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                                 Player player,
                                                                 net.minecraft.world.phys.BlockHitResult hit) {
        if (player.isSecondaryUseActive()) {
            InteractionResult taken = ManualIO.extractToPlayer(level, player,
                    level.getBlockEntity(pos) instanceof ScanGateBlockEntity gate ? gate : null, 1);
            if (taken != InteractionResult.PASS) {
                return taken;
            }
        }
        if (level.isClientSide) {
            return net.minecraft.world.InteractionResult.SUCCESS;
        }
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof ScanGateBlockEntity) {
            serverPlayer.openMenu(
                    new net.minecraft.world.SimpleMenuProvider(
                            (id, inv, p) -> new io.github.muxue1230.mi.storage.neoforge.menu.ScanGateMenu(id, inv, pos),
                            net.minecraft.network.chat.Component.translatable("block.mi_storage.scan_gate")),
                    buf -> buf.writeBlockPos(pos));
        }
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()
                && level.getBlockEntity(pos) instanceof ScanGateBlockEntity gate) {
            gate.markContentsDropped();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof ScanGateBlockEntity gate) {
            gate.dropContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ScanGateBlockEntity gate) {
            return gate.redstoneStrength();
        }
        return 0;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof ScanGateBlockEntity gate) {
                gate.serverTick();
            }
        };
    }
}
