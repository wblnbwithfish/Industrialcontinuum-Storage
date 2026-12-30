package io.github.muxue1230.mi.storage.neoforge.rack;

import io.github.muxue1230.mi.api.capability.CapabilitySet;
import io.github.muxue1230.mi.api.multiblock.ModuleBlock;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.ManualIO;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.port.MultiblockRackLookup;
import io.github.muxue1230.mi.storage.port.RackHost;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.UUID;

/** 货架段：多方块成员，无方块实体（库位索引都在控制器上）。 */
public class RackBayBlock extends Block implements ModuleBlock {
    public static final ResourceLocation MODULE_TYPE = ResourceLocation.fromNamespaceAndPath("mi_storage", "rack_bay");

    public RackBayBlock(Properties properties) {
        super(properties);
    }

    @Override
    public ResourceLocation moduleType(BlockState state) {
        return MODULE_TYPE;
    }

    @Override
    public CapabilitySet capabilities(BlockState state) {
        return CapabilitySet.EMPTY;
    }

    /**
     * 已成型多方块货架的货架段交互：
     * <ul>
     *   <li>手持带 {@code pallet_id} 的整托：整托上架；</li>
     *   <li>手持空托 / 物料笼：交回默认交互（不走散件入库）；</li>
     *   <li>手持散件：经 {@link ManualIO#insertHeld} 填充同种托盘。</li>
     * </ul>
     */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isSecondaryUseActive() || stack.isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            if (stack.getItem() instanceof PalletItem && PalletItem.palletId(stack) != null) {
                return ItemInteractionResult.SUCCESS;
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        RackHost host = MultiblockRackLookup.hostAt(serverLevel, pos);
        if (host == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (stack.getItem() instanceof PalletItem palletItem) {
            UUID palletId = PalletItem.palletId(stack);
            if (palletId == null) {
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
            if (MultiblockRackLookup.insertPallet(serverLevel, pos, record) < 0) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            stack.shrink(1);
            player.setItemInHand(hand, stack.isEmpty() ? ItemStack.EMPTY : stack);
            return ItemInteractionResult.CONSUME;
        }
        return ManualIO.insertHeld(level, player, hand, host);
    }
}