package io.github.muxue1230.mi.storage.neoforge.asrs;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.logic.Asrs;
import io.github.muxue1230.mi.storage.neoforge.ManualIO;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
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
 * 立体仓库控制器（S3）：按方块类型固定单深 / 双深。
 *
 * <ul>
 *   <li>{@code mi_storage:asrs_single} → {@link Asrs.Deep#SINGLE}（单深 64 库位）；</li>
 *   <li>{@code mi_storage:asrs_double} → {@link Asrs.Deep#DOUBLE}（双深 128 库位，含双伸位倒库）。</li>
 * </ul>
 *
 * <p>拆除时把库内全部托盘掉出。</p>
 */
public class AsrsBlock extends BaseEntityBlock {
    public static final MapCodec<AsrsBlock> CODEC = simpleCodec(properties -> new AsrsBlock(Asrs.Deep.SINGLE, properties));

    private final Asrs.Deep mode;

    public AsrsBlock(Asrs.Deep mode, Properties properties) {
        super(properties);
        this.mode = mode;
    }

    public Asrs.Deep mode() {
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
        return new AsrsBlockEntity(pos, state);
    }

    /** 人工取放与维护：手持 Core 扳手（{@code mi:wrench}）修复磨损；手持其余物品右键入库；空手右键出库一托到背包。 */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (isRepairTool(stack) && level.getBlockEntity(pos) instanceof AsrsBlockEntity asrs) {
            boolean repairable = level.isClientSide ? asrs.displayRepairable() : asrs.asrs().wearSteps() > 0L;
            if (repairable) {
                if (!level.isClientSide) {
                    asrs.repair();
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        return ManualIO.insertHeld(level, player, hand,
                level.getBlockEntity(pos) instanceof AsrsBlockEntity asrs ? asrs : null);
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
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        return ManualIO.extractToPlayer(level, player,
                level.getBlockEntity(pos) instanceof AsrsBlockEntity asrs ? asrs : null, 1);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return level.isClientSide
                ? null
                : createTickerHelper(type, MiStorageBlockEntities.ASRS.get(), AsrsBlockEntity::serverTick);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()
                && level.getBlockEntity(pos) instanceof AsrsBlockEntity asrs) {
            asrs.markContentsDropped();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            if (level.getBlockEntity(pos) instanceof AsrsBlockEntity asrs) {
                asrs.dropContents(level, pos);
            }
            if (level instanceof ServerLevel serverLevel) {
                io.github.muxue1230.mi.storage.data.WarehouseDirectory.get(serverLevel).unregister(pos);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
