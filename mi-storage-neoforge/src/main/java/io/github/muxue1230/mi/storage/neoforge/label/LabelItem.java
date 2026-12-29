package io.github.muxue1230.mi.storage.neoforge.label;

import io.github.muxue1230.mi.api.control.DataLabeled;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.logic.LabelText;
import io.github.muxue1230.mi.storage.neoforge.MiStorageDataComponents;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

/**
 * 标签物品（S1 仓储信息系统）：把文本标签贴到方块上。
 *
 * <p>文本来源：{@code mi_storage:label_text} 组件优先，没有则取物品自定义名
 * （铁砧重命名即可得到带文本的标签）；清洗走 {@link LabelText#sanitize}。</p>
 *
 * <p>可贴目标：</p>
 * <ul>
 *   <li>{@link DataLabeled}（工业箱、货架控制器）→ 写入其 label；</li>
 *   <li>{@link PalletBlockEntity} → 更新托盘登记簿里该托的 {@link PalletRecord#label()}，
 *       供分拣器 / 扫描门按 {@code label:<子串>} 识别。</li>
 * </ul>
 *
 * <p>空白标签表示清除标签。成功贴标签消耗 1 个（创造模式不消耗）。</p>
 */
public class LabelItem extends Item {
    public LabelItem(Properties properties) {
        super(properties);
    }

    /** 构造带文本的标签物品堆（文本会先清洗；空白则不写组件）。 */
    public static ItemStack withText(Item item, String text) {
        ItemStack stack = new ItemStack(item);
        String sanitized = LabelText.sanitize(text);
        if (!sanitized.isEmpty()) {
            stack.set(MiStorageDataComponents.LABEL_TEXT.get(), sanitized);
        }
        return stack;
    }

    /** 读取标签物品上的文本：组件优先，其次物品自定义名，最后空串。 */
    public static String textOf(ItemStack stack) {
        String explicit = stack.get(MiStorageDataComponents.LABEL_TEXT.get());
        if (explicit != null && !explicit.isEmpty()) {
            return explicit;
        }
        Component custom = stack.get(DataComponents.CUSTOM_NAME);
        return custom == null ? "" : custom.getString();
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = context.getItemInHand();
        String text = LabelText.sanitize(textOf(stack));
        BlockPos pos = context.getClickedPos();
        BlockEntity be = level.getBlockEntity(pos);
        boolean applied = false;
        if (be instanceof DataLabeled labeled) {
            labeled.setLabel(text);
            applied = true;
        } else if (be instanceof PalletBlockEntity pallet) {
            PalletRecord record = pallet.record();
            if (record != null && level instanceof ServerLevel serverLevel) {
                PalletRegistry.get(serverLevel).update(record.id(),
                        new PalletRecord(record.id(), record.item(), record.count(), text, record.batch(),
                                record.container(), record.capacityStacks()));
                applied = true;
            }
        }
        if (!applied) {
            return InteractionResult.PASS;
        }
        if (context.getPlayer() == null || !context.getPlayer().isCreative()) {
            stack.shrink(1);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String text = LabelText.sanitize(textOf(stack));
        if (text.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.mi_storage.label.empty").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("tooltip.mi_storage.label.text", text).withStyle(ChatFormatting.GOLD));
        }
    }
}
