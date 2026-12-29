package io.github.muxue1230.mi.storage.neoforge.palletmachine;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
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
import org.jetbrains.annotations.Nullable;

/**
 * 码垛机 / 拆垛机（S1）：散件 ↔ 整托。
 *
 * <p>方块实例携带模式（{@link PalletMachineMode}）；16 个散件槽 + 1 个托盘槽，
 * 右键打开界面，也可用漏斗/物流经 {@code ItemHandler} 对接。</p>
 */
public class PalletMachineBlock extends BaseEntityBlock {
    public static final MapCodec<PalletMachineBlock> CODEC = simpleCodec(PalletMachineBlock::new);

    private final PalletMachineMode mode;

    /** codec 用：默认码垛。 */
    public PalletMachineBlock(Properties properties) {
        this(properties, PalletMachineMode.PALLETIZER);
    }

    public PalletMachineBlock(Properties properties, PalletMachineMode mode) {
        super(properties);
        this.mode = mode;
    }

    public PalletMachineMode mode() {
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
        return new PalletMachineBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof PalletMachineBlockEntity machine) {
                machine.serverTick();
            }
        };
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof PalletMachineBlockEntity machine && player instanceof ServerPlayer serverPlayer) {
            // 客户端 PalletMachineMenu 从附加数据读方块坐标，必须带 pos 打开
            serverPlayer.openMenu(machine, pos);
        }
        return InteractionResult.CONSUME;
    }

    /** 玩家破坏：创造模式不掉内容，生存模式在这里掉。 */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PalletMachineBlockEntity machine) {
            if (player.isCreative()) {
                machine.markContentsDropped();
            } else {
                machine.dropContents(level, pos);
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** 非玩家路径（爆炸 / /setblock 等）：onRemove 兜底掉落。 */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof PalletMachineBlockEntity machine) {
            machine.dropContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
