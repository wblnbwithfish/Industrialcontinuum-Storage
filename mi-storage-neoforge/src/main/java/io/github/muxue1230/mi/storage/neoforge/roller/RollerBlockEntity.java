package io.github.muxue1230.mi.storage.neoforge.roller;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageConfig;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * 辊筒方块实体：持 1 个单元槽 + {@code progress}。
 *
 * <p>无缓冲、不拆堆：槽里永远是**一个**带 {@code pallet_id} 的物品。
 * 每 tick {@code progress += roller.blocksPerTick}；到 1 时把单元交给 facing 下一格
 * （空辊筒，或我方存取口）。下一格满就 **hold** —— progress 封顶在 1.0，不丢单元。</p>
 *
 * <p>空槽时会尝试从**后方邻接**（facing 反向）的辊筒/存取口取一个单元。</p>
 *
 * <p>可删除解耦：本设施只依赖 {@link ItemStack} 与两个接口，
 * 其他 S1 设施不引用它，删掉 roller 包 + 2 处注册即可干净移除。</p>
 */
public class RollerBlockEntity extends BlockEntity implements ItemEndpoint, ControlPoint, DataPointProvider {
    private static final String TAG_UNIT = "unit";
    private static final String TAG_PROGRESS = "progress";
    private static final String TAG_LABEL = "label";
    private static final String TAG_DISPLAY_ITEM = "DisplayItem";
    private static final String TAG_DISPLAY_FILL = "DisplayFill";

    @Nullable
    private ItemStack unit;
    private double progress;
    private String label = "";
    /** 内容是否已处理，避免 playerWillDestroy 与 onRemove 双掉（或创造模式误掉）。 */
    private boolean contentsDropped;

    /** 仅客户端渲染用的瞬态显示字段（永不写入磁盘存档）。 */
    @Nullable
    private ResourceLocation displayItemId;
    private float displayFill;

    public RollerBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.ROLLER.get(), pos, state);
    }

    // ---------------- 状态 ----------------

    @Nullable
    public ItemStack unit() {
        return unit == null ? null : unit.copy();
    }

    public boolean isEmpty() {
        return unit == null;
    }

    public double progress() {
        return progress;
    }

    public Direction facing() {
        return getBlockState().getValue(HorizontalDirectionalBlock.FACING);
    }

    @Nullable
    public ResourceLocation displayItemId() {
        return displayItemId;
    }

    public float displayFill() {
        return displayFill;
    }

    private void syncToClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    // ---------------- ItemEndpoint ----------------

    /** 只收整单元：必须带 pallet_id；槽已满则整份退回。 */
    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || PalletItem.palletId(stack) == null) {
            return stack; // 散件：整份拒绝，留原处
        }
        if (unit != null) {
            return stack; // 槽已占
        }
        if (!simulate) {
            unit = stack.copyWithCount(1);
            progress = 0;
            setChanged();
            syncToClient();
        }
        ItemStack leftover = stack.copy();
        leftover.shrink(1);
        return leftover;
    }

    /** 只出整单元。 */
    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        if (unit == null || maxCount <= 0 || !filter.test(unit)) {
            return ItemStack.EMPTY;
        }
        ItemStack out = unit.copy();
        if (!simulate) {
            unit = null;
            progress = 0;
            setChanged();
            syncToClient();
        }
        return out;
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        return unit != null && filter.test(unit) ? 1 : 0;
    }

    // ---------------- tick ----------------

    public void serverTick() {
        if (!(getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (unit == null) {
            tryPullFromBehind(level);
            return;
        }

        double speed = MiStorageConfig.rollerBlocksPerTick();
        progress = Math.min(1.0D, progress + speed);
        if (progress < 1.0D) {
            return;
        }
        if (tryPushForward(level)) {
            unit = null;
            progress = 0.0D;
            setChanged();
            syncToClient();
        }
        // 推不动就 hold：progress 封顶 1.0，单元留在槽里，不丢
    }

    /** 客户端轻量推进：仅在有货时递增本地 progress，避免服务端每 tick 发包。 */
    public void clientTick() {
        if (unit != null && progress < 1.0D) {
            progress = Math.min(1.0D, progress + MiStorageConfig.rollerBlocksPerTick());
        }
    }

    private boolean tryPushForward(ServerLevel level) {
        BlockPos target = worldPosition.relative(facing());
        if (!level.isLoaded(target)) {
            return false;
        }
        BlockEntity be = level.getBlockEntity(target);
        if (be instanceof RollerBlockEntity next) {
            return next.insert(unit.copy(), false).isEmpty();
        }
        if (be instanceof AccessPortBlockEntity port) {
            return port.insert(unit.copy(), false).isEmpty();
        }
        if (be instanceof io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity nextSorter) {
            return nextSorter.insert(unit.copy(), false).isEmpty();
        }
        if (be instanceof io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlockEntity nextScale) {
            return nextScale.insert(unit.copy(), false).isEmpty();
        }
        if (be instanceof io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity nextGate) {
            return nextGate.insert(unit.copy(), false).isEmpty();
        }
        return false;
    }

    private void tryPullFromBehind(ServerLevel level) {
        BlockPos behind = worldPosition.relative(facing().getOpposite());
        if (!level.isLoaded(behind)) {
            return;
        }
        BlockEntity be = level.getBlockEntity(behind);
        ItemStack pulled = ItemStack.EMPTY;
        if (be instanceof RollerBlockEntity prev) {
            // 上游辊筒要先推进到 1.0（走完自己这一格）才交棒，
            // 否则下游空辊筒每 tick 直接拉走，辊筒链的输送速度形同虚设
            if (prev.progress() >= 1.0D) {
                pulled = prev.extract(stack -> true, 1, false);
            }
        } else if (be instanceof AccessPortBlockEntity port) {
            pulled = port.extract(stack -> PalletItem.palletId(stack) != null, 1, false);
        } else if (be instanceof io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlockEntity prevScale) {
            pulled = prevScale.extract(stack -> PalletItem.palletId(stack) != null, 1, false);
        } else if (be instanceof io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity prevGate) {
            pulled = prevGate.extract(stack -> PalletItem.palletId(stack) != null, 1, false);
        }
        if (!pulled.isEmpty()) {
            unit = pulled.copyWithCount(1);
            progress = 0.0D;
            setChanged();
            syncToClient();
        }
    }

    // ---------------- 拆除掉落 ----------------

    /** 标记内容已处理（创造模式破坏不掉内容时调用，避免 onRemove 兜底再掉）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    /** 拆除时把槽里的整托掉落（分 tick 队列），保证单元守恒。 */
    public void dropContents(Level level, BlockPos pos) {
        if (contentsDropped) {
            return;
        }
        contentsDropped = true;
        if (unit == null) {
            return;
        }
        QueuedDrops.drop(level, pos, unit);
        unit = null;
        progress = 0.0D;
        setChanged();
        syncToClient();
    }

    // ---------------- DataLabeled / DataPointProvider ----------------

    @Override
    public String label() {
        return label;
    }

    @Override
    public void setLabel(String value) {
        this.label = value == null ? "" : value;
        setChanged();
        syncToClient();
    }

    /** 数据网络读数：是否有整托、当前推进进度、每 tick 推进速度。 */
    /** PLC/基础控制器读键：LOADED / OCCUPIED（0/1）、PROGRESS（0–1）、SPEED（blocks/tick）。 */
    @Override
    public double readControl(String key) {
        String name = key == null ? "" : key.toUpperCase(java.util.Locale.ROOT);
        return switch (name) {
            case "LOADED", "OCCUPIED" -> isEmpty() ? 0.0 : 1.0;
            case "PROGRESS" -> progress;
            case "SPEED" -> MiStorageConfig.rollerBlocksPerTick();
            default -> 0.0;
        };
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        sink.put("loaded", !isEmpty());
        sink.put("progress", progress);
        sink.put("speed", MiStorageConfig.rollerBlocksPerTick());
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (unit != null) {
            tag.put(TAG_UNIT, unit.save(registries));
        }
        tag.putDouble(TAG_PROGRESS, progress);
        tag.putString(TAG_LABEL, label);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains(TAG_UNIT)) {
            unit = ItemStack.parseOptional(registries, tag.getCompound(TAG_UNIT));
            if (unit != null && unit.isEmpty()) {
                unit = null;
            }
        } else if (tag.contains(TAG_PROGRESS) || tag.contains(TAG_LABEL)) {
            unit = null;
        }
        if (tag.contains(TAG_PROGRESS)) {
            progress = tag.getDouble(TAG_PROGRESS);
        }
        if (tag.contains(TAG_LABEL)) {
            label = tag.getString(TAG_LABEL);
        }
    }

    // ---------------- 客户端同步 ----------------

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt,
                             HolderLookup.Provider lookupProvider) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag, lookupProvider);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (unit != null && !unit.isEmpty()) {
            tag.put(TAG_UNIT, unit.save(registries));
        }
        tag.putDouble(TAG_PROGRESS, progress);
        if (!label.isEmpty()) {
            tag.putString(TAG_LABEL, label);
        }
        writeDisplayFields(tag);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider lookupProvider) {
        unit = tag.contains(TAG_UNIT) ? ItemStack.parseOptional(lookupProvider, tag.getCompound(TAG_UNIT)) : null;
        if (unit != null && unit.isEmpty()) {
            unit = null;
        }
        progress = tag.contains(TAG_PROGRESS) ? tag.getDouble(TAG_PROGRESS) : 0.0D;
        this.label = tag.contains(TAG_LABEL) ? tag.getString(TAG_LABEL) : "";
        displayItemId = tag.contains(TAG_DISPLAY_ITEM)
                ? ResourceLocation.tryParse(tag.getString(TAG_DISPLAY_ITEM))
                : null;
        displayFill = tag.contains(TAG_DISPLAY_FILL)
                ? Math.min(1.0F, Math.max(0.0F, tag.getFloat(TAG_DISPLAY_FILL)))
                : 0.0F;
    }

    private void writeDisplayFields(CompoundTag tag) {
        if (unit != null && !unit.isEmpty() && level instanceof ServerLevel serverLevel) {
            UUID id = PalletItem.palletId(unit);
            PalletRecord rec = id == null ? null : PalletRegistry.get(serverLevel).get(id);
            if (rec != null && rec.count() > 0 && rec.item() != null && rec.item() != Items.AIR) {
                tag.putString(TAG_DISPLAY_ITEM, BuiltInRegistries.ITEM.getKey(rec.item()).toString());
                int cap = Math.max(1, rec.effectiveCapacityStacks()
                        * Math.max(1, new ItemStack(rec.item()).getMaxStackSize()));
                tag.putFloat(TAG_DISPLAY_FILL, Math.min(1.0F, Math.max(0.0F, rec.count() / (float) cap)));
                return;
            }
        }
        tag.putFloat(TAG_DISPLAY_FILL, 0.0F);
    }
}
