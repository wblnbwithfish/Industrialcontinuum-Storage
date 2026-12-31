package io.github.muxue1230.mi.storage.neoforge;

import io.github.muxue1230.mi.api.port.ItemEndpoint;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 人工右键取放（没有管道/PLC 时也能试玩）：整库宿主与单托盘设施都实现 {@link ItemEndpoint}，
 * 统一在这里做「手持物品右键放入 / 空手右键取出一组」。
 *
 * <p>服务端做真实改动；客户端只用 simulate 预判，避免预测把方块放到机器上。
 * 被拒（不是该设施收的东西、已满、未成型等）时返回 PASS，交回默认方块/物品交互。</p>
 */
public final class ManualIO {
    private ManualIO() {}

    /** 手持物品右键放入：至少收下 1 个才算成功，否则交回默认交互（放方块/用物品/贴标签）。 */
    public static ItemInteractionResult insertHeld(Level level, Player player, InteractionHand hand,
                                                   ItemEndpoint endpoint) {
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty() || endpoint == null
                || held.getItem() instanceof io.github.muxue1230.mi.storage.neoforge.label.LabelItem) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            ItemStack dry = endpoint.insert(held.copy(), true);
            boolean accepted = dry == null || dry.getCount() < held.getCount();
            return accepted ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        ItemStack remainder = endpoint.insert(held.copy(), false);
        int moved = held.getCount() - (remainder == null ? 0 : remainder.getCount());
        if (moved <= 0) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        held.shrink(moved);
        player.setItemInHand(hand, held.isEmpty() ? ItemStack.EMPTY : held);
        return ItemInteractionResult.CONSUME;
    }

    /** 空手右键取出一组到背包（背包放不下则掉在脚边，不丢货）；取到才算成功。 */
    public static InteractionResult extractToPlayer(Level level, Player player, ItemEndpoint endpoint, int maxCount) {
        if (endpoint == null || maxCount <= 0) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            ItemStack dry = endpoint.extract(s -> true, maxCount, true);
            return dry == null || dry.isEmpty() ? InteractionResult.PASS : InteractionResult.SUCCESS;
        }
        ItemStack out = endpoint.extract(s -> true, maxCount, false);
        if (out == null || out.isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!player.getInventory().add(out) && !out.isEmpty()) {
            player.drop(out, false);
        }
        return InteractionResult.CONSUME;
    }
}
