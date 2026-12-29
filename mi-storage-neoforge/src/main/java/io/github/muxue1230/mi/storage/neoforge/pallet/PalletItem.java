package io.github.muxue1230.mi.storage.neoforge.pallet;

import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.MiStorageDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;
import java.util.UUID;

/**
 * 托盘 / 物料笼物品：同时是方块物品（放置即成型）。
 *
 * <p>空托可堆叠；带 {@code mi_storage:pallet_id} 的满托语义上不可堆叠（一个物品代表一托），
 * 由 {@link #withPallet} 把 {@code MAX_STACK_SIZE} 组件写成 1 来强制。</p>
 */
public class PalletItem extends BlockItem {
    private final int capacityStacks;

    public PalletItem(Block block, Properties properties, int capacityStacks) {
        super(block, properties);
        this.capacityStacks = capacityStacks;
    }

    public int capacityStacks() {
        return capacityStacks;
    }

    public static UUID palletId(ItemStack stack) {
        return stack.get(MiStorageDataComponents.PALLET_ID.get());
    }

    public static ItemStack withPallet(Item item, UUID id) {
        ItemStack stack = new ItemStack(item);
        stack.set(MiStorageDataComponents.PALLET_ID.get(), id);
        stack.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 1);
        return stack;
    }

    /** 按记录上的承载容器（托盘 / 物料笼）物化整托物品；未记录容器时按托盘。 */
    public static ItemStack withPallet(PalletRecord record) {
        Item container = record.container() instanceof PalletItem ? record.container()
                : MiStorageBlocks.PALLET_ITEM.get();
        return withPallet(container, record.id());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.mi_storage.pallet.capacity",
                capacityStacks, capacityStacks * 64).withStyle(ChatFormatting.GRAY));
        if (palletId(stack) != null) {
            tooltip.add(Component.translatable("tooltip.mi_storage.pallet.loaded").withStyle(ChatFormatting.GOLD));
        }
        tooltip.add(Component.translatable("tooltip.mi_storage.pallet.hand").withStyle(ChatFormatting.DARK_GRAY));
    }
}