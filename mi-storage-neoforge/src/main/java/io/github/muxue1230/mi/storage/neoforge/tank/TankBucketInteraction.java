package io.github.muxue1230.mi.storage.neoforge.tank;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.fluids.FluidUtil;

/**
 * 储罐类方块（常压罐 / 气柜 / 低温罐 / 球罐）统一的桶交互：
 * 手持空桶右键 → 从罐里装 1000 mB；手持流体桶右键 → 倒 1000 mB 进罐。
 *
 * <p>实际搬运走 {@code Capabilities.FluidHandler.BLOCK}（{@link FluidUtil#interactWithFluidHandler}），
 * 因此与管道/泵共用同一套容量、单液、压力/纯度约束。非流体容器物品不拦截，交回默认方块交互。</p>
 */
public final class TankBucketInteraction {
    private TankBucketInteraction() {}

    public static ItemInteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                            InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        if (stack.isEmpty() || FluidUtil.getFluidHandler(stack).isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        if (FluidUtil.interactWithFluidHandler(player, hand, level, pos, hit.getDirection())) {
            return ItemInteractionResult.SUCCESS;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
}
