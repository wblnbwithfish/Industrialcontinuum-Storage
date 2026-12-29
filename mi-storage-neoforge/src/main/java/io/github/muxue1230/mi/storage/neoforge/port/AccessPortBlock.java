package io.github.muxue1230.mi.storage.neoforge.port;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.api.multiblock.PortBlock;
import io.github.muxue1230.mi.api.multiblock.PortRole;
import io.github.muxue1230.mi.api.multiblock.PortType;
import io.github.muxue1230.mi.storage.neoforge.ManualIO;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * 存取口方块：单个方块实体 + 变体决定固定角色（input=true 为进料口）。
 *
 * <p>方块实体本身不存东西，{@code insert}/{@code extract} 直接转发到邻接宿主的
 * {@code RackStorage}（见 {@link AccessPortBlockEntity}）。</p>
 */
public final class AccessPortBlock extends BaseEntityBlock implements PortBlock {
    public static final MapCodec<AccessPortBlock> CODEC = simpleCodec(AccessPortBlock::new);
    public static final BooleanProperty INPUT = BooleanProperty.create("input");

    public AccessPortBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(INPUT, Boolean.TRUE));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(INPUT);
    }

    /** BaseEntityBlock 默认 INVISIBLE，必须显式用模型，否则模型告警。 */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public PortType portType(BlockState state) {
        return PortType.ITEM;
    }

    @Override
    public Optional<PortRole> fixedRole(BlockState state) {
        return Optional.of(state.getValue(INPUT) ? PortRole.INPUT : PortRole.OUTPUT);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AccessPortBlockEntity(pos, state);
    }

    /** 人工取放：手持物品右键送入相邻货架/整库（整托或补货散件，规则同能力接口）。 */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return ManualIO.insertHeld(level, player, hand,
                level.getBlockEntity(pos) instanceof AccessPortBlockEntity port ? port : null);
    }

    /** 空手右键从相邻宿主取出一组；潜行 + 空手右键切换进料口 / 出料口。 */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (player.isSecondaryUseActive()) {
            if (!level.isClientSide) {
                level.setBlock(pos, state.setValue(INPUT, !state.getValue(INPUT)), Block.UPDATE_ALL);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return ManualIO.extractToPlayer(level, player,
                level.getBlockEntity(pos) instanceof AccessPortBlockEntity port ? port : null, 64);
    }

    /** 端口要 tick：邻接接线在放好后第一个 tick 才扫（那时邻接才完整）。 */
    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof AccessPortBlockEntity port) {
                port.serverTick();
            }
        };
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof AccessPortBlockEntity port) {
            port.markBindingDirty();
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                   BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof AccessPortBlockEntity port) {
            port.markBindingDirty();
        }
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return false;
    }

    /** 供未来形态使用的占位：端口是否可贴合某面（本轮不参与判定）。 */
    public static boolean canAttachTo(BlockGetter level, BlockPos pos, Direction side) {
        return level.getBlockState(pos.relative(side)).isSolidRender(level, pos.relative(side));
    }
}
