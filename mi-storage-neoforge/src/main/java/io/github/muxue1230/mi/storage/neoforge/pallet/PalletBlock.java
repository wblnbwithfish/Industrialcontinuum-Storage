package io.github.muxue1230.mi.storage.neoforge.pallet;

import com.mojang.serialization.MapCodec;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.logic.PalletPacking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * 托盘 / 物料笼方块：放置时从物品的 pallet_id 组件绑定记录，拾起时原样带回组件。
 */
public class PalletBlock extends BaseEntityBlock {
    public static final MapCodec<PalletBlock> CODEC = simpleCodec(PalletBlock::new);

    private final java.util.function.Supplier<PalletItem> item;

    /** codec 用：不绑定具体托盘物品，仅用于反序列化。 */
    public PalletBlock(Properties properties) {
        this(properties, () -> null);
    }

    public PalletBlock(Properties properties, java.util.function.Supplier<PalletItem> item) {
        super(properties);
        this.item = item;
    }

    public PalletItem palletItem() {
        return item.get();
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
        return new PalletBlockEntity(io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities.PALLET.get(), pos, state);
    }

    /**
     * 人工码货：手持标准 64 堆叠散件右键托盘方块装货（一托一物，托盘 16 堆 / 物料笼 27 堆）。
     * 潜行右键交回默认交互（方便贴着托盘放方块）。
     */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isSecondaryUseActive() || stack.isEmpty()
                || stack.getItem() instanceof PalletItem
                || stack.getItem() instanceof io.github.muxue1230.mi.storage.neoforge.label.LabelItem
                || !PalletPacking.isLooseStackable(stack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel)
                || !(level.getBlockEntity(pos) instanceof PalletBlockEntity be)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        PalletItem container = item.get();
        if (container == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        PalletRegistry registry = PalletRegistry.get(serverLevel);
        PalletRecord record = be.record();
        if (record == null) {
            int capacity = container.capacityStacks() * PalletPacking.STACK_SIZE;
            int moved = Math.min(stack.getCount(), capacity);
            if (moved <= 0) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            UUID id = registry.create(stack.getItem(), moved, null, container, container.capacityStacks());
            be.setPalletId(id);
            stack.shrink(moved);
            if (stack.isEmpty()) {
                player.setItemInHand(hand, ItemStack.EMPTY);
            }
            return ItemInteractionResult.CONSUME;
        }
        if (record.item() != stack.getItem()) {
            return ItemInteractionResult.FAIL; // 一托一物：异种拒收，不吞物品
        }
        int capacity = record.effectiveCapacityStacks() * PalletPacking.STACK_SIZE;
        int room = capacity - record.count();
        if (room <= 0) {
            return ItemInteractionResult.FAIL;
        }
        int moved = Math.min(stack.getCount(), room);
        registry.update(record.id(), new PalletRecord(record.id(), record.item(), record.count() + moved,
                record.label(), record.batch(), record.container(), record.capacityStacks()));
        be.setChanged();
        be.syncToClient();
        stack.shrink(moved);
        if (stack.isEmpty()) {
            player.setItemInHand(hand, ItemStack.EMPTY);
        }
        return ItemInteractionResult.CONSUME;
    }

    /**
     * 人工卸货 / 收回：空手右键取回一组（≤64）到背包；潜行 + 空手右键把托盘连货收回成物品
     * （保留 pallet_id，创造模式破坏不掉落，靠这个拿整托物品去喂其他机器）。
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (player.isSecondaryUseActive()) {
            return pickUp(level, pos, player);
        }
        if (!(level.getBlockEntity(pos) instanceof PalletBlockEntity be) || be.palletId() == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.PASS;
        }
        PalletRecord record = be.record();
        if (record == null || record.count() <= 0) {
            return InteractionResult.PASS;
        }
        int take = Math.min(PalletPacking.STACK_SIZE, record.count());
        int remaining = record.count() - take;
        PalletRegistry registry = PalletRegistry.get(serverLevel);
        if (remaining <= 0) {
            registry.remove(record.id());
            be.setPalletId(null);
        } else {
            registry.update(record.id(), new PalletRecord(record.id(), record.item(), remaining,
                    record.label(), record.batch(), record.container(), record.capacityStacks()));
            be.setChanged();
            be.syncToClient();
        }
        ItemStack out = new ItemStack(record.item(), take);
        if (!player.getInventory().add(out) && !out.isEmpty()) {
            player.drop(out, false);
        }
        return InteractionResult.CONSUME;
    }

    /** 潜行 + 空手右键：把托盘连货收回成物品（保留 pallet_id），先 markDropped 抑制 onRemove 兜底掉落。 */
    private InteractionResult pickUp(Level level, BlockPos pos, Player player) {
        if (!(level.getBlockEntity(pos) instanceof PalletBlockEntity be)) {
            return InteractionResult.PASS;
        }
        PalletItem container = item.get();
        if (container == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        UUID id = be.palletId();
        be.markDropped();
        level.removeBlock(pos, false);
        ItemStack out = id == null ? new ItemStack(container) : PalletItem.withPallet(container, id);
        if (!player.getInventory().add(out) && !out.isEmpty()) {
            player.drop(out, false);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        UUID id = PalletItem.palletId(stack);
        if (id != null && level.getBlockEntity(pos) instanceof PalletBlockEntity be) {
            be.setPalletId(id);
        }
    }

    /** 掉落带 pallet_id 组件的托盘物品（而不是空托）。 */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of();
    }

    /** 玩家破坏：创造模式不掉（避免凭空刷托盘）；生存模式掉回带组件的托盘物品。 */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PalletBlockEntity be) {
            // 关键：创造模式也要标记「已处理」，否则随后的 onRemove 会替玩家把托盘掉出来
            boolean first = be.markDropped();
            if (first && !player.isCreative()) {
                Block.popResource(level, pos, dropStack(be.palletId()));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** 非玩家路径（爆炸 / /setblock）兜底掉一次；玩家路径已掉过则跳过。 */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            dropOnce(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /**
     * 掉一次方块物品。有 pallet_id 掉满托（带组件），没有则掉**空托**——
     * 否则 /setblock 摆出来的托盘被破坏时会连方块物品一起吞掉。
     */
    private ItemStack dropStack(UUID id) {
        return id == null ? new ItemStack(item.get()) : PalletItem.withPallet(item.get(), id);
    }

    private void dropOnce(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof PalletBlockEntity be && be.markDropped()) {
            Block.popResource(level, pos, dropStack(be.palletId()));
        }
    }
}