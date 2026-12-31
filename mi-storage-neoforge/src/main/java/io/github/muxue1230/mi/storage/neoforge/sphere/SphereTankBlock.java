package io.github.muxue1230.mi.storage.neoforge.sphere;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.tank.TankBucketInteraction;
import io.github.muxue1230.mi.storage.neoforge.tank.TankStatusHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 球罐控制器（S3）：放在球心，由 {@code mi_storage:sphere_shell} 围成外径 9–15 的球壳。
 *
 * <p>放置或邻居变化时触发一次几何重校验；外壳方块增删时由 {@code SphereShellBlock} 通知重校验。</p>
 */
public class SphereTankBlock extends BaseEntityBlock {
    public static final MapCodec<SphereTankBlock> CODEC = simpleCodec(SphereTankBlock::new);

    public SphereTankBlock(Properties properties) {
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
        return new SphereTankBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, MiStorageBlockEntities.SPHERE_TANK.get(),
                        SphereTankBlockEntity::serverTick);
    }

    /**
     * 损毁修复：手持 Core 扳手（{@code mi:wrench}）右键控制器清除 RUPTURED 损毁态；
     * 其余情况走桶交互（空桶装罐内流体 / 流体桶倒入罐内，经 FluidHandler 能力）。
     */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (isRepairTool(stack) && level.getBlockEntity(pos) instanceof SphereTankBlockEntity tank) {
            boolean ruptured = level.isClientSide ? tank.displayRuptured() : tank.ruptured();
            if (ruptured) {
                if (!level.isClientSide) {
                    tank.repair();
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return TankBucketInteraction.use(state, level, pos, player, hand, hit);
    }

    /** 空手右键在 action bar 显示球罐状态（未成型 / 损毁 / 空罐 / 流体与温压）。 */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        return TankStatusHelper.useWithoutItem(level, pos, player);
    }

    /** Core 的扳手物品（{@code mi:wrench}）；Core 未提供时视为没有修复工具。 */
    private static boolean isRepairTool(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Item wrench = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("mi", "wrench"));
        return wrench != null && stack.is(wrench);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level.getBlockEntity(pos) instanceof SphereTankBlockEntity tank) {
            tank.revalidateShape();
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, net.minecraft.world.level.block.Block neighbor,
                                   BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbor, neighborPos, movedByPiston);
        if (level.getBlockEntity(pos) instanceof SphereTankBlockEntity tank) {
            tank.revalidateShape();
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player != null && player.isCreative()
                && level.getBlockEntity(pos) instanceof SphereTankBlockEntity tank) {
            tank.markContentsDropped();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof SphereTankBlockEntity tank) {
            tank.dropContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
